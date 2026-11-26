package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.model.BrowserSettings
import com.example.model.DnsPreset
import com.example.model.DownloadItem
import com.example.model.DownloadLocationPreset
import com.example.model.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class DownloadManagerRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val notifier = DownloadNotificationHelper(appContext)
    private val partsDir = File(appContext.filesDir, "download_parts").apply { mkdirs() }

    private val httpClient = CustomDnsResolver.sharedHttpClient

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()

    private val _downloads = MutableStateFlow(loadPersistedDownloads())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    fun updateDnsSettings(settings: BrowserSettings) {
        CustomDnsResolver.updateSettings(settings)
    }

    suspend fun probeFileSize(
        url: String,
        userAgent: String,
        referer: String?,
    ): Long = withContext(Dispatchers.IO) {
        try {
            if (!url.startsWith("http://", ignoreCase = true) &&
                !url.startsWith("https://", ignoreCase = true)
            ) {
                return@withContext -1L
            }

            val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()

            // 1. Try fast HEAD request
            val headRequest = buildRequestBuilder(url, userAgent, cookies, referer)
                .head()
                .build()

            httpClient.newCall(headRequest).execute().use { response ->
                if (response.isSuccessful) {
                    val length = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    if (length > 0L) return@withContext length
                }
            }

            // 2. Fallback: Range 0-0 GET request for servers that reject HEAD
            val rangeRequest = buildRequestBuilder(url, userAgent, cookies, referer)
                .header("Range", "bytes=0-0")
                .get()
                .build()

            httpClient.newCall(rangeRequest).execute().use { response ->
                val contentRange = response.header("Content-Range")
                if (!contentRange.isNullOrBlank() && contentRange.contains('/')) {
                    val total = contentRange.substringAfter('/').trim().toLongOrNull()
                    if (total != null && total > 0L) return@withContext total
                }
                val length = response.header("Content-Length")?.toLongOrNull() ?: -1L
                if (length > 1L) return@withContext length
            }
            -1L
        } catch (_: Throwable) {
            -1L
        }
    }

    fun enqueueDownload(
        url: String,
        suggestedFileName: String?,
        mimeType: String?,
        userAgent: String,
        referer: String?,
        knownSizeBytes: Long = -1L,
        settings: BrowserSettings,
        originHeader: String? = null,
        onCompleted: (DownloadItem) -> Unit = {},
        onFailed: (DownloadItem) -> Unit = {},
    ): DownloadItem {
        val cleanMime = normalizeMimeType(mimeType, url)
        val fileName = sanitizeFileName(suggestedFileName, url, cleanMime)
        val id = UUID.randomUUID().toString()
        val destinationLabel = resolveDestinationDisplay(settings)

        val initialItem = DownloadItem(
            id = id,
            fileName = fileName,
            url = url,
            mimeType = cleanMime,
            totalBytes = knownSizeBytes,
            downloadedBytes = 0L,
            progressPercent = if (knownSizeBytes > 0L) 0 else -1,
            etaSeconds = -1L,
            status = DownloadStatus.QUEUED,
            filePathDisplay = "$destinationLabel/$fileName",
            referer = referer,
            originHeader = originHeader?.takeIf { it.isNotBlank() },
        )

        pausedIds.remove(id)
        _downloads.update { listOf(initialItem) + it }
        persistDownloads()
        notifier.notifyDownloadStarted(initialItem, knownSizeBytes)

        launchDownloadJob(
            item = initialItem,
            resumeFromBytes = 0L,
            userAgent = userAgent,
            settings = settings,
            onCompleted = onCompleted,
            onFailed = onFailed,
        )
        return initialItem
    }

    fun pauseDownload(itemId: String) {
        val current = _downloads.value.firstOrNull { it.id == itemId } ?: return
        if (current.status != DownloadStatus.DOWNLOADING && current.status != DownloadStatus.QUEUED) return

        pausedIds.add(itemId)
        activeCalls.remove(itemId)?.let { call -> runCatching { call.cancel() } }
        activeJobs.remove(itemId)?.cancel()

        val partFile = getPartFile(itemId)
        val actualBytes = if (partFile.exists()) partFile.length() else current.downloadedBytes
        val percent = if (current.totalBytes > 0L) {
            ((actualBytes * 100L) / current.totalBytes).toInt().coerceIn(0, 100)
        } else {
            current.progressPercent
        }
        val pausedSnapshot = current.copy(
            status = DownloadStatus.PAUSED,
            downloadedBytes = actualBytes,
            progressPercent = percent,
            etaSeconds = -1L,
            speedBytesPerSec = 0L,
        )
        updateItem(itemId) { pausedSnapshot }
        persistDownloads()
        notifier.notifyDownloadPaused(pausedSnapshot)
    }

    fun resumeDownload(
        item: DownloadItem,
        userAgent: String,
        settings: BrowserSettings,
        onCompleted: (DownloadItem) -> Unit = {},
        onFailed: (DownloadItem) -> Unit = {},
    ) {
        pausedIds.remove(item.id)
        activeJobs.remove(item.id)?.cancel()

        val partFile = getPartFile(item.id)
        val resumeOffset = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L
        val percent = if (item.totalBytes > 0L) {
            ((resumeOffset * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
        } else {
            -1
        }
        val resumedItem = item.copy(
            status = DownloadStatus.QUEUED,
            downloadedBytes = resumeOffset,
            progressPercent = percent,
            etaSeconds = -1L,
            speedBytesPerSec = 0L,
            errorMessage = null,
        )
        updateItem(item.id) { resumedItem }
        persistDownloads()
        notifier.notifyDownloadStarted(resumedItem, item.totalBytes)

        launchDownloadJob(
            item = resumedItem,
            resumeFromBytes = resumeOffset,
            userAgent = userAgent,
            settings = settings,
            onCompleted = onCompleted,
            onFailed = onFailed,
        )
    }

    fun retryDownload(
        item: DownloadItem,
        userAgent: String,
        settings: BrowserSettings,
        onCompleted: (DownloadItem) -> Unit = {},
        onFailed: (DownloadItem) -> Unit = {},
    ) {
        pausedIds.remove(item.id)
        activeJobs.remove(item.id)?.cancel()
        val partFile = getPartFile(item.id)
        val existingOffset = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L

        val reset = item.copy(
            status = DownloadStatus.QUEUED,
            downloadedBytes = existingOffset,
            progressPercent = if (item.totalBytes > 0L) {
                ((existingOffset * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
            } else {
                -1
            },
            etaSeconds = -1L,
            speedBytesPerSec = 0L,
            errorMessage = null,
        )
        updateItem(item.id) { reset }
        notifier.notifyDownloadStarted(reset, item.totalBytes)

        launchDownloadJob(
            item = reset,
            resumeFromBytes = existingOffset,
            userAgent = userAgent,
            settings = settings,
            onCompleted = onCompleted,
            onFailed = onFailed,
        )
    }

    fun deleteDownload(item: DownloadItem) {
        pausedIds.remove(item.id)
        activeCalls.remove(item.id)?.let { call -> runCatching { call.cancel() } }
        activeJobs.remove(item.id)?.cancel()

        scope.launch {
            runCatching { getPartFile(item.id).delete() }
            item.localUriString?.let { uriStr ->
                runCatching {
                    val uri = Uri.parse(uriStr)
                    if (uri.scheme == "content") {
                        appContext.contentResolver.delete(uri, null, null)
                    } else if (uri.scheme == "file" && uri.path != null) {
                        File(uri.path!!).delete()
                    }
                }
            }
            _downloads.update { current -> current.filterNot { it.id == item.id } }
            persistDownloads()
        }
    }

    private fun launchDownloadJob(
        item: DownloadItem,
        resumeFromBytes: Long,
        userAgent: String,
        settings: BrowserSettings,
        onCompleted: (DownloadItem) -> Unit,
        onFailed: (DownloadItem) -> Unit,
    ) {
        val job = scope.launch {
            try {
                executeDownload(
                    item = item,
                    resumeFromBytes = resumeFromBytes,
                    userAgent = userAgent,
                    settings = settings,
                    onCompleted = onCompleted,
                    onFailed = onFailed,
                )
            } finally {
                activeJobs.remove(item.id)
                activeCalls.remove(item.id)
            }
        }
        activeJobs[item.id] = job
    }

    private fun getPartFile(itemId: String): File = File(partsDir, "$itemId.part")

    private fun buildRequestBuilder(
        url: String,
        userAgent: String,
        cookies: String?,
        referer: String?,
        originHeader: String? = null,
    ): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .apply {
                if (!cookies.isNullOrBlank()) {
                    header("Cookie", cookies)
                }
                if (!referer.isNullOrBlank() &&
                    (referer.startsWith("http://", ignoreCase = true) ||
                        referer.startsWith("https://", ignoreCase = true))
                ) {
                    header("Referer", referer)
                    val resolvedOrigin = originHeader?.takeIf { it.isNotBlank() } ?: runCatching {
                        val uri = java.net.URI(referer)
                        if (!uri.scheme.isNullOrBlank() && !uri.authority.isNullOrBlank()) {
                            "${uri.scheme}://${uri.authority}"
                        } else {
                            null
                        }
                    }.getOrNull()
                    if (!resolvedOrigin.isNullOrBlank()) {
                        header("Origin", resolvedOrigin)
                    }
                } else if (!originHeader.isNullOrBlank()) {
                    header("Origin", originHeader)
                }
            }
    }

    private fun isHlsDownloadTarget(url: String, mimeType: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return mimeType.contains("mpegurl", ignoreCase = true) ||
            lower.contains(".m3u8") ||
            lower.contains("format=m3u8") ||
            lower.contains("type=m3u8")
    }

    private fun ensureTsExtension(fileName: String): String {
        val base = when {
            fileName.endsWith(".m3u8", ignoreCase = true) -> fileName.dropLast(5)
            fileName.endsWith(".ts", ignoreCase = true) -> return fileName
            fileName.contains('.') -> fileName.substringBeforeLast('.')
            else -> fileName
        }.ifBlank { "video_${System.currentTimeMillis()}" }
        return "$base.ts"
    }

    private suspend fun executeDownload(
        item: DownloadItem,
        resumeFromBytes: Long,
        userAgent: String,
        settings: BrowserSettings,
        onCompleted: (DownloadItem) -> Unit,
        onFailed: (DownloadItem) -> Unit,
    ) {
        val partFile = getPartFile(item.id)
        try {
            if (!item.url.startsWith("http://", ignoreCase = true) &&
                !item.url.startsWith("https://", ignoreCase = true)
            ) {
                throw IllegalArgumentException("Unsupported download scheme")
            }

            if (pausedIds.contains(item.id) || !coroutineContext.isActive) return

            updateItem(item.id) { it.copy(status = DownloadStatus.DOWNLOADING) }

            val streamCookies = runCatching { CookieManager.getInstance().getCookie(item.url) }.getOrNull()
            val refererCookies = if (!item.referer.isNullOrBlank()) {
                runCatching { CookieManager.getInstance().getCookie(item.referer) }.getOrNull()
            } else {
                null
            }
            val cookies = streamCookies?.takeIf { it.isNotBlank() } ?: refererCookies

            var effectiveMime = item.mimeType
            var resolvedFileName = item.fileName
            var totalLength = item.totalBytes
            var downloaded = 0L
            var alreadyCompleteOnServer = false

            if (isHlsDownloadTarget(item.url, item.mimeType)) {
                val assessment = HlsPlaylistParser.assessForDownload(
                    playlistUrl = item.url,
                    userAgent = userAgent,
                    referer = item.referer,
                    originHeader = item.originHeader,
                )
                when (assessment.status) {
                    HlsDownloadProtection.ENCRYPTED_OR_PROTECTED -> {
                        throw IllegalStateException("Protected or encrypted HLS stream cannot be downloaded directly")
                    }
                    HlsDownloadProtection.LIVE_UNSUPPORTED -> {
                        throw IllegalStateException("Live HLS streams cannot be downloaded directly")
                    }
                    HlsDownloadProtection.BLOCKED_OR_RESTRICTED -> {
                        throw IllegalStateException("Restricted HLS stream (HTTP ${assessment.httpCode})")
                    }
                    HlsDownloadProtection.DOWNLOADABLE_TS -> Unit
                }

                val segments = assessment.segmentUrls
                if (segments.isEmpty()) {
                    throw IllegalStateException("No downloadable HLS segments found")
                }

                effectiveMime = "video/mp2t"
                resolvedFileName = ensureTsExtension(item.fileName)
                val totalSegments = segments.size
                val startTimeMs = System.currentTimeMillis()
                var lastUiEmitMs = startTimeMs
                var lastNotifEmitMs = startTimeMs
                var smoothedSpeedBps = 0.0

                FileOutputStream(partFile, false).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    for ((segIdx, segUrl) in segments.withIndex()) {
                        if (pausedIds.contains(item.id) || !coroutineContext.isActive) break
                        val segCookies = runCatching { CookieManager.getInstance().getCookie(segUrl) }.getOrNull()
                            ?.takeIf { it.isNotBlank() } ?: cookies
                        val segReq = buildRequestBuilder(
                            url = segUrl,
                            userAgent = userAgent,
                            cookies = segCookies,
                            referer = item.referer,
                            originHeader = item.originHeader,
                        ).get().build()
                        val segCall = httpClient.newCall(segReq)
                        activeCalls[item.id] = segCall
                        segCall.execute().use { segResp ->
                            if (!segResp.isSuccessful) {
                                throw IllegalStateException("HLS segment HTTP ${segResp.code}")
                            }
                            val segBody = segResp.body ?: throw IllegalStateException("Empty HLS segment")
                            segBody.byteStream().use { input ->
                                while (coroutineContext.isActive && !pausedIds.contains(item.id)) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                }
                            }
                        }

                        val completedSegs = segIdx + 1
                        val estTotalBytes = ((downloaded.toDouble() / completedSegs.toDouble()) * totalSegments)
                            .toLong()
                            .coerceAtLeast(downloaded)
                        totalLength = if (completedSegs == totalSegments) downloaded else estTotalBytes
                        val now = System.currentTimeMillis()
                        if (now - lastUiEmitMs >= 200L || completedSegs == totalSegments) {
                            lastUiEmitMs = now
                            val elapsed = (now - startTimeMs).coerceAtLeast(1L)
                            val instantAvgSpeed = (downloaded * 1000.0) / elapsed
                            smoothedSpeedBps = if (smoothedSpeedBps <= 0.0) {
                                instantAvgSpeed
                            } else {
                                smoothedSpeedBps * 0.65 + instantAvgSpeed * 0.35
                            }
                            val pct = ((completedSegs * 100L) / totalSegments).toInt().coerceIn(0, 100)
                            val eta = if (smoothedSpeedBps > 10.0 && totalLength > downloaded) {
                                ((totalLength - downloaded) / smoothedSpeedBps).toLong().coerceAtLeast(0L)
                            } else {
                                0L
                            }
                            val progressSnapshot = item.copy(
                                fileName = resolvedFileName,
                                mimeType = effectiveMime,
                                status = DownloadStatus.DOWNLOADING,
                                downloadedBytes = downloaded,
                                totalBytes = totalLength,
                                progressPercent = pct,
                                etaSeconds = eta,
                                speedBytesPerSec = smoothedSpeedBps.toLong(),
                            )
                            updateItem(item.id) { progressSnapshot }
                            if (now - lastNotifEmitMs >= 700L) {
                                lastNotifEmitMs = now
                                notifier.notifyDownloadProgress(progressSnapshot)
                            }
                        }
                    }
                    output.flush()
                }
            } else {
                val canAttemptRange = resumeFromBytes > 0L && partFile.exists()
                val requestBuilder = buildRequestBuilder(
                    url = item.url,
                    userAgent = userAgent,
                    cookies = cookies,
                    referer = item.referer,
                    originHeader = item.originHeader,
                ).get()
                if (canAttemptRange) {
                    requestBuilder.header("Range", "bytes=$resumeFromBytes-")
                }

                val call = httpClient.newCall(requestBuilder.build())
                activeCalls[item.id] = call
                downloaded = if (canAttemptRange) resumeFromBytes else 0L

                call.execute().use { response ->
                    if (response.code == 416 && canAttemptRange) {
                        // Range Not Satisfiable — check if the file was actually already downloaded completely
                        if (item.totalBytes > 0L && partFile.length() >= item.totalBytes) {
                            alreadyCompleteOnServer = true
                            totalLength = partFile.length()
                            downloaded = totalLength
                        } else {
                            // Otherwise restart safely from byte 0
                            runCatching { partFile.delete() }
                            executeDownload(
                                item = item.copy(downloadedBytes = 0L),
                                resumeFromBytes = 0L,
                                userAgent = userAgent,
                                settings = settings,
                                onCompleted = onCompleted,
                                onFailed = onFailed,
                            )
                            return
                        }
                    } else {
                        if (!response.isSuccessful) {
                            throw IllegalStateException("HTTP ${response.code}")
                        }
                        val body = response.body ?: throw IllegalStateException("Empty response body")
                        val isPartialContent = response.code == 206 && canAttemptRange

                        val headerMime = response.header("Content-Type")?.substringBefore(';')?.trim()
                        if (!headerMime.isNullOrBlank() && headerMime != "application/octet-stream") {
                            effectiveMime = headerMime
                        }

                        resolvedFileName = refineFileNameFromHeaders(
                            fallbackName = item.fileName,
                            contentDisposition = response.header("Content-Disposition"),
                            url = response.request.url.toString(),
                            mimeType = effectiveMime,
                        )

                        val bodyLength = body.contentLength()
                        totalLength = if (isPartialContent) {
                            val contentRange = response.header("Content-Range")
                            val rangeTotal = contentRange?.substringAfter('/', "")?.trim()?.toLongOrNull()
                            when {
                                rangeTotal != null && rangeTotal > 0L -> rangeTotal
                                bodyLength > 0L -> resumeFromBytes + bodyLength
                                else -> item.totalBytes
                            }
                        } else {
                            if (bodyLength > 0L) bodyLength else item.totalBytes
                        }

                        val appendMode = isPartialContent
                        downloaded = if (appendMode) resumeFromBytes else 0L
                        var sessionDownloaded = 0L
                        val startTimeMs = System.currentTimeMillis()
                        var lastUiEmitMs = startTimeMs
                        var lastNotifEmitMs = startTimeMs
                        var smoothedSpeedBps = 0.0

                        body.byteStream().use { input ->
                            FileOutputStream(partFile, appendMode).use { output ->
                                val buffer = ByteArray(16 * 1024)
                                while (coroutineContext.isActive && !pausedIds.contains(item.id)) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    sessionDownloaded += read

                                    val now = System.currentTimeMillis()
                                    if (now - lastUiEmitMs >= 250L) {
                                        lastUiEmitMs = now
                                        val stats = computeProgressStats(
                                            downloadedTotalBytes = downloaded,
                                            sessionBytes = sessionDownloaded,
                                            totalBytes = totalLength,
                                            elapsedMs = (now - startTimeMs).coerceAtLeast(1L),
                                            prevSmoothedSpeed = smoothedSpeedBps,
                                        )
                                        smoothedSpeedBps = stats.smoothedSpeedBps

                                        val progressSnapshot = item.copy(
                                            fileName = resolvedFileName,
                                            mimeType = effectiveMime,
                                            status = DownloadStatus.DOWNLOADING,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalLength,
                                            progressPercent = stats.percent,
                                            etaSeconds = stats.etaSeconds,
                                            speedBytesPerSec = stats.smoothedSpeedBps.toLong(),
                                        )
                                        updateItem(item.id) { progressSnapshot }

                                        if (now - lastNotifEmitMs >= 700L) {
                                            lastNotifEmitMs = now
                                            notifier.notifyDownloadProgress(progressSnapshot)
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }
                    }
                }
            }

            if (pausedIds.contains(item.id) || !coroutineContext.isActive) {
                val actualBytes = if (partFile.exists()) partFile.length() else downloaded
                val pausedPct = if (totalLength > 0L) {
                    ((actualBytes * 100L) / totalLength).toInt().coerceIn(0, 100)
                } else {
                    -1
                }
                val pausedItem = item.copy(
                    fileName = resolvedFileName,
                    mimeType = effectiveMime,
                    status = DownloadStatus.PAUSED,
                    downloadedBytes = actualBytes,
                    totalBytes = totalLength,
                    progressPercent = pausedPct,
                    etaSeconds = -1L,
                    speedBytesPerSec = 0L,
                )
                updateItem(item.id) { pausedItem }
                persistDownloads()
                notifier.notifyDownloadPaused(pausedItem)
                return
            }

            // Finalize: copy staging .part file into user's configured destination
            val target = createDestinationOutput(resolvedFileName, effectiveMime, settings)
                ?: throw IllegalStateException("Unable to create destination file")

            FileInputStream(partFile).use { input ->
                target.outputStream.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
            }
            target.onSuccessFinalize?.invoke()
            runCatching { partFile.delete() }

            val finalBytes = if (alreadyCompleteOnServer) partFile.length().coerceAtLeast(downloaded) else downloaded
            val finalTotal = if (totalLength > 0L) totalLength else finalBytes
            val completedItem = item.copy(
                fileName = resolvedFileName,
                mimeType = effectiveMime,
                totalBytes = finalTotal,
                downloadedBytes = finalBytes,
                progressPercent = 100,
                etaSeconds = 0L,
                speedBytesPerSec = 0L,
                status = DownloadStatus.COMPLETED,
                localUriString = target.resultUri.toString(),
                filePathDisplay = target.displayPath,
                errorMessage = null,
            )
            updateItem(item.id) { completedItem }
            persistDownloads()
            notifier.notifyDownloadCompleted(completedItem, openFileIntent(completedItem))
            onCompleted(completedItem)
        } catch (ce: CancellationException) {
            if (pausedIds.contains(item.id)) {
                val actualBytes = if (partFile.exists()) partFile.length() else item.downloadedBytes
                val pausedPct = if (item.totalBytes > 0L) {
                    ((actualBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                } else {
                    -1
                }
                val pausedItem = item.copy(
                    status = DownloadStatus.PAUSED,
                    downloadedBytes = actualBytes,
                    progressPercent = pausedPct,
                    etaSeconds = -1L,
                    speedBytesPerSec = 0L,
                )
                updateItem(item.id) { pausedItem }
                persistDownloads()
                notifier.notifyDownloadPaused(pausedItem)
            }
            throw ce
        } catch (t: Throwable) {
            if (pausedIds.contains(item.id)) {
                val actualBytes = if (partFile.exists()) partFile.length() else item.downloadedBytes
                val pausedItem = item.copy(
                    status = DownloadStatus.PAUSED,
                    downloadedBytes = actualBytes,
                    etaSeconds = -1L,
                    speedBytesPerSec = 0L,
                )
                updateItem(item.id) { pausedItem }
                persistDownloads()
                notifier.notifyDownloadPaused(pausedItem)
                return
            }

            val actualBytes = if (partFile.exists()) partFile.length() else item.downloadedBytes
            val failedItem = item.copy(
                status = DownloadStatus.FAILED,
                downloadedBytes = actualBytes,
                etaSeconds = -1L,
                speedBytesPerSec = 0L,
                errorMessage = t.message ?: "Download error",
            )
            updateItem(item.id) { failedItem }
            persistDownloads()
            notifier.notifyDownloadFailed(failedItem)
            onFailed(failedItem)
        }
    }

    private data class ProgressStats(
        val percent: Int,
        val etaSeconds: Long,
        val smoothedSpeedBps: Double,
    )

    private fun computeProgressStats(
        downloadedTotalBytes: Long,
        sessionBytes: Long,
        totalBytes: Long,
        elapsedMs: Long,
        prevSmoothedSpeed: Double,
    ): ProgressStats {
        return try {
            val instantAvgSpeed = (sessionBytes * 1000.0) / elapsedMs.coerceAtLeast(1L)
            val smoothed = if (prevSmoothedSpeed <= 0.0) {
                instantAvgSpeed
            } else {
                prevSmoothedSpeed * 0.65 + instantAvgSpeed * 0.35
            }
            val percent = if (totalBytes > 0L) {
                ((downloadedTotalBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            } else {
                -1
            }
            val eta = if (totalBytes > 0L && smoothed > 10.0 && downloadedTotalBytes <= totalBytes) {
                ((totalBytes - downloadedTotalBytes) / smoothed).toLong().coerceAtLeast(0L)
            } else {
                -1L
            }
            ProgressStats(percent, eta, smoothed)
        } catch (_: Throwable) {
            ProgressStats(-1, -1L, 0.0)
        }
    }

    private fun refineFileNameFromHeaders(
        fallbackName: String,
        contentDisposition: String?,
        url: String,
        mimeType: String,
    ): String {
        return try {
            if (!contentDisposition.isNullOrBlank()) {
                val match = Regex("filename\\*?=(?:UTF-8''|\"?)([^\";]+)\"?", RegexOption.IGNORE_CASE)
                    .find(contentDisposition)
                val headerName = match?.groupValues?.getOrNull(1)?.trim()
                if (!headerName.isNullOrBlank()) {
                    return sanitizeFileName(headerName, url, mimeType)
                }
            }
            fallbackName
        } catch (_: Throwable) {
            fallbackName
        }
    }

    private data class OutputTarget(
        val outputStream: OutputStream,
        val resultUri: Uri,
        val displayPath: String,
        val onSuccessFinalize: (() -> Unit)? = null,
    )

    private fun createDestinationOutput(
        fileName: String,
        mimeType: String,
        settings: BrowserSettings,
    ): OutputTarget? {
        // 1. Custom SAF folder chosen by user
        if (settings.downloadLocationPreset == DownloadLocationPreset.CUSTOM_SAF &&
            !settings.customDownloadTreeUri.isNullOrBlank()
        ) {
            val treeUri = Uri.parse(settings.customDownloadTreeUri)
            val treeDoc = DocumentFile.fromTreeUri(appContext, treeUri)
            if (treeDoc != null && treeDoc.canWrite()) {
                val createdFile = treeDoc.createFile(mimeType, fileName)
                if (createdFile != null) {
                    val stream = appContext.contentResolver.openOutputStream(createdFile.uri)
                    if (stream != null) {
                        val folderLabel = settings.customDownloadDisplayName ?: "Custom"
                        return OutputTarget(
                            outputStream = stream,
                            resultUri = createdFile.uri,
                            displayPath = "$folderLabel/$fileName",
                        )
                    }
                }
            }
        }

        // 2. Android 10+ (API 29+) Scoped MediaStore insertion (zero storage permissions needed)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val (collectionUri, relativeDir, labelPrefix) = when (settings.downloadLocationPreset) {
                DownloadLocationPreset.MOVIES_SUPER_BROWSER -> Triple(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    "${Environment.DIRECTORY_MOVIES}/SuperBrowser",
                    "Movies/SuperBrowser",
                )
                DownloadLocationPreset.DOCUMENTS_SUPER_BROWSER -> Triple(
                    MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    "${Environment.DIRECTORY_DOCUMENTS}/SuperBrowser",
                    "Documents/SuperBrowser",
                )
                else -> Triple(
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    "${Environment.DIRECTORY_DOWNLOADS}/SuperBrowser",
                    "Downloads/SuperBrowser",
                )
            }

            val safeCollection = if (settings.downloadLocationPreset == DownloadLocationPreset.MOVIES_SUPER_BROWSER &&
                !mimeType.startsWith("video/")
            ) {
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                collectionUri
            }
            val safeRelativeDir = if (safeCollection == MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)) {
                "${Environment.DIRECTORY_DOWNLOADS}/SuperBrowser"
            } else {
                relativeDir
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, safeRelativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val itemUri = appContext.contentResolver.insert(safeCollection, values)
            if (itemUri != null) {
                val stream = appContext.contentResolver.openOutputStream(itemUri)
                if (stream != null) {
                    return OutputTarget(
                        outputStream = stream,
                        resultUri = itemUri,
                        displayPath = "$labelPrefix/$fileName",
                        onSuccessFinalize = {
                            val doneValues = ContentValues().apply {
                                put(MediaStore.MediaColumns.IS_PENDING, 0)
                            }
                            appContext.contentResolver.update(itemUri, doneValues, null, null)
                        },
                    )
                }
            }
        }

        // 3. Legacy API 24-28 public directory (with app-external fallback if permission denied)
        val envDirType = when (settings.downloadLocationPreset) {
            DownloadLocationPreset.MOVIES_SUPER_BROWSER -> Environment.DIRECTORY_MOVIES
            DownloadLocationPreset.DOCUMENTS_SUPER_BROWSER -> Environment.DIRECTORY_DOCUMENTS
            else -> Environment.DIRECTORY_DOWNLOADS
        }
        val publicBase = Environment.getExternalStoragePublicDirectory(envDirType)
        val targetDir = File(publicBase, "SuperBrowser")
        val dirReady = targetDir.exists() || targetDir.mkdirs()
        val finalFile = if (dirReady && targetDir.canWrite()) {
            uniqueLegacyFile(targetDir, fileName)
        } else {
            val appDir = File(appContext.getExternalFilesDir(envDirType) ?: appContext.filesDir, "SuperBrowser")
            appDir.mkdirs()
            uniqueLegacyFile(appDir, fileName)
        }

        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            finalFile,
        )
        return OutputTarget(
            outputStream = FileOutputStream(finalFile),
            resultUri = contentUri,
            displayPath = finalFile.absolutePath,
        )
    }

    private fun uniqueLegacyFile(dir: File, originalName: String): File {
        var candidate = File(dir, originalName)
        if (!candidate.exists()) return candidate
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$counter$ext")
            counter++
        }
        return candidate
    }

    fun resolveDestinationDisplay(settings: BrowserSettings): String {
        return when (settings.downloadLocationPreset) {
            DownloadLocationPreset.PUBLIC_DOWNLOADS -> "Downloads/SuperBrowser"
            DownloadLocationPreset.MOVIES_SUPER_BROWSER -> "Movies/SuperBrowser"
            DownloadLocationPreset.DOCUMENTS_SUPER_BROWSER -> "Documents/SuperBrowser"
            DownloadLocationPreset.CUSTOM_SAF -> settings.customDownloadDisplayName ?: "Custom Folder"
        }
    }

    fun openFileIntent(item: DownloadItem): Intent? {
        val uriStr = item.localUriString ?: return null
        val uri = Uri.parse(uriStr)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun shareFileIntent(item: DownloadItem): Intent? {
        val uriStr = item.localUriString ?: return null
        val uri = Uri.parse(uriStr)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, item.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun updateItem(id: String, transform: (DownloadItem) -> DownloadItem) {
        _downloads.update { list ->
            list.map { item -> if (item.id == id) transform(item) else item }
        }
    }

    private fun normalizeMimeType(mimeType: String?, url: String): String {
        if (!mimeType.isNullOrBlank() && mimeType != "application/octet-stream") {
            return mimeType.substringBefore(';').trim()
        }
        val ext = MimeTypeMap.getFileExtensionFromUrl(url)?.lowercase(Locale.US)
        return if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
    }

    private fun sanitizeFileName(suggested: String?, url: String, mimeType: String): String {
        val rawName = suggested?.takeIf { it.isNotBlank() }
            ?: runCatching { Uri.parse(url).lastPathSegment }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "download_${System.currentTimeMillis()}"

        val cleaned = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
        if (cleaned.contains('.')) return cleaned

        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        return if (!ext.isNullOrBlank()) "$cleaned.$ext" else cleaned
    }

    private fun persistDownloads() {
        runCatching {
            val array = JSONArray()
            _downloads.value.take(100).forEach { item ->
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("fileName", item.fileName)
                    put("url", item.url)
                    put("mimeType", item.mimeType)
                    put("totalBytes", item.totalBytes)
                    put("downloadedBytes", item.downloadedBytes)
                    put("progressPercent", item.progressPercent)
                    put(
                        "status",
                        if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                            DownloadStatus.PAUSED.name
                        } else {
                            item.status.name
                        },
                    )
                    put("localUriString", item.localUriString ?: JSONObject.NULL)
                    put("filePathDisplay", item.filePathDisplay)
                    put("referer", item.referer ?: JSONObject.NULL)
                    put("originHeader", item.originHeader ?: JSONObject.NULL)
                    put("createdAtMs", item.createdAtMs)
                    put("errorMessage", item.errorMessage ?: JSONObject.NULL)
                }
                array.put(obj)
            }
            prefs.edit().putString(KEY_DOWNLOADS_JSON, array.toString()).apply()
        }
    }

    private fun loadPersistedDownloads(): List<DownloadItem> {
        val raw = prefs.getString(KEY_DOWNLOADS_JSON, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val id = obj.getString("id")
                    val rawStatus = runCatching {
                        DownloadStatus.valueOf(obj.getString("status"))
                    }.getOrDefault(DownloadStatus.COMPLETED)
                    val partFile = File(partsDir, "$id.part")
                    val status = if (rawStatus == DownloadStatus.DOWNLOADING || rawStatus == DownloadStatus.QUEUED) {
                        if (partFile.exists() && partFile.length() > 0L) DownloadStatus.PAUSED else DownloadStatus.FAILED
                    } else if (rawStatus == DownloadStatus.PAUSED && (!partFile.exists() || partFile.length() == 0L)) {
                        DownloadStatus.FAILED
                    } else {
                        rawStatus
                    }
                    val restoredBytes = if (status == DownloadStatus.PAUSED && partFile.exists()) {
                        partFile.length()
                    } else {
                        obj.optLong("downloadedBytes", 0L)
                    }
                    add(
                        DownloadItem(
                            id = id,
                            fileName = obj.getString("fileName"),
                            url = obj.getString("url"),
                            mimeType = obj.optString("mimeType", "application/octet-stream"),
                            totalBytes = obj.optLong("totalBytes", -1L),
                            downloadedBytes = restoredBytes,
                            progressPercent = obj.optInt("progressPercent", -1),
                            status = status,
                            localUriString = obj.optString("localUriString").takeIf { it.isNotBlank() && it != "null" },
                            filePathDisplay = obj.optString("filePathDisplay", ""),
                            referer = obj.optString("referer").takeIf { it.isNotBlank() && it != "null" },
                            originHeader = obj.optString("originHeader").takeIf { it.isNotBlank() && it != "null" },
                            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                            errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() && it != "null" },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "super_browser_downloads"
        private const val KEY_DOWNLOADS_JSON = "downloads_history_v1"

        @Volatile
        private var instance: DownloadManagerRepository? = null

        fun getInstance(context: Context): DownloadManagerRepository {
            return instance ?: synchronized(this) {
                instance ?: DownloadManagerRepository(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
