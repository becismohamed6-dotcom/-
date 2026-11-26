package com.example.data

import android.net.Uri
import com.example.model.DetectedVideo
import com.example.model.VideoSourceType
import java.net.URI
import java.util.Locale

object VideoSnifferEngine {

    private val videoExtensions = listOf(".mp4", ".webm", ".mkv", ".m3u8", ".mov", ".m4v")
    private val ignoredExtensions = listOf(
        ".ts", ".m4s", ".vtt", ".srt", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".css", ".js",
        ".mp3", ".aac", ".m4a", ".ogg", ".wav", ".flac",
    )
    private val QUALITY_HINT_REGEX = Regex(
        pattern = "(?:^|[/_?&=-])(2160p|1440p|1080p|720p|480p|360p|240p|144p|2160|1440|1080|720|480|360|240)(?:$|[/_?&=-]|\\.m3u8|\\.mp4)",
        option = RegexOption.IGNORE_CASE,
    )

    private val FRAGMENT_FILENAME_REGEX = Regex(
        pattern = "(?:^|[/_-])(?:init|seg|segment|chunk|frag|fragment)[_-]?\\d*\\.(?:mp4|m4v|webm|mov|m4s|ts)$",
        option = RegexOption.IGNORE_CASE,
    )
    private val BYTE_RANGE_QUERY_REGEX = Regex(
        pattern = "(?:^|[?&])(?:bytestart|byteend|range=\\d+-\\d+|sq=\\d+)(?:&|$|=)",
        option = RegexOption.IGNORE_CASE,
    )
    private val MICRO_NOISE_PATH_REGEX = Regex(
        pattern = "(?:/sprites?/|/spacer\\.|/blank\\.|(?:^|[/_-])1x1\\.(?:mp4|webm|gif)$)",
        option = RegexOption.IGNORE_CASE,
    )
    private val CACHE_BUST_QUERY_PARAM_REGEX = Regex(
        pattern = "([?&])(?:_|cb|rnd|rand|nocache)=[^&]*",
        option = RegexOption.IGNORE_CASE,
    )

    fun isAdOrTrackerVideoUrl(url: String?): Boolean {
        return AdBlockerEngine.isAdUrl(url)
    }

    fun isAudioOnlyUrl(url: String?, mimeHint: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        val cleanMime = mimeHint.orEmpty().lowercase(Locale.US).trim()
        if (cleanMime.startsWith("audio/")) return true
        return HlsPlaylistParser.isAudioOnlyPlaylistUrl(url)
    }

    fun isNoiseOrFragmentVideoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        if (trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return false
        }
        val lower = trimmed.lowercase(Locale.US)
        if (BYTE_RANGE_QUERY_REGEX.containsMatchIn(lower)) return true
        val path = runCatching { URI(trimmed).path?.lowercase(Locale.US).orEmpty() }
            .getOrDefault(lower.substringBefore('?'))
        if (FRAGMENT_FILENAME_REGEX.containsMatchIn(path)) return true
        if (MICRO_NOISE_PATH_REGEX.containsMatchIn(path)) return true
        return false
    }

    internal fun normalizeStreamDedupeKey(url: String): String {
        val stripped = CACHE_BUST_QUERY_PARAM_REGEX.replace(url.trim()) { mr ->
            mr.groupValues[1]
        }
        return stripped
            .replace("?&", "?")
            .replace("&&", "&")
            .trimEnd('?', '&')
    }

    fun extractQualityHintFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val lower = url.lowercase(Locale.US)
        val match = QUALITY_HINT_REGEX.find(lower)?.groupValues?.getOrNull(1)
        if (!match.isNullOrBlank()) {
            return if (match.endsWith("p")) match else "${match}p"
        }
        if (lower.contains("/4k") || lower.contains("_4k") || lower.contains("-4k")) {
            return "2160p"
        }
        val path = runCatching { URI(url.trim()).path?.lowercase(Locale.US).orEmpty() }
            .getOrDefault(lower.substringBefore('?'))
        val fileName = path.substringAfterLast('/', "")
        if (fileName.startsWith("master.") ||
            fileName.startsWith("playlist.") ||
            fileName.startsWith("index.") ||
            fileName.startsWith("manifest.")
        ) {
            return "Auto (Master)"
        }
        if (path.contains("/live/") || fileName.startsWith("live.")) {
            return "LIVE"
        }
        return null
    }

    fun buildHlsFormatLabel(qualityLabel: String?, isLive: Boolean): String {
        return when {
            isLive -> "HLS • LIVE"
            qualityLabel == "Auto (Master)" -> "HLS • Auto"
            !qualityLabel.isNullOrBlank() -> "HLS • $qualityLabel"
            else -> "HLS"
        }
    }

    fun isGenuineDownloadableVideoUrl(url: String?, pageUrl: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        if (trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return false
        }
        if (isAdOrTrackerVideoUrl(trimmed) || isAudioOnlyUrl(trimmed)) return false
        if (isRestrictedVideoPlatform(trimmed) || isRestrictedVideoPlatform(pageUrl)) return false
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
        return scheme == "http" || scheme == "https"
    }

    fun inspectNetworkRequest(
        url: String?,
        pageTitle: String?,
        pageUrl: String? = null,
        requestReferer: String? = null,
        requestOrigin: String? = null,
        requestUserAgent: String? = null,
    ): DetectedVideo? {
        return try {
            if (url.isNullOrBlank() ||
                url.startsWith("blob:", ignoreCase = true) ||
                url.startsWith("data:", ignoreCase = true)
            ) {
                return null
            }
            if (isAdOrTrackerVideoUrl(url) ||
                isAudioOnlyUrl(url) ||
                isNoiseOrFragmentVideoUrl(url)
            ) {
                return null
            }

            val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return null
            val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null

            val path = parsed.path?.lowercase(Locale.US).orEmpty()
            if (ignoredExtensions.any { path.endsWith(it) }) return null

            val matchedExt = videoExtensions.firstOrNull { path.endsWith(it) }
            val lowerUrl = url.lowercase(Locale.US)
            val hlsQueryMatch = lowerUrl.contains(".m3u8") ||
                lowerUrl.contains("format=m3u8") ||
                lowerUrl.contains("type=m3u8") ||
                lowerUrl.contains("application/vnd.apple.mpegurl") ||
                lowerUrl.contains("application/x-mpegurl")
            val mimeQueryMatch = lowerUrl.contains("mime=video%2f") ||
                lowerUrl.contains("mime=video/") ||
                lowerUrl.contains("format=mp4") ||
                lowerUrl.contains("format=webm") ||
                hlsQueryMatch

            if (matchedExt == null && !mimeQueryMatch) return null

            val isHls = matchedExt == ".m3u8" || hlsQueryMatch
            val qualityHint = extractQualityHintFromUrl(url)
            val isLiveHint = qualityHint == "LIVE"

            val baseFormat = when {
                isHls -> "HLS"
                matchedExt == ".webm" || lowerUrl.contains("webm") -> "WEBM"
                matchedExt == ".mkv" -> "MKV"
                matchedExt == ".mov" -> "MOV"
                matchedExt == ".m4v" -> "M4V"
                else -> "MP4"
            }

            val formatLabel = if (isHls) {
                buildHlsFormatLabel(qualityHint, isLiveHint)
            } else {
                baseFormat
            }

            val mimeType = when (baseFormat) {
                "HLS" -> "application/x-mpegURL"
                "WEBM" -> "video/webm"
                "MKV" -> "video/x-matroska"
                "MOV" -> "video/quicktime"
                else -> "video/mp4"
            }

            val fileName = deriveDisplayTitle(parsed, pageTitle.orEmpty(), baseFormat)
            val downloadable = isGenuineDownloadableVideoUrl(url, pageUrl)
            val resolvedQualityLabel = qualityHint ?: if (isLiveHint) "LIVE" else ""
            val score = computeQualityScore(
                url = url,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.SNIFFED_NETWORK,
                videoWidth = 0,
                videoHeight = 0,
                durationSec = 0.0,
                isActivelyPlaying = false,
                sizeBytes = -1L,
                isBlobStream = false,
                isLive = isLiveHint,
                qualityLabel = resolvedQualityLabel,
            )

            DetectedVideo(
                url = url,
                title = fileName,
                mimeType = mimeType,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.SNIFFED_NETWORK,
                isLive = isLiveHint,
                qualityLabel = resolvedQualityLabel,
                qualityScore = score,
                pageUrl = pageUrl.orEmpty(),
                isDownloadable = downloadable,
                isBlobStream = false,
                requestReferer = requestReferer.orEmpty(),
                requestOrigin = requestOrigin.orEmpty(),
                requestUserAgent = requestUserAgent.orEmpty(),
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun fromDomVideo(
        url: String?,
        pageTitle: String?,
        mimeHint: String?,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
        durationSec: Double = 0.0,
        isActivelyPlaying: Boolean = false,
        pageUrl: String? = null,
        isLive: Boolean = false,
    ): DetectedVideo? {
        return try {
            if (url.isNullOrBlank() || url.startsWith("data:", ignoreCase = true)) {
                return null
            }
            val trimmedUrl = url.trim()
            if (isAdOrTrackerVideoUrl(trimmedUrl) ||
                isAudioOnlyUrl(trimmedUrl, mimeHint) ||
                isNoiseOrFragmentVideoUrl(trimmedUrl)
            ) {
                return null
            }

            // Drop obvious tiny/invisible short ad or UI-loop clips
            if (!isLive && videoWidth in 1..159 && videoHeight in 1..119 && durationSec in 0.1..15.0) {
                return null
            }

            val isBlob = trimmedUrl.startsWith("blob:", ignoreCase = true)
            if (isBlob) {
                val hasRealContentSignal = isLive ||
                    videoWidth >= 240 ||
                    videoHeight >= 150 ||
                    isActivelyPlaying ||
                    durationSec >= 20.0
                if (!hasRealContentSignal) return null

                val cleanTitle = pageTitle.orEmpty()
                    .replace(Regex("[^\\p{L}\\p{N}\\s_-]"), "")
                    .trim()
                    .take(40)
                    .ifBlank { "Stream" }
                val mime = mimeHint?.takeIf { it.isNotBlank() } ?: "video/mp4"
                val fmt = if (isLive) "LIVE" else "STREAM"
                val score = computeQualityScore(
                    url = trimmedUrl,
                    formatLabel = fmt,
                    sourceType = VideoSourceType.DOM_ELEMENT,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    durationSec = durationSec,
                    isActivelyPlaying = isActivelyPlaying,
                    sizeBytes = -1L,
                    isBlobStream = true,
                    isLive = isLive,
                )
                return DetectedVideo(
                    url = trimmedUrl,
                    title = cleanTitle,
                    mimeType = mime,
                    formatLabel = fmt,
                    sourceType = VideoSourceType.DOM_ELEMENT,
                    sizeBytes = -1L,
                    isProbingSize = false,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    durationSec = durationSec,
                    isActivelyPlaying = isActivelyPlaying,
                    isLive = isLive,
                    qualityLabel = if (isLive) "LIVE" else if (videoHeight >= 240) "${videoHeight}p" else "",
                    qualityScore = score,
                    pageUrl = pageUrl.orEmpty(),
                    isDownloadable = false,
                    isBlobStream = true,
                )
            }

            val parsed = runCatching { URI(trimmedUrl) }.getOrNull() ?: return null
            val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null

            val path = parsed.path?.lowercase(Locale.US).orEmpty()
            if (ignoredExtensions.any { path.endsWith(it) }) return null

            val isHls = path.endsWith(".m3u8") || mimeHint?.contains("mpegurl", ignoreCase = true) == true
            val qualityHint = extractQualityHintFromUrl(trimmedUrl)
                ?: if (videoHeight >= 240) "${videoHeight}p" else null
            val effectiveLive = isLive || qualityHint == "LIVE"

            val baseFormat = when {
                isHls -> "HLS"
                path.endsWith(".webm") || mimeHint?.contains("webm", ignoreCase = true) == true -> "WEBM"
                path.endsWith(".mkv") || mimeHint?.contains("matroska", ignoreCase = true) == true -> "MKV"
                path.endsWith(".mov") -> "MOV"
                else -> "MP4"
            }
            val formatLabel = if (isHls) {
                buildHlsFormatLabel(qualityHint, effectiveLive)
            } else {
                baseFormat
            }
            val mimeType = if (!mimeHint.isNullOrBlank()) mimeHint else when (baseFormat) {
                "HLS" -> "application/x-mpegURL"
                "WEBM" -> "video/webm"
                "MKV" -> "video/x-matroska"
                else -> "video/mp4"
            }

            val downloadable = isGenuineDownloadableVideoUrl(trimmedUrl, pageUrl)
            val resolvedQuality = qualityHint ?: if (effectiveLive) "LIVE" else ""
            val score = computeQualityScore(
                url = trimmedUrl,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.DOM_ELEMENT,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                durationSec = durationSec,
                isActivelyPlaying = isActivelyPlaying,
                sizeBytes = -1L,
                isBlobStream = false,
                isLive = effectiveLive,
                qualityLabel = resolvedQuality,
            )

            DetectedVideo(
                url = trimmedUrl,
                title = deriveDisplayTitle(parsed, pageTitle.orEmpty(), baseFormat),
                mimeType = mimeType,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.DOM_ELEMENT,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                durationSec = durationSec,
                isActivelyPlaying = isActivelyPlaying,
                isLive = effectiveLive,
                qualityLabel = resolvedQuality,
                qualityScore = score,
                pageUrl = pageUrl.orEmpty(),
                isDownloadable = downloadable,
                isBlobStream = false,
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun computeQualityScore(
        url: String,
        formatLabel: String,
        sourceType: VideoSourceType,
        videoWidth: Int,
        videoHeight: Int,
        durationSec: Double,
        isActivelyPlaying: Boolean,
        sizeBytes: Long,
        isBlobStream: Boolean = url.startsWith("blob:", ignoreCase = true),
        isLive: Boolean = false,
        qualityLabel: String = "",
    ): Int {
        if (isAdOrTrackerVideoUrl(url) || isAudioOnlyUrl(url)) return -10_000
        var score = 0
        if (isActivelyPlaying) score += 1000
        if (isLive) score += 320

        when {
            videoWidth >= 1280 || videoHeight >= 720 -> score += 500
            videoWidth >= 640 || videoHeight >= 360 -> score += 350
            videoWidth >= 240 || videoHeight >= 150 -> score += 200
            videoWidth in 1..239 && videoHeight in 1..149 -> score -= 350
        }

        when {
            durationSec >= 120.0 -> score += 350
            durationSec >= 45.0 -> score += 220
            durationSec >= 20.0 -> score += 120
            !isLive && durationSec > 0.0 && durationSec <= 15.0 -> score -= 200
        }

        if (sourceType == VideoSourceType.DOM_ELEMENT) score += 120
        val isHlsFormat = formatLabel.startsWith("HLS", ignoreCase = true)
        if (isHlsFormat || formatLabel.startsWith("MP4", ignoreCase = true)) score += 60
        if (!isBlobStream) score += 250 else score -= 100

        if (qualityLabel == "Auto (Master)" || formatLabel.contains("Auto", ignoreCase = true)) {
            score += 260
        } else {
            val parsedHeight = qualityLabel.removeSuffix("p").toIntOrNull() ?: 0
            when {
                parsedHeight >= 1080 -> score += 140
                parsedHeight >= 720 -> score += 100
                parsedHeight >= 480 -> score += 60
                parsedHeight >= 360 -> score += 30
            }
        }

        when {
            sizeBytes >= 10_000_000L -> score += 240
            sizeBytes >= 2_000_000L -> score += 140
            sizeBytes in 1L..250_000L -> score -= 180
        }

        return score
    }

    fun prioritizeVideos(videos: List<DetectedVideo>): List<DetectedVideo> {
        val nonAd = videos
            .filterNot {
                isAdOrTrackerVideoUrl(it.url) ||
                    isAudioOnlyUrl(it.url, it.mimeType) ||
                    isNoiseOrFragmentVideoUrl(it.url)
            }
            .filterNot {
                !it.isLive && !it.isActivelyPlaying && (
                    (it.durationSec in 0.1..5.0 && it.sizeBytes < 500_000L) ||
                        (it.sizeBytes in 1L..120_000L)
                    )
            }
        if (nonAd.isEmpty()) return emptyList()

        // Collapse duplicate sub-variant HLS playlists into their owning master playlist when present
        val masters = nonAd.filter { it.qualityVariants.size > 1 }
        val collapsedByMasters = if (masters.isEmpty()) {
            nonAd
        } else {
            val childVariantUrlsToMasterUrl = hashMapOf<String, String>()
            masters.forEach { master ->
                val masterKey = normalizeStreamDedupeKey(master.url)
                master.qualityVariants
                    .filter { !it.isAutoMaster && normalizeStreamDedupeKey(it.url) != masterKey }
                    .forEach { variant ->
                        childVariantUrlsToMasterUrl.putIfAbsent(normalizeStreamDedupeKey(variant.url), masterKey)
                    }
            }
            val absorbedChildStats = hashMapOf<String, List<DetectedVideo>>()
            val retained = mutableListOf<DetectedVideo>()
            nonAd.forEach { item ->
                val itemKey = normalizeStreamDedupeKey(item.url)
                val ownerMasterKey = childVariantUrlsToMasterUrl[itemKey]
                if (ownerMasterKey != null) {
                    absorbedChildStats[ownerMasterKey] = absorbedChildStats[ownerMasterKey].orEmpty() + item
                } else {
                    retained.add(item)
                }
            }
            retained.map { item ->
                val children = absorbedChildStats[normalizeStreamDedupeKey(item.url)]
                if (children.isNullOrEmpty()) {
                    item
                } else {
                    val activeChild = children.any { it.isActivelyPlaying }
                    val w = maxOf(item.videoWidth, children.maxOf { it.videoWidth })
                    val h = maxOf(item.videoHeight, children.maxOf { it.videoHeight })
                    val dur = maxOf(item.durationSec, children.maxOf { it.durationSec })
                    val ref = item.requestReferer.ifBlank { children.firstNotNullOfOrNull { it.requestReferer.ifBlank { null } }.orEmpty() }
                    val org = item.requestOrigin.ifBlank { children.firstNotNullOfOrNull { it.requestOrigin.ifBlank { null } }.orEmpty() }
                    val ua = item.requestUserAgent.ifBlank { children.firstNotNullOfOrNull { it.requestUserAgent.ifBlank { null } }.orEmpty() }
                    val active = item.isActivelyPlaying || activeChild
                    item.copy(
                        videoWidth = w,
                        videoHeight = h,
                        durationSec = dur,
                        isActivelyPlaying = active,
                        requestReferer = ref,
                        requestOrigin = org,
                        requestUserAgent = ua,
                        qualityScore = computeQualityScore(
                            url = item.url,
                            formatLabel = item.formatLabel,
                            sourceType = item.sourceType,
                            videoWidth = w,
                            videoHeight = h,
                            durationSec = dur,
                            isActivelyPlaying = active,
                            sizeBytes = item.sizeBytes,
                            isBlobStream = item.isBlobStream,
                            isLive = item.isLive,
                            qualityLabel = item.qualityLabel,
                        ),
                    )
                }
            }
        }

        val hasStrongRealVideo = collapsedByMasters.any {
            it.qualityScore >= 150 || it.isLive || it.durationSec >= 20.0 || it.videoWidth >= 240 || it.videoHeight >= 150 || it.sizeBytes >= 1_000_000L
        }
        val filtered = if (hasStrongRealVideo) {
            collapsedByMasters.filter { it.qualityScore >= -50 || it.isActivelyPlaying || it.isLive }
        } else {
            collapsedByMasters
        }
        val hasDirectHttpStream = filtered.any { !it.isBlobStream }
        val streamPreferred = if (hasDirectHttpStream) {
            filtered.filterNot { it.isBlobStream }
        } else {
            filtered
        }

        return streamPreferred
            .sortedWith(
                compareBy<DetectedVideo> { it.isBlobStream }
                    .thenByDescending { it.isActivelyPlaying }
                    .thenByDescending { it.isLive }
                    .thenByDescending { it.qualityScore }
                    .thenByDescending { it.sizeBytes }
                    .thenByDescending { it.detectedAtMs },
            )
            .distinctBy { normalizeStreamDedupeKey(it.url) }
    }

    fun selectBestPlayableVideo(videos: List<DetectedVideo>): DetectedVideo? {
        return prioritizeVideos(videos).firstOrNull()
    }

    fun isGenuineContentVideoForFloatingPlayer(
        video: DetectedVideo?,
        pageHost: String? = null,
    ): Boolean {
        if (video == null) return false
        if (isAdOrTrackerVideoUrl(video.url) ||
            isAudioOnlyUrl(video.url, video.mimeType) ||
            AdBlockerEngine.isSuspiciousRedirectUrl(video.url, pageHost)
        ) {
            return false
        }
        val isHls = video.formatLabel.startsWith("HLS", ignoreCase = true) ||
            video.url.contains(".m3u8", ignoreCase = true)
        if (isHls || video.isLive) return true
        if (video.isActivelyPlaying) return true
        if (!video.isBlobStream && (video.qualityScore >= 120 || video.durationSec >= 15.0 || video.videoWidth >= 240 || video.sizeBytes >= 500_000L)) {
            return true
        }
        return video.qualityScore >= 180
    }

    fun shouldShowFloatingVideoIndicator(
        isTabActivelyPlaying: Boolean,
        video: DetectedVideo?,
        pageHost: String? = null,
    ): Boolean {
        if (!isTabActivelyPlaying) return false
        return isGenuineContentVideoForFloatingPlayer(video, pageHost)
    }

    fun buildSetPlaybackSpeedJs(speed: Float): String {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        return """
            (function() {
                try {
                    window.__sbPlaybackSpeed = $clamped;
                    function applySpeedToNode(root, depth) {
                        if (!root || depth > 3) return;
                        if (root.querySelectorAll) {
                            var vids = root.querySelectorAll('video');
                            for (var i = 0; i < vids.length; i++) {
                                vids[i].playbackRate = $clamped;
                            }
                            var all = root.querySelectorAll('*');
                            for (var s = 0; s < all.length; s++) {
                                if (all[s].shadowRoot) {
                                    applySpeedToNode(all[s].shadowRoot, depth + 1);
                                }
                            }
                            var iframes = root.querySelectorAll('iframe');
                            for (var j = 0; j < iframes.length; j++) {
                                try {
                                    var fdoc = iframes[j].contentDocument || (iframes[j].contentWindow && iframes[j].contentWindow.document);
                                    if (fdoc) applySpeedToNode(fdoc, depth + 1);
                                } catch (e) {}
                            }
                        }
                    }
                    applySpeedToNode(document, 0);
                } catch (e) {}
            })();
        """.trimIndent()
    }

    fun buildSetDisplayScaleJs(scaleIndex: Int): String {
        val objectFit = when (scaleIndex % 3) {
            1 -> "fill"
            2 -> "cover"
            else -> "contain"
        }
        return """
            (function() {
                try {
                    window.__sbDisplayScaleMode = '$objectFit';
                    function applyScaleToNode(root, depth) {
                        if (!root || depth > 3) return;
                        if (root.querySelectorAll) {
                            var vids = root.querySelectorAll('video');
                            for (var i = 0; i < vids.length; i++) {
                                vids[i].style.objectFit = '$objectFit';
                            }
                            var all = root.querySelectorAll('*');
                            for (var s = 0; s < all.length; s++) {
                                if (all[s].shadowRoot) {
                                    applyScaleToNode(all[s].shadowRoot, depth + 1);
                                }
                            }
                            var iframes = root.querySelectorAll('iframe');
                            for (var j = 0; j < iframes.length; j++) {
                                try {
                                    var fdoc = iframes[j].contentDocument || (iframes[j].contentWindow && iframes[j].contentWindow.document);
                                    if (fdoc) applyScaleToNode(fdoc, depth + 1);
                                } catch (e) {}
                            }
                        }
                    }
                    applyScaleToNode(document, 0);
                } catch (e) {}
            })();
        """.trimIndent()
    }

    const val PAUSE_ALL_VIDEOS_JS: String = """
        (function() {
            try {
                function pauseNode(root, depth) {
                    if (!root || depth > 3) return;
                    if (root.querySelectorAll) {
                        var vids = root.querySelectorAll('video');
                        for (var i = 0; i < vids.length; i++) {
                            vids[i].__sbAdvancing = false;
                            if (!vids[i].paused) vids[i].pause();
                        }
                        var all = root.querySelectorAll('*');
                        for (var s = 0; s < all.length; s++) {
                            if (all[s].shadowRoot) {
                                pauseNode(all[s].shadowRoot, depth + 1);
                            }
                        }
                        var iframes = root.querySelectorAll('iframe');
                        for (var j = 0; j < iframes.length; j++) {
                            try {
                                var fdoc = iframes[j].contentDocument || (iframes[j].contentWindow && iframes[j].contentWindow.document);
                                if (fdoc) pauseNode(fdoc, depth + 1);
                            } catch (e) {}
                        }
                    }
                }
                pauseNode(document, 0);
                window.__sbWasPlaying = false;
            } catch (e) {}
        })();
    """

    private fun deriveDisplayTitle(uri: URI, pageTitle: String, formatLabel: String): String {
        val rawPath = uri.path.orEmpty().trimEnd('/')
        val lastSegment = rawPath.substringAfterLast('/', "").trim()
        val ext = if (formatLabel.startsWith("HLS", ignoreCase = true)) "m3u8" else formatLabel.lowercase(Locale.US)
        if (lastSegment.isNotBlank() && lastSegment.length <= 64 && lastSegment.contains('.')) {
            return lastSegment
        }
        val cleanPageTitle = pageTitle
            .replace(Regex("[^\\p{L}\\p{N}\\s_-]"), "")
            .trim()
            .take(40)
            .ifBlank { "video_${System.currentTimeMillis() % 10000}" }
        return "$cleanPageTitle.$ext"
    }

    const val VIDEO_SCAN_AND_HOOK_JS: String = """
        (function() {
            try {
                if (!window.SuperBrowserVideo) return;
                var adUrlPattern = /(doubleclick|googlesyndication|popads|popcash|exoclick|adsterra|vast|vpaid|preroll|midroll|postroll|\/ads\/|\/ad\/|ad_slot|adtag)/i;
                function isInsideAdContainer(v) {
                    try {
                        if (!v || !v.closest) return false;
                        return !!v.closest(
                            'ins.adsbygoogle, [id^="div-gpt-ad"], [id*="google_ads"], [id*="ad-player"], [id*="ad_player"], [id*="ad-overlay"], [id*="ima_"], .adsbygoogle, .ad-banner, .ad-container, .ad-wrapper, .advertisement, .sponsored-ad, .outstream, [class*="ad-player"], [class*="ad_player"], [class*="ad-overlay"], [class*="ima-"], [data-ad-slot], [data-ad], [data-ads], [class*="preroll"], [class*="midroll"], [class*="postroll"], [class*="vast-"], [class*="sponsor"], [aria-label*="Advertisement"]'
                        );
                    } catch (e) {
                        return false;
                    }
                }
                function extractSrc(v, doc) {
                    if (!v) return '';
                    var src = v.currentSrc || v.src || '';
                    if (!src) {
                        var sources = v.querySelectorAll('source');
                        for (var j = 0; j < sources.length; j++) {
                            if (sources[j].src) {
                                src = sources[j].src;
                                break;
                            }
                        }
                    }
                    if (!src && v.srcObject) {
                        var pageRef = (doc && doc.location && doc.location.href) || location.href || '';
                        if (pageRef) src = 'blob:' + pageRef;
                    }
                    return src;
                }
                function isEligibleContentVideo(v, isPlaying) {
                    if (!v || v.tagName !== 'VIDEO') return false;
                    if (isInsideAdContainer(v)) return false;
                    var src = extractSrc(v, v.ownerDocument);
                    if (src && adUrlPattern.test(src)) return false;
                    try {
                        var viewWin = (v.ownerDocument && v.ownerDocument.defaultView) || window;
                        var cs = viewWin.getComputedStyle(v);
                        if (cs && (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity) <= 0.02)) {
                            return false;
                        }
                        var rect = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
                        if (rect && rect.width > 0 && rect.height > 0 && (rect.width < 120 || rect.height < 80)) {
                            return false;
                        }
                    } catch (e) {}
                    var w = v.videoWidth || v.clientWidth || 0;
                    var h = v.videoHeight || v.clientHeight || 0;
                    if (w > 0 && h > 0 && (w <= 2 || h <= 2)) return false;
                    var isLive = (v.duration === Infinity);
                    var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : 0;
                    if (!isLive && v.muted && v.loop && dur > 0 && dur <= 15 && w < 420) {
                        return false;
                    }
                    if (!isLive && !isPlaying && v.clientWidth > 0 && v.clientWidth < 160 && v.clientHeight > 0 && v.clientHeight < 100) {
                        return false;
                    }
                    return true;
                }
                function updateAdvanceState(v, doc, forceActiveFrame) {
                    if (!v || v.tagName !== 'VIDEO') return false;
                    var currentSrc = extractSrc(v, doc);
                    if (v.__sbTrackedSrc !== currentSrc) {
                        v.__sbTrackedSrc = currentSrc;
                        v.__sbAdvancing = false;
                        v.__sbLastTime = Number(v.currentTime || 0);
                        v.__sbLastAdvanceAt = 0;
                    }
                    if (v.paused || v.ended || v.readyState < 2) {
                        v.__sbAdvancing = false;
                        v.__sbLastTime = Number(v.currentTime || 0);
                        return false;
                    }
                    var ct = Number(v.currentTime || 0);
                    if (forceActiveFrame) {
                        v.__sbAdvancing = true;
                        v.__sbLastAdvanceAt = Date.now();
                    } else if (typeof v.__sbLastTime === 'number' && ct > v.__sbLastTime + 0.005) {
                        v.__sbAdvancing = true;
                        v.__sbLastAdvanceAt = Date.now();
                    } else if (v.__sbAdvancing && v.__sbLastAdvanceAt && (Date.now() - v.__sbLastAdvanceAt > 3500)) {
                        v.__sbAdvancing = false;
                    }
                    v.__sbLastTime = ct;
                    return !!v.__sbAdvancing;
                }
                function reportVideo(src, title, mime, isPlaying, width, height, dur, isLive, isEncrypted, doc) {
                    if (!src) return;
                    var resolvedTitle = title || (doc && doc.title) || document.title || '';
                    if (src.indexOf('data:') === 0) return;
                    if (isEncrypted) {
                        var encHref = (doc && doc.location && doc.location.href) || location.href || src;
                        if (isPlaying && window.SuperBrowserVideo.onVideoFrameRendered) {
                            window.SuperBrowserVideo.onVideoFrameRendered(
                                'blob:' + encHref,
                                resolvedTitle,
                                mime || 'video/mp4',
                                Math.round(width || 0),
                                Math.round(height || 0),
                                Number(isFinite(dur) && dur > 0 ? dur : 0),
                                !!isLive,
                                true
                            );
                        }
                        return;
                    }
                    if (src.indexOf('blob:') === 0) {
                        var isRealBlob = !!isLive || width >= 240 || height >= 150 || !!isPlaying || (isFinite(dur) && dur >= 20);
                        if (isPlaying && window.SuperBrowserVideo.onPlaybackActive) {
                            window.SuperBrowserVideo.onPlaybackActive(resolvedTitle);
                        }
                        if (!isRealBlob) return;
                    }
                    if (isPlaying && window.SuperBrowserVideo.onVideoFrameRendered) {
                        window.SuperBrowserVideo.onVideoFrameRendered(
                            src,
                            resolvedTitle,
                            mime || '',
                            Math.round(width || 0),
                            Math.round(height || 0),
                            Number(isFinite(dur) && dur > 0 ? dur : 0),
                            !!isLive,
                            false
                        );
                    }
                    window.SuperBrowserVideo.onVideoDetected(
                        src,
                        resolvedTitle,
                        mime || '',
                        !!isPlaying,
                        Math.round(width || 0),
                        Math.round(height || 0),
                        Number(isFinite(dur) && dur > 0 ? dur : 0),
                        !!isLive
                    );
                }
                function hookVideoElement(v, ownerRoot) {
                    if (!v || v.tagName !== 'VIDEO' || v.__sbElHooked) return;
                    v.__sbElHooked = true;
                    if (typeof v.requestVideoFrameCallback === 'function') {
                        var onFrame = function() {
                            try {
                                if (!v.paused && !v.ended && v.readyState >= 2) {
                                    var now = Date.now();
                                    var wasAdvancing = !!v.__sbAdvancing;
                                    v.__sbAdvancing = true;
                                    v.__sbLastAdvanceAt = now;
                                    v.__sbLastTime = Number(v.currentTime || 0);
                                    if (!wasAdvancing || !v.__sbLastFrameCbAt || (now - v.__sbLastFrameCbAt > 850)) {
                                        v.__sbLastFrameCbAt = now;
                                        inspectElement(v, ownerRoot, true);
                                    }
                                }
                            } catch (e) {}
                            try {
                                if (v.isConnected !== false) {
                                    v.requestVideoFrameCallback(onFrame);
                                }
                            } catch (e2) {}
                        };
                        try {
                            v.requestVideoFrameCallback(onFrame);
                        } catch (e3) {}
                    }
                }
                function inspectElement(v, doc, forceActiveFrame) {
                    if (!v || v.tagName !== 'VIDEO') return false;
                    var ownerDoc = v.ownerDocument || doc || document;
                    hookVideoElement(v, ownerDoc);
                    var isPlaying = updateAdvanceState(v, ownerDoc, !!forceActiveFrame);
                    if (!isEligibleContentVideo(v, isPlaying)) return false;
                    if (isPlaying) {
                        window.__sbWasPlaying = true;
                        if (window.__sbPlaybackSpeed && Math.abs((v.playbackRate || 1) - window.__sbPlaybackSpeed) > 0.01) {
                            v.playbackRate = window.__sbPlaybackSpeed;
                        }
                        if (window.__sbDisplayScaleMode && v.style.objectFit !== window.__sbDisplayScaleMode) {
                            v.style.objectFit = window.__sbDisplayScaleMode;
                        }
                    }
                    var w = v.videoWidth || v.clientWidth || 0;
                    var h = v.videoHeight || v.clientHeight || 0;
                    var isLive = (v.duration === Infinity);
                    var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : 0;
                    var isEncrypted = !!(v.mediaKeys || v.webkitKeys);
                    var resolvedTitle = v.title || (ownerDoc && ownerDoc.title) || document.title || '';
                    var src = extractSrc(v, ownerDoc);
                    if (src) {
                        reportVideo(src, resolvedTitle, '', isPlaying, w, h, dur, isLive, isEncrypted, ownerDoc);
                    } else if (isPlaying) {
                        if (window.SuperBrowserVideo.onVideoFrameRendered) {
                            var fallbackHref = (ownerDoc && ownerDoc.location && ownerDoc.location.href) || location.href || '';
                            window.SuperBrowserVideo.onVideoFrameRendered(
                                fallbackHref ? ('blob:' + fallbackHref) : '',
                                resolvedTitle,
                                'video/mp4',
                                Math.round(w),
                                Math.round(h),
                                Number(dur),
                                !!isLive,
                                isEncrypted
                            );
                        } else if (window.SuperBrowserVideo.onPlaybackActive) {
                            window.SuperBrowserVideo.onPlaybackActive(resolvedTitle);
                        }
                    }
                    var sources = v.querySelectorAll('source');
                    for (var j = 0; j < sources.length; j++) {
                        var s = sources[j];
                        if (s.src) {
                            reportVideo(s.src, resolvedTitle, s.type || '', isPlaying, w, h, dur, isLive, isEncrypted, ownerDoc);
                        }
                    }
                    return isPlaying;
                }
                function hasAnyPlayingVideo(root, depth) {
                    if (!root || depth > 3) return false;
                    if (root.querySelectorAll) {
                        var vids = root.querySelectorAll('video');
                        for (var i = 0; i < vids.length; i++) {
                            var v = vids[i];
                            if (updateAdvanceState(v, root, false) && isEligibleContentVideo(v, true)) {
                                return true;
                            }
                        }
                        var all = root.querySelectorAll('*');
                        for (var s = 0; s < all.length; s++) {
                            if (all[s].shadowRoot && hasAnyPlayingVideo(all[s].shadowRoot, depth + 1)) {
                                return true;
                            }
                        }
                        var iframes = root.querySelectorAll('iframe');
                        for (var k = 0; k < iframes.length; k++) {
                            try {
                                var fdoc = iframes[k].contentDocument || (iframes[k].contentWindow && iframes[k].contentWindow.document);
                                if (fdoc && hasAnyPlayingVideo(fdoc, depth + 1)) return true;
                            } catch (e) {}
                        }
                    }
                    return false;
                }
                function notifyIfPlaybackStopped() {
                    if (!hasAnyPlayingVideo(document, 0)) {
                        window.__sbWasPlaying = false;
                        if (window.SuperBrowserVideo.onPlaybackStopped) {
                            window.SuperBrowserVideo.onPlaybackStopped();
                        }
                    }
                }
                function attachListenersToRoot(root) {
                    if (!root || root.__sbListenersAttached) return;
                    root.__sbListenersAttached = true;
                    ['play', 'playing', 'loadeddata', 'loadedmetadata', 'canplay', 'seeked'].forEach(function(evtName) {
                        root.addEventListener(evtName, function(ev) {
                            var target = ev.target;
                            if (!target) return;
                            var vid = target.tagName === 'VIDEO'
                                ? target
                                : (target.tagName === 'SOURCE' && target.parentElement && target.parentElement.tagName === 'VIDEO' ? target.parentElement : null);
                            if (!vid) return;
                            if (evtName === 'play' || evtName === 'playing' || evtName === 'seeked') {
                                if (typeof vid.__sbLastTime !== 'number') {
                                    vid.__sbLastTime = Number(vid.currentTime || 0);
                                }
                            }
                            var immediateFrame = (evtName === 'playing' || evtName === 'seeked') && !vid.paused && !vid.ended && vid.readyState >= 2;
                            inspectElement(vid, root, immediateFrame);
                        }, true);
                    });
                    ['pause', 'ended', 'emptied', 'abort'].forEach(function(stopEvt) {
                        root.addEventListener(stopEvt, function(ev) {
                            if (ev.target && ev.target.tagName === 'VIDEO') {
                                ev.target.__sbAdvancing = false;
                                ev.target.__sbLastTime = Number(ev.target.currentTime || 0);
                                setTimeout(notifyIfPlaybackStopped, 60);
                            }
                        }, true);
                    });
                    ['waiting', 'stalled'].forEach(function(waitEvt) {
                        root.addEventListener(waitEvt, function(ev) {
                            var v = ev.target;
                            if (v && v.tagName === 'VIDEO') {
                                if (!v.__sbLastAdvanceAt || (Date.now() - v.__sbLastAdvanceAt > 3500)) {
                                    v.__sbAdvancing = false;
                                    setTimeout(notifyIfPlaybackStopped, 60);
                                }
                            }
                        }, true);
                    });
                    root.addEventListener('timeupdate', function(ev) {
                        var target = ev.target;
                        if (target && target.tagName === 'VIDEO' && !target.paused && !target.ended && target.readyState >= 2) {
                            var wasAdvancing = !!target.__sbAdvancing;
                            var nowAdvancing = updateAdvanceState(target, root, false);
                            var now = Date.now();
                            if ((nowAdvancing && !wasAdvancing) || !target.__sbLastTick || now - target.__sbLastTick > 800) {
                                target.__sbLastTick = now;
                                inspectElement(target, root, nowAdvancing);
                            }
                        }
                    }, true);
                    ['fullscreenchange', 'webkitfullscreenchange'].forEach(function(fsEvt) {
                        root.addEventListener(fsEvt, function() {
                            var fsEl = root.fullscreenElement || root.webkitFullscreenElement;
                            if (fsEl) {
                                var vid = fsEl.tagName === 'VIDEO' ? fsEl : fsEl.querySelector('video');
                                if (vid) inspectElement(vid, root, !vid.paused && !vid.ended && vid.readyState >= 2);
                            }
                        }, true);
                    });
                }
                function observeRoot(root, depth) {
                    try {
                        if (!root || root.__sbObserverAttached || typeof MutationObserver === 'undefined') return;
                        var targetNode = root.documentElement || root.body || root;
                        if (!targetNode) return;
                        root.__sbObserverAttached = true;
                        var scheduleScan = function(forceDeep) {
                            if (root.__sbMutTimer) return;
                            root.__sbMutTimer = setTimeout(function() {
                                root.__sbMutTimer = 0;
                                scanRoot(root, depth, !!forceDeep);
                            }, 650);
                        };
                        var obs = new MutationObserver(function(mutations) {
                            var needsScan = false;
                            for (var m = 0; m < mutations.length; m++) {
                                var mut = mutations[m];
                                if (mut.type === 'attributes') {
                                    needsScan = true;
                                    break;
                                }
                                if (mut.addedNodes && mut.addedNodes.length > 0) {
                                    for (var a = 0; a < mut.addedNodes.length; a++) {
                                        var node = mut.addedNodes[a];
                                        if (!node || node.nodeType !== 1) continue;
                                        var tag = node.tagName || '';
                                        if (tag === 'VIDEO' || tag === 'SOURCE' || tag === 'IFRAME' ||
                                            tag.indexOf('-') >= 0 ||
                                            (node.querySelector && node.querySelector('video, iframe'))) {
                                            needsScan = true;
                                            break;
                                        }
                                    }
                                }
                                if (needsScan) break;
                            }
                            if (needsScan) {
                                scheduleScan(false);
                            }
                        });
                        obs.observe(targetNode, {
                            childList: true,
                            subtree: true,
                            attributes: true,
                            attributeFilter: ['src', 'srcObject']
                        });
                    } catch (e) {}
                }
                function scanRoot(root, depth, forceDeep) {
                    if (!root || depth > 3) return false;
                    attachListenersToRoot(root);
                    observeRoot(root, depth);
                    var foundPlaying = false;
                    if (root.querySelectorAll) {
                        var videos = root.querySelectorAll('video');
                        for (var i = 0; i < videos.length; i++) {
                            if (inspectElement(videos[i], root, false)) {
                                foundPlaying = true;
                            }
                        }
                        var now = Date.now();
                        if (forceDeep || !root.__sbLastDeepScanAt || (now - root.__sbLastDeepScanAt > 4000)) {
                            root.__sbLastDeepScanAt = now;
                            var all = root.querySelectorAll('*');
                            var maxCheck = Math.min(all.length, 350);
                            for (var s = 0; s < maxCheck; s++) {
                                if (all[s].shadowRoot && scanRoot(all[s].shadowRoot, depth + 1, forceDeep)) {
                                    foundPlaying = true;
                                }
                            }
                        }
                        var iframes = root.querySelectorAll('iframe');
                        for (var k = 0; k < iframes.length; k++) {
                            (function(ifr) {
                                try {
                                    if (!ifr.__sbLoadHooked) {
                                        ifr.__sbLoadHooked = true;
                                        ifr.addEventListener('load', function() {
                                            try {
                                                var loadedDoc = ifr.contentDocument || (ifr.contentWindow && ifr.contentWindow.document);
                                                if (loadedDoc) scanRoot(loadedDoc, depth + 1, true);
                                            } catch (e) {}
                                        });
                                    }
                                    var frameDoc = ifr.contentDocument || (ifr.contentWindow && ifr.contentWindow.document);
                                    if (frameDoc && scanRoot(frameDoc, depth + 1, forceDeep)) {
                                        foundPlaying = true;
                                    }
                                } catch (crossOriginErr) {}
                            })(iframes[k]);
                        }
                    }
                    if (depth === 0) {
                        if (foundPlaying) {
                            window.__sbWasPlaying = true;
                        } else if (window.__sbWasPlaying) {
                            window.__sbWasPlaying = false;
                            if (window.SuperBrowserVideo.onPlaybackStopped) {
                                window.SuperBrowserVideo.onPlaybackStopped();
                            }
                        }
                    }
                    return foundPlaying;
                }
                window.__sbVideoScanNow = function(forceDeep) {
                    try {
                        return scanRoot(document, 0, !!forceDeep);
                    } catch (e) {
                        return false;
                    }
                };
                if (!window.__sbVideoScannerInstalled) {
                    window.__sbVideoScannerInstalled = true;
                    window.__sbVideoScanNow(true);
                    setInterval(function() {
                        if (!document.hidden) {
                            window.__sbVideoScanNow(false);
                        }
                    }, 1500);
                } else {
                    window.__sbVideoScanNow(false);
                }
            } catch (e) {}
        })();
    """

    val MANUAL_VIDEO_RESCAN_JS: String = """
        (function() {
            try {
                function resetTicks(root, depth) {
                    if (!root || depth > 3 || !root.querySelectorAll) return;
                    var vids = root.querySelectorAll('video');
                    for (var i = 0; i < vids.length; i++) {
                        vids[i].__sbLastTick = 0;
                        vids[i].__sbLastFrameCbAt = 0;
                        if (!vids[i].paused && !vids[i].ended && vids[i].readyState >= 2) {
                            vids[i].__sbAdvancing = true;
                            vids[i].__sbLastAdvanceAt = Date.now();
                        }
                    }
                    var all = root.querySelectorAll('*');
                    var maxCheck = Math.min(all.length, 350);
                    for (var s = 0; s < maxCheck; s++) {
                        if (all[s].shadowRoot) resetTicks(all[s].shadowRoot, depth + 1);
                    }
                    var iframes = root.querySelectorAll('iframe');
                    for (var k = 0; k < iframes.length; k++) {
                        try {
                            var fdoc = iframes[k].contentDocument || (iframes[k].contentWindow && iframes[k].contentWindow.document);
                            if (fdoc) resetTicks(fdoc, depth + 1);
                        } catch (e) {}
                    }
                }
                resetTicks(document, 0);
            } catch (e) {}
        })();
        $VIDEO_SCAN_AND_HOOK_JS
        (function() {
            try {
                if (window.__sbVideoScanNow) {
                    window.__sbVideoScanNow(true);
                }
                var total = 0;
                var playing = 0;
                function countVideos(root, depth) {
                    if (!root || depth > 3 || !root.querySelectorAll) return;
                    var vids = root.querySelectorAll('video');
                    for (var i = 0; i < vids.length; i++) {
                        total++;
                        var v = vids[i];
                        if (!v.paused && !v.ended && v.readyState >= 2) {
                            playing++;
                        }
                    }
                    var all = root.querySelectorAll('*');
                    var maxCheck = Math.min(all.length, 350);
                    for (var s = 0; s < maxCheck; s++) {
                        if (all[s].shadowRoot) countVideos(all[s].shadowRoot, depth + 1);
                    }
                    var iframes = root.querySelectorAll('iframe');
                    for (var k = 0; k < iframes.length; k++) {
                        try {
                            var fdoc = iframes[k].contentDocument || (iframes[k].contentWindow && iframes[k].contentWindow.document);
                            if (fdoc) countVideos(fdoc, depth + 1);
                        } catch (e) {}
                    }
                }
                countVideos(document, 0);
                return JSON.stringify({ total: total, playing: playing });
            } catch (e) {
                return JSON.stringify({ total: 0, playing: 0 });
            }
        })();
    """.trimIndent()

    private val RESTRICTED_VIDEO_HOSTS = setOf(
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "netflix.com",
        "primevideo.com",
        "disneyplus.com",
    )

    fun isRestrictedVideoPlatform(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val host = URI(url.trim()).host
                ?.lowercase(Locale.US)
                ?.removePrefix("www.")
                ?.removePrefix("m.")
                ?: return false
            RESTRICTED_VIDEO_HOSTS.any { restricted ->
                host == restricted || host.endsWith(".$restricted")
            }
        } catch (_: Throwable) {
            false
        }
    }

    const val READER_EXTRACT_JS: String = """
        (function() {
            try {
                var title = '';
                var h1 = document.querySelector('article h1, main h1, h1');
                if (h1 && h1.innerText) title = h1.innerText.trim();
                if (!title) title = (document.title || '').trim();

                var byline = '';
                var authorEl = document.querySelector('[rel="author"], .author, .byline, [itemprop="author"]');
                if (authorEl && authorEl.innerText) {
                    byline = authorEl.innerText.trim().slice(0, 120);
                }

                var root = document.querySelector('article')
                    || document.querySelector('main')
                    || document.querySelector('[role="main"]')
                    || document.body;

                var paragraphs = [];
                if (root) {
                    var blocks = root.querySelectorAll('p, h2, h3, blockquote, li');
                    for (var i = 0; i < blocks.length; i++) {
                        var el = blocks[i];
                        if (el.closest('nav, header, footer, aside, form, [role="navigation"], [role="banner"]')) {
                            continue;
                        }
                        var text = (el.innerText || '').replace(/\s+/g, ' ').trim();
                        if (text.length >= 25) {
                            paragraphs.push(text);
                        }
                        if (paragraphs.length >= 160) break;
                    }
                }

                return JSON.stringify({
                    title: title,
                    byline: byline,
                    paragraphs: paragraphs
                });
            } catch (e) {
                return JSON.stringify({ title: '', byline: '', paragraphs: [] });
            }
        })();
    """
}
