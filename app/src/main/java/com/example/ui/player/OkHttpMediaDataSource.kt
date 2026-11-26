package com.example.ui.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException

@OptIn(UnstableApi::class)
class OkHttpMediaDataSource(
    private val callFactory: Call.Factory,
    private val userAgent: String?,
    private val defaultRequestProperties: HttpDataSource.RequestProperties?,
) : BaseDataSource(/* isNetwork = */ true), HttpDataSource {

    class Factory(
        private val callFactory: Call.Factory,
    ) : HttpDataSource.Factory {
        private val defaultRequestProperties = HttpDataSource.RequestProperties()
        private var userAgent: String? = null

        fun setUserAgent(userAgent: String?): Factory = apply {
            this.userAgent = userAgent
        }

        override fun setDefaultRequestProperties(
            defaultRequestProperties: Map<String, String>,
        ): HttpDataSource.Factory = apply {
            this.defaultRequestProperties.clearAndSet(defaultRequestProperties)
        }

        override fun createDataSource(): HttpDataSource {
            return OkHttpMediaDataSource(
                callFactory = callFactory,
                userAgent = userAgent,
                defaultRequestProperties = defaultRequestProperties,
            )
        }
    }

    private val requestProperties = HttpDataSource.RequestProperties()
    private var dataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseByteStream: InputStream? = null
    private var opened = false
    private var bytesToRead = 0L
    private var bytesRead = 0L

    override fun getUri(): Uri? {
        return response?.request?.url?.toString()?.let { Uri.parse(it) } ?: dataSpec?.uri
    }

    override fun getResponseCode(): Int {
        return response?.code ?: -1
    }

    override fun getResponseHeaders(): Map<String, List<String>> {
        return response?.headers?.toMultimap() ?: emptyMap()
    }

    override fun setRequestProperty(name: String, value: String) {
        requestProperties.set(name, value)
    }

    override fun clearRequestProperty(name: String) {
        requestProperties.remove(name)
    }

    override fun clearAllRequestProperties() {
        requestProperties.clear()
    }

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        bytesRead = 0L
        bytesToRead = 0L
        transferInitializing(dataSpec)

        val request = makeRequest(dataSpec)
        val executedResponse: Response = try {
            callFactory.newCall(request).execute()
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            )
        }

        response = executedResponse
        runCatching {
            val cookieManager = android.webkit.CookieManager.getInstance()
            val responseUrl = executedResponse.request.url.toString()
            executedResponse.headers("Set-Cookie").forEach { setCookie ->
                if (setCookie.isNotBlank()) {
                    cookieManager.setCookie(responseUrl, setCookie)
                }
            }
        }
        val body = executedResponse.body
        responseByteStream = body?.byteStream()
        val responseCode = executedResponse.code

        if (!executedResponse.isSuccessful) {
            val headers = executedResponse.headers.toMultimap()
            val errorBody = runCatching { body?.bytes() }.getOrElse { ByteArray(0) } ?: ByteArray(0)
            closeConnectionQuietly()
            throw HttpDataSource.InvalidResponseCodeException(
                responseCode,
                executedResponse.message,
                null,
                headers,
                dataSpec,
                errorBody,
            )
        }

        val bytesToSkip = if (responseCode == 200 && dataSpec.position != 0L) dataSpec.position else 0L
        val contentLength = body?.contentLength() ?: -1L
        bytesToRead = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else if (contentLength != -1L) {
            contentLength - bytesToSkip
        } else {
            C.LENGTH_UNSET.toLong()
        }

        opened = true
        transferStarted(dataSpec)

        try {
            skipFully(bytesToSkip, dataSpec)
        } catch (e: HttpDataSource.HttpDataSourceException) {
            closeConnectionQuietly()
            throw e
        }

        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        return try {
            readInternal(buffer, offset, length)
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec!!,
                HttpDataSource.HttpDataSourceException.TYPE_READ,
            )
        }
    }

    override fun close() {
        if (opened) {
            opened = false
            transferEnded()
            closeConnectionQuietly()
        }
        response = null
        dataSpec = null
    }

    private fun makeRequest(dataSpec: DataSpec): Request {
        val url = dataSpec.uri.toString().toHttpUrlOrNull()
            ?: throw HttpDataSource.HttpDataSourceException(
                "Malformed URL: ${dataSpec.uri}",
                dataSpec,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            )
        val builder = Request.Builder().url(url)

        val headers = mutableMapOf<String, String>()
        defaultRequestProperties?.snapshot?.let { headers.putAll(it) }
        headers.putAll(requestProperties.snapshot)
        headers.putAll(dataSpec.httpRequestHeaders)
        if (!headers.keys.any { it.equals("Cookie", ignoreCase = true) }) {
            val dynamicCookie = runCatching {
                android.webkit.CookieManager.getInstance().getCookie(url.toString())
            }.getOrNull()
            if (!dynamicCookie.isNullOrBlank()) {
                headers["Cookie"] = dynamicCookie
            }
        }
        headers.forEach { (key, value) ->
            builder.header(key, value)
        }

        if (!userAgent.isNullOrBlank() && !headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
            builder.header("User-Agent", userAgent)
        }

        if (dataSpec.position != 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
            val start = dataSpec.position
            val rangeHeader = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                "bytes=$start-${start + dataSpec.length - 1}"
            } else {
                "bytes=$start-"
            }
            builder.header("Range", rangeHeader)
        }

        val body = dataSpec.httpBody?.toRequestBody(null)
        builder.method(dataSpec.httpMethodString, body)
        return builder.build()
    }

    private fun skipFully(bytesToSkip: Long, dataSpec: DataSpec) {
        if (bytesToSkip == 0L) return
        val stream = responseByteStream ?: return
        val skipBuffer = ByteArray(4096)
        var remaining = bytesToSkip
        while (remaining > 0L) {
            if (Thread.currentThread().isInterrupted) {
                throw HttpDataSource.HttpDataSourceException(
                    InterruptedIOException(),
                    dataSpec,
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN,
                )
            }
            val toRead = minOf(remaining, skipBuffer.size.toLong()).toInt()
            val read = stream.read(skipBuffer, 0, toRead)
            if (read == -1) {
                throw HttpDataSource.HttpDataSourceException(
                    dataSpec,
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN,
                )
            }
            remaining -= read
            bytesTransferred(read)
        }
    }

    private fun readInternal(buffer: ByteArray, offset: Int, length: Int): Int {
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val bytesRemaining = bytesToRead - bytesRead
            if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
            val clampedLength = minOf(length.toLong(), bytesRemaining).toInt()
            val read = responseByteStream?.read(buffer, offset, clampedLength) ?: -1
            if (read == -1) return C.RESULT_END_OF_INPUT
            bytesRead += read
            bytesTransferred(read)
            return read
        } else {
            val read = responseByteStream?.read(buffer, offset, length) ?: -1
            if (read == -1) return C.RESULT_END_OF_INPUT
            bytesRead += read
            bytesTransferred(read)
            return read
        }
    }

    private fun closeConnectionQuietly() {
        runCatching { responseByteStream?.close() }
        responseByteStream = null
        runCatching { response?.close() }
        response = null
    }
}
