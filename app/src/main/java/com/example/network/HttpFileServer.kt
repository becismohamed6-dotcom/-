package com.example.network

import android.content.Context
import com.example.data.FileResolver
import com.example.model.ItemSource
import com.example.model.ShareableItem
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class HttpFileServer(
    private val context: Context,
    private val filesProvider: () -> List<ShareableItem>,
    private val onFileDownloaded: (item: ShareableItem, clientIp: String, bytesSent: Long) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    val actualPort: Int
        get() = serverSocket?.localPort ?: 0

    fun start(preferredPort: Int = 8080): Int {
        if (running.get()) return actualPort

        val socket = NetworkUtils.openServerSocket(preferredPort)
        serverSocket = socket
        running.set(true)
        workerPool = Executors.newCachedThreadPool()

        acceptThread = Thread {
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    workerPool?.execute { handleClient(client) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }.apply {
            name = "QuickShareHttpAccept"
            isDaemon = true
            start()
        }

        return socket.localPort
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { workerPool?.shutdownNow() }
        workerPool = null
        acceptThread = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 30_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return

                val method = parts[0].uppercase()
                val rawTarget = parts[1].substringBefore('?')

                val headers = HashMap<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                val out = BufferedOutputStream(client.getOutputStream(), 65536)
                val clientIp = client.inetAddress?.hostAddress ?: "unknown"

                when {
                    rawTarget == "/" || rawTarget == "/index.html" -> {
                        val html = WebPortalHtml.render(filesProvider()).toByteArray(StandardCharsets.UTF_8)
                        writeHeader(
                            out = out,
                            status = "200 OK",
                            contentType = "text/html; charset=utf-8",
                            contentLength = html.size.toLong(),
                        )
                        if (method != "HEAD") {
                            out.write(html)
                        }
                        out.flush()
                    }

                    rawTarget.startsWith("/download/") -> {
                        val id = rawTarget.removePrefix("/download/")
                        val item = filesProvider().firstOrNull { it.id == id }
                        if (item == null) {
                            sendNotFound(out, method == "HEAD")
                        } else {
                            serveItem(
                                out = out,
                                item = item,
                                clientIp = clientIp,
                                rangeHeader = headers["range"],
                                asAttachment = true,
                                headOnly = method == "HEAD",
                            )
                        }
                    }

                    rawTarget.startsWith("/preview/") -> {
                        val id = rawTarget.removePrefix("/preview/")
                        val item = filesProvider().firstOrNull { it.id == id }
                        if (item == null) {
                            sendNotFound(out, method == "HEAD")
                        } else {
                            serveItem(
                                out = out,
                                item = item,
                                clientIp = clientIp,
                                rangeHeader = headers["range"],
                                asAttachment = false,
                                headOnly = method == "HEAD",
                            )
                        }
                    }

                    else -> sendNotFound(out, method == "HEAD")
                }
            }
        }
    }

    private fun serveItem(
        out: OutputStream,
        item: ShareableItem,
        clientIp: String,
        rangeHeader: String?,
        asAttachment: Boolean,
        headOnly: Boolean,
    ) {
        val totalLength = resolveExactLength(item)
        val input = FileResolver.openInputStream(context.contentResolver, item)
        if (input == null) {
            sendNotFound(out, headOnly)
            return
        }

        input.use { rawStream ->
            val buffered = BufferedInputStream(rawStream, 65536)
            val parsedRange = if (totalLength > 0 && rangeHeader != null) {
                parseByteRange(rangeHeader, totalLength)
            } else {
                null
            }

            val disposition = if (asAttachment) {
                val encoded = URLEncoder.encode(item.name, "UTF-8").replace("+", "%20")
                val asciiFallback = item.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                "attachment; filename=\"$asciiFallback\"; filename*=UTF-8''$encoded"
            } else {
                "inline"
            }

            if (parsedRange != null) {
                val (start, end) = parsedRange
                val contentLength = (end - start) + 1L
                val extraHeaders = listOf(
                    "Accept-Ranges: bytes",
                    "Content-Range: bytes $start-$end/$totalLength",
                    "Content-Disposition: $disposition",
                )
                writeHeader(
                    out = out,
                    status = "206 Partial Content",
                    contentType = item.mimeType,
                    contentLength = contentLength,
                    extraHeaders = extraHeaders,
                )
                if (!headOnly) {
                    skipFully(buffered, start)
                    val sent = copyLimited(buffered, out, contentLength)
                    out.flush()
                    if (asAttachment && sent > 0 && end == totalLength - 1L) {
                        onFileDownloaded(item, clientIp, totalLength)
                    }
                } else {
                    out.flush()
                }
            } else {
                val extraHeaders = mutableListOf(
                    "Content-Disposition: $disposition",
                )
                if (totalLength >= 0L) {
                    extraHeaders.add("Accept-Ranges: bytes")
                }
                writeHeader(
                    out = out,
                    status = "200 OK",
                    contentType = item.mimeType,
                    contentLength = totalLength,
                    extraHeaders = extraHeaders,
                )
                if (!headOnly) {
                    val sent = copyStream(buffered, out)
                    out.flush()
                    if (asAttachment && sent > 0) {
                        onFileDownloaded(item, clientIp, sent)
                    }
                } else {
                    out.flush()
                }
            }
        }
    }

    private fun resolveExactLength(item: ShareableItem): Long {
        return when (val src = item.source) {
            is ItemSource.LocalFile -> File(src.path).takeIf { it.exists() }?.length() ?: item.sizeBytes
            is ItemSource.ContentUri -> {
                val afdLen = runCatching {
                    context.contentResolver.openAssetFileDescriptor(src.uri, "r")?.use { it.length } ?: -1L
                }.getOrDefault(-1L)
                if (afdLen >= 0L) afdLen else item.sizeBytes.takeIf { it > 0L } ?: -1L
            }
        }
    }

    private fun parseByteRange(header: String, totalLength: Long): Pair<Long, Long>? {
        if (!header.startsWith("bytes=")) return null
        val rangeSpec = header.removePrefix("bytes=").substringBefore(',').trim()
        val dash = rangeSpec.indexOf('-')
        if (dash < 0) return null
        val startStr = rangeSpec.substring(0, dash).trim()
        val endStr = rangeSpec.substring(dash + 1).trim()
        return try {
            if (startStr.isEmpty()) {
                val suffix = endStr.toLong()
                val start = (totalLength - suffix).coerceAtLeast(0L)
                start to (totalLength - 1L)
            } else {
                val start = startStr.toLong().coerceAtLeast(0L)
                val end = if (endStr.isEmpty()) totalLength - 1L else endStr.toLong().coerceAtMost(totalLength - 1L)
                if (start <= end && start < totalLength) start to end else null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val skipBuf = ByteArray(8192)
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                val read = input.read(skipBuf, 0, minOf(remaining, skipBuf.size.toLong()).toInt())
                if (read < 0) break
                remaining -= read
            }
        }
    }

    private fun copyStream(input: InputStream, output: OutputStream): Long {
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
        }
        return total
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(65536)
        var remaining = limit
        var total = 0L
        while (remaining > 0) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
            remaining -= read
        }
        return total
    }

    private fun writeHeader(
        out: OutputStream,
        status: String,
        contentType: String,
        contentLength: Long,
        extraHeaders: List<String> = emptyList(),
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append("\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        if (contentLength >= 0L) {
            sb.append("Content-Length: ").append(contentLength).append("\r\n")
        }
        sb.append("Connection: close\r\n")
        sb.append("Cache-Control: no-store\r\n")
        for (h in extraHeaders) {
            sb.append(h).append("\r\n")
        }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    private fun sendNotFound(out: OutputStream, headOnly: Boolean) {
        val body = "404 Not Found".toByteArray(StandardCharsets.UTF_8)
        writeHeader(
            out = out,
            status = "404 Not Found",
            contentType = "text/plain; charset=utf-8",
            contentLength = body.size.toLong(),
        )
        if (!headOnly) {
            out.write(body)
        }
        out.flush()
    }
}
