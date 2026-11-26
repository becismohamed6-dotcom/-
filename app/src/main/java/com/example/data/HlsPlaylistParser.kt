package com.example.data

import android.webkit.CookieManager
import com.example.model.VideoQualityVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.URI
import java.util.Locale

data class HlsParseResult(
    val variants: List<VideoQualityVariant>,
    val isLive: Boolean,
    val isMaster: Boolean,
)

enum class HlsDownloadProtection {
    DOWNLOADABLE_TS,
    ENCRYPTED_OR_PROTECTED,
    LIVE_UNSUPPORTED,
    BLOCKED_OR_RESTRICTED,
}

data class HlsDownloadAssessment(
    val status: HlsDownloadProtection,
    val resolvedPlaylistUrl: String,
    val segmentUrls: List<String> = emptyList(),
    val httpCode: Int = 200,
)

object HlsPlaylistParser {

    private val RESOLUTION_REGEX = Regex("RESOLUTION=(\\d+)x(\\d+)", RegexOption.IGNORE_CASE)
    private val BANDWIDTH_REGEX = Regex("(?:AVERAGE-)?BANDWIDTH=(\\d+)", RegexOption.IGNORE_CASE)
    private val CODECS_REGEX = Regex("CODECS=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val NAME_REGEX = Regex("NAME=\"([^\"]+)\"", RegexOption.IGNORE_CASE)

    private val VIDEO_CODEC_HINTS = listOf("avc1", "avc3", "hev1", "hvc1", "vp09", "vp9", "vp8", "av01", "mp4v")
    private val AUDIO_ONLY_URL_HINTS = listOf(
        "audio_only",
        "audio-only",
        "audioonly",
        "_audio.",
        "-audio.",
        "/audio/",
        "soundonly",
        "track=audio",
        "type=audio",
    )

    fun isAudioOnlyPlaylistUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.US)
        return AUDIO_ONLY_URL_HINTS.any { lower.contains(it) }
    }

    private fun isAudioOnlyCodecs(codecs: String?, url: String, name: String?): Boolean {
        if (isAudioOnlyPlaylistUrl(url)) return true
        if (!name.isNullOrBlank() && name.contains("audio", ignoreCase = true) &&
            !name.contains("video", ignoreCase = true)
        ) {
            return true
        }
        val cleanCodecs = codecs?.lowercase(Locale.US)?.trim().orEmpty()
        if (cleanCodecs.isEmpty()) return false
        val hasVideoCodec = VIDEO_CODEC_HINTS.any { cleanCodecs.contains(it) }
        val hasAudioCodec = cleanCodecs.contains("mp4a") ||
            cleanCodecs.contains("ac-3") ||
            cleanCodecs.contains("ec-3") ||
            cleanCodecs.contains("opus") ||
            cleanCodecs.contains("vorbis")
        return hasAudioCodec && !hasVideoCodec
    }

    fun parseMasterPlaylist(masterUrl: String, playlistBody: String): HlsParseResult {
        if (playlistBody.isBlank()) {
            return HlsParseResult(emptyList(), isLive = false, isMaster = false)
        }
        val lines = playlistBody.lines().map { it.trim() }
        val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true) }

        if (!isMaster) {
            val hasSegments = lines.any {
                it.startsWith("#EXTINF:", ignoreCase = true) ||
                    it.startsWith("#EXT-X-TARGETDURATION:", ignoreCase = true)
            }
            val hasEndList = lines.any { it.equals("#EXT-X-ENDLIST", ignoreCase = true) }
            val isLive = hasSegments && !hasEndList
            return HlsParseResult(
                variants = emptyList(),
                isLive = isLive,
                isMaster = false,
            )
        }

        val parsedVariants = mutableListOf<VideoQualityVariant>()
        val seenUrls = hashSetOf<String>()
        val baseUri = runCatching { URI(masterUrl) }.getOrNull()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val attrs = line.substringAfter(':', "")
                var nextIdx = i + 1
                while (nextIdx < lines.size && (lines[nextIdx].isBlank() || lines[nextIdx].startsWith("#"))) {
                    nextIdx++
                }
                if (nextIdx < lines.size) {
                    val rawUri = lines[nextIdx]
                    val resolvedUrl = resolveVariantUrl(baseUri, masterUrl, rawUri)
                    if (resolvedUrl != null &&
                        !AdBlockerEngine.isAdUrl(resolvedUrl) &&
                        seenUrls.add(resolvedUrl)
                    ) {
                        val resMatch = RESOLUTION_REGEX.find(attrs)
                        val height = resMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                        val width = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                        val normalizedHeight = when {
                            height > 0 -> height
                            width >= 3840 -> 2160
                            width >= 2560 -> 1440
                            width >= 1920 -> 1080
                            width >= 1280 -> 720
                            width >= 854 -> 480
                            width >= 640 -> 360
                            width >= 426 -> 240
                            else -> 0
                        }
                        val bandwidth = BANDWIDTH_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                        val codecs = CODECS_REGEX.find(attrs)?.groupValues?.getOrNull(1)
                        val name = NAME_REGEX.find(attrs)?.groupValues?.getOrNull(1)

                        if (!isAudioOnlyCodecs(codecs, resolvedUrl, name)) {
                            val rawLabel = when {
                                normalizedHeight > 0 -> "${normalizedHeight}p"
                                !name.isNullOrBlank() -> name.trim()
                                bandwidth > 0L -> "${(bandwidth / 1000L).coerceAtLeast(1L)} kbps"
                                else -> "Variant ${parsedVariants.size + 1}"
                            }
                            parsedVariants.add(
                                VideoQualityVariant(
                                    label = rawLabel,
                                    url = resolvedUrl,
                                    resolutionHeight = normalizedHeight,
                                    bandwidthBps = bandwidth,
                                    isAutoMaster = false,
                                ),
                            )
                        }
                    }
                    i = nextIdx
                }
            }
            i++
        }

        // Disambiguate duplicate height labels (e.g. two 720p bitrates) cleanly
        val labelCounts = parsedVariants.groupingBy { it.label }.eachCount()
        val disambiguated = parsedVariants
            .sortedWith(
                compareByDescending<VideoQualityVariant> { it.resolutionHeight }
                    .thenByDescending { it.bandwidthBps },
            )
            .map { variant ->
                if ((labelCounts[variant.label] ?: 0) > 1 && variant.bandwidthBps > 0L) {
                    val mbps = String.format(Locale.US, "%.1f Mbps", variant.bandwidthBps / 1_000_000.0)
                    variant.copy(label = "${variant.label} ($mbps)")
                } else {
                    variant
                }
            }

        val finalList = if (disambiguated.isNotEmpty() && !AdBlockerEngine.isAdUrl(masterUrl)) {
            listOf(
                VideoQualityVariant(
                    label = "Auto (Master)",
                    url = masterUrl,
                    resolutionHeight = 0,
                    bandwidthBps = 0L,
                    isAutoMaster = true,
                ),
            ) + disambiguated.filterNot { it.url == masterUrl }
        } else {
            disambiguated
        }

        return HlsParseResult(
            variants = finalList,
            isLive = false,
            isMaster = true,
        )
    }

    fun assessPlaylistBody(playlistUrl: String, playlistBody: String): HlsDownloadAssessment {
        if (playlistBody.isBlank() || !playlistBody.contains("#EXTM3U", ignoreCase = true)) {
            return HlsDownloadAssessment(
                status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                resolvedPlaylistUrl = playlistUrl,
            )
        }
        val lines = playlistBody.lines().map { it.trim() }
        val hasEncryptionOrFmp4Init = lines.any { line ->
            (line.startsWith("#EXT-X-KEY:", ignoreCase = true) && !line.contains("METHOD=NONE", ignoreCase = true)) ||
                line.startsWith("#EXT-X-SESSION-KEY:", ignoreCase = true) ||
                line.startsWith("#EXT-X-MAP:", ignoreCase = true)
        }
        if (hasEncryptionOrFmp4Init) {
            return HlsDownloadAssessment(
                status = HlsDownloadProtection.ENCRYPTED_OR_PROTECTED,
                resolvedPlaylistUrl = playlistUrl,
            )
        }

        val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true) }
        if (isMaster) {
            val master = parseMasterPlaylist(playlistUrl, playlistBody)
            val bestVariant = master.variants.firstOrNull { !it.isAutoMaster }
            return if (bestVariant != null) {
                HlsDownloadAssessment(
                    status = HlsDownloadProtection.DOWNLOADABLE_TS,
                    resolvedPlaylistUrl = bestVariant.url,
                )
            } else {
                HlsDownloadAssessment(
                    status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                    resolvedPlaylistUrl = playlistUrl,
                )
            }
        }

        val hasSegmentsTag = lines.any {
            it.startsWith("#EXTINF:", ignoreCase = true) ||
                it.startsWith("#EXT-X-TARGETDURATION:", ignoreCase = true)
        }
        val hasEndList = lines.any { it.equals("#EXT-X-ENDLIST", ignoreCase = true) }
        if (hasSegmentsTag && !hasEndList) {
            return HlsDownloadAssessment(
                status = HlsDownloadProtection.LIVE_UNSUPPORTED,
                resolvedPlaylistUrl = playlistUrl,
            )
        }

        val baseUri = runCatching { URI(playlistUrl) }.getOrNull()
        val segments = buildList {
            for (line in lines) {
                if (line.isBlank() || line.startsWith("#")) continue
                val resolved = resolveVariantUrl(baseUri, playlistUrl, line) ?: continue
                if (!AdBlockerEngine.isAdUrl(resolved)) {
                    add(resolved)
                }
            }
        }

        if (segments.isEmpty()) {
            return HlsDownloadAssessment(
                status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                resolvedPlaylistUrl = playlistUrl,
            )
        }

        val looksEncryptedOrFmp4Segment = segments.take(3).any { seg ->
            val path = runCatching { URI(seg).path?.lowercase(Locale.US).orEmpty() }
                .getOrDefault(seg.lowercase(Locale.US).substringBefore('?'))
            path.endsWith(".m4s") || path.endsWith(".mp4") || path.endsWith(".cmfv")
        }
        if (looksEncryptedOrFmp4Segment) {
            return HlsDownloadAssessment(
                status = HlsDownloadProtection.ENCRYPTED_OR_PROTECTED,
                resolvedPlaylistUrl = playlistUrl,
            )
        }

        return HlsDownloadAssessment(
            status = HlsDownloadProtection.DOWNLOADABLE_TS,
            resolvedPlaylistUrl = playlistUrl,
            segmentUrls = segments,
        )
    }

    private fun resolveVariantUrl(baseUri: URI?, masterUrl: String, rawUri: String): String? {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return runCatching {
            baseUri?.resolve(trimmed)?.toString()
                ?: URI(masterUrl).resolve(trimmed).toString()
        }.getOrNull()
    }

    suspend fun assessForDownload(
        playlistUrl: String,
        userAgent: String,
        referer: String?,
        originHeader: String? = null,
    ): HlsDownloadAssessment = withContext(Dispatchers.IO) {
        try {
            if ((!playlistUrl.startsWith("http://", ignoreCase = true) &&
                    !playlistUrl.startsWith("https://", ignoreCase = true)) ||
                AdBlockerEngine.isAdUrl(playlistUrl) ||
                isAudioOnlyPlaylistUrl(playlistUrl)
            ) {
                return@withContext HlsDownloadAssessment(
                    status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                    resolvedPlaylistUrl = playlistUrl,
                )
            }

            val firstFetch = fetchManifestWithMeta(playlistUrl, userAgent, referer, originHeader)
                ?: return@withContext HlsDownloadAssessment(
                    status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                    resolvedPlaylistUrl = playlistUrl,
                    httpCode = 403,
                )
            if (firstFetch.body == null) {
                return@withContext HlsDownloadAssessment(
                    status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                    resolvedPlaylistUrl = playlistUrl,
                    httpCode = firstFetch.code,
                )
            }

            val firstAssessment = assessPlaylistBody(playlistUrl, firstFetch.body)
            if (firstAssessment.status == HlsDownloadProtection.DOWNLOADABLE_TS &&
                firstAssessment.segmentUrls.isEmpty() &&
                firstAssessment.resolvedPlaylistUrl != playlistUrl
            ) {
                // Master playlist resolved to best quality variant URL; fetch that media playlist now
                val variantUrl = firstAssessment.resolvedPlaylistUrl
                val variantFetch = fetchManifestWithMeta(variantUrl, userAgent, referer, originHeader)
                    ?: return@withContext HlsDownloadAssessment(
                        status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                        resolvedPlaylistUrl = variantUrl,
                        httpCode = 403,
                    )
                if (variantFetch.body == null) {
                    return@withContext HlsDownloadAssessment(
                        status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                        resolvedPlaylistUrl = variantUrl,
                        httpCode = variantFetch.code,
                    )
                }
                return@withContext assessPlaylistBody(variantUrl, variantFetch.body)
            }
            firstAssessment
        } catch (_: Throwable) {
            HlsDownloadAssessment(
                status = HlsDownloadProtection.BLOCKED_OR_RESTRICTED,
                resolvedPlaylistUrl = playlistUrl,
            )
        }
    }

    suspend fun fetchAndParse(
        masterUrl: String,
        userAgent: String,
        referer: String?,
    ): HlsParseResult = withContext(Dispatchers.IO) {
        try {
            if ((!masterUrl.startsWith("http://", ignoreCase = true) &&
                    !masterUrl.startsWith("https://", ignoreCase = true)) ||
                AdBlockerEngine.isAdUrl(masterUrl) ||
                isAudioOnlyPlaylistUrl(masterUrl)
            ) {
                return@withContext HlsParseResult(emptyList(), isLive = false, isMaster = false)
            }

            val fetched = fetchManifestWithMeta(masterUrl, userAgent, referer, null)
            val finalBody = fetched?.body
                ?: return@withContext HlsParseResult(emptyList(), isLive = false, isMaster = false)

            parseMasterPlaylist(masterUrl, finalBody)
        } catch (_: Throwable) {
            HlsParseResult(emptyList(), isLive = false, isMaster = false)
        }
    }

    private data class ManifestFetchResult(
        val code: Int,
        val body: String?,
    )

    private fun fetchManifestWithMeta(
        url: String,
        userAgent: String,
        referer: String?,
        originHeader: String?,
    ): ManifestFetchResult? {
        val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
        val streamOriginReferer = runCatching {
            val uri = URI(url)
            if (!uri.scheme.isNullOrBlank() && !uri.authority.isNullOrBlank()) {
                "${uri.scheme}://${uri.authority}/"
            } else {
                null
            }
        }.getOrNull()
        val refererCandidates = listOfNotNull(
            referer?.takeIf { it.isNotBlank() },
            streamOriginReferer?.takeIf { it != referer },
            null,
        ).distinct()

        var lastCode = 0
        for (candidateRef in refererCandidates) {
            val res = executeManifestRequest(url, userAgent, cookies, candidateRef, originHeader)
            lastCode = res.code
            if (res.body != null) return res
        }
        val bare = executeManifestRequest(url, userAgent, cookies, null, null)
        return if (bare.body != null) bare else ManifestFetchResult(code = bare.code.takeIf { it > 0 } ?: lastCode, body = null)
    }

    private fun executeManifestRequest(
        url: String,
        userAgent: String,
        cookies: String?,
        referer: String?,
        explicitOrigin: String?,
    ): ManifestFetchResult {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegURL, */*")
        if (!cookies.isNullOrBlank()) {
            builder.header("Cookie", cookies)
        }
        if (!referer.isNullOrBlank() &&
            (referer.startsWith("http://", ignoreCase = true) ||
                referer.startsWith("https://", ignoreCase = true))
        ) {
            builder.header("Referer", referer)
            val resolvedOrigin = explicitOrigin?.takeIf { it.isNotBlank() } ?: runCatching {
                val uri = URI(referer)
                if (!uri.scheme.isNullOrBlank() && !uri.authority.isNullOrBlank()) {
                    "${uri.scheme}://${uri.authority}"
                } else {
                    null
                }
            }.getOrNull()
            if (!resolvedOrigin.isNullOrBlank()) {
                builder.header("Origin", resolvedOrigin)
            }
        } else if (!explicitOrigin.isNullOrBlank()) {
            builder.header("Origin", explicitOrigin)
        }
        return CustomDnsResolver.sharedHttpClient.newCall(builder.build()).execute().use { resp ->
            runCatching {
                val cm = CookieManager.getInstance()
                val finalUrl = resp.request.url.toString()
                resp.headers("Set-Cookie").forEach { cookie ->
                    if (cookie.isNotBlank()) cm.setCookie(finalUrl, cookie)
                }
            }
            if (!resp.isSuccessful) return@use ManifestFetchResult(resp.code, null)
            val body = resp.body?.string()?.takeIf { it.contains("#EXTM3U", ignoreCase = true) }
            ManifestFetchResult(resp.code, body)
        }
    }
}
