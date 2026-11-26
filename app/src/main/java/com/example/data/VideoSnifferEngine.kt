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
    )

    fun isAdOrTrackerVideoUrl(url: String?): Boolean {
        return AdBlockerEngine.isAdUrl(url)
    }

    fun isGenuineDownloadableVideoUrl(url: String?, pageUrl: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        if (trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return false
        }
        if (isAdOrTrackerVideoUrl(trimmed)) return false
        if (isRestrictedVideoPlatform(trimmed) || isRestrictedVideoPlatform(pageUrl)) return false
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
        return scheme == "http" || scheme == "https"
    }

    fun inspectNetworkRequest(
        url: String?,
        pageTitle: String?,
        pageUrl: String? = null,
    ): DetectedVideo? {
        return try {
            if (url.isNullOrBlank() ||
                url.startsWith("blob:", ignoreCase = true) ||
                url.startsWith("data:", ignoreCase = true)
            ) {
                return null
            }
            if (isAdOrTrackerVideoUrl(url)) return null

            val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return null
            val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null

            val path = parsed.path?.lowercase(Locale.US).orEmpty()
            if (ignoredExtensions.any { path.endsWith(it) }) return null

            val matchedExt = videoExtensions.firstOrNull { path.endsWith(it) }
            val lowerUrl = url.lowercase(Locale.US)
            val mimeQueryMatch = lowerUrl.contains("mime=video%2f") ||
                lowerUrl.contains("mime=video/") ||
                lowerUrl.contains("format=mp4") ||
                lowerUrl.contains("format=webm")

            if (matchedExt == null && !mimeQueryMatch) return null

            val formatLabel = when {
                matchedExt == ".m3u8" -> "HLS"
                matchedExt == ".webm" || lowerUrl.contains("webm") -> "WEBM"
                matchedExt == ".mkv" -> "MKV"
                matchedExt == ".mov" -> "MOV"
                matchedExt == ".m4v" -> "M4V"
                else -> "MP4"
            }

            val mimeType = when (formatLabel) {
                "HLS" -> "application/x-mpegURL"
                "WEBM" -> "video/webm"
                "MKV" -> "video/x-matroska"
                "MOV" -> "video/quicktime"
                else -> "video/mp4"
            }

            val fileName = deriveDisplayTitle(parsed, pageTitle.orEmpty(), formatLabel)
            val downloadable = isGenuineDownloadableVideoUrl(url, pageUrl)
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
            )

            DetectedVideo(
                url = url,
                title = fileName,
                mimeType = mimeType,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.SNIFFED_NETWORK,
                qualityScore = score,
                pageUrl = pageUrl.orEmpty(),
                isDownloadable = downloadable,
                isBlobStream = false,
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
    ): DetectedVideo? {
        return try {
            if (url.isNullOrBlank() || url.startsWith("data:", ignoreCase = true)) {
                return null
            }
            val trimmedUrl = url.trim()
            if (isAdOrTrackerVideoUrl(trimmedUrl)) return null

            // Drop obvious tiny/invisible short ad or UI-loop clips
            if (videoWidth in 1..159 && videoHeight in 1..119 && durationSec in 0.1..15.0) {
                return null
            }

            val isBlob = trimmedUrl.startsWith("blob:", ignoreCase = true)
            if (isBlob) {
                val hasRealContentSignal = videoWidth >= 240 ||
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
                val score = computeQualityScore(
                    url = trimmedUrl,
                    formatLabel = "STREAM",
                    sourceType = VideoSourceType.DOM_ELEMENT,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    durationSec = durationSec,
                    isActivelyPlaying = isActivelyPlaying,
                    sizeBytes = -1L,
                    isBlobStream = true,
                )
                return DetectedVideo(
                    url = trimmedUrl,
                    title = cleanTitle,
                    mimeType = mime,
                    formatLabel = "STREAM",
                    sourceType = VideoSourceType.DOM_ELEMENT,
                    sizeBytes = -1L,
                    isProbingSize = false,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    durationSec = durationSec,
                    isActivelyPlaying = isActivelyPlaying,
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

            val formatLabel = when {
                path.endsWith(".m3u8") || mimeHint?.contains("mpegurl", ignoreCase = true) == true -> "HLS"
                path.endsWith(".webm") || mimeHint?.contains("webm", ignoreCase = true) == true -> "WEBM"
                path.endsWith(".mkv") || mimeHint?.contains("matroska", ignoreCase = true) == true -> "MKV"
                path.endsWith(".mov") -> "MOV"
                else -> "MP4"
            }
            val mimeType = if (!mimeHint.isNullOrBlank()) mimeHint else when (formatLabel) {
                "HLS" -> "application/x-mpegURL"
                "WEBM" -> "video/webm"
                "MKV" -> "video/x-matroska"
                else -> "video/mp4"
            }

            val downloadable = isGenuineDownloadableVideoUrl(trimmedUrl, pageUrl)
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
            )

            DetectedVideo(
                url = trimmedUrl,
                title = deriveDisplayTitle(parsed, pageTitle.orEmpty(), formatLabel),
                mimeType = mimeType,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.DOM_ELEMENT,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                durationSec = durationSec,
                isActivelyPlaying = isActivelyPlaying,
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
    ): Int {
        if (isAdOrTrackerVideoUrl(url)) return -10_000
        var score = 0
        if (isActivelyPlaying) score += 1000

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
            durationSec > 0.0 && durationSec <= 15.0 -> score -= 200
        }

        if (sourceType == VideoSourceType.DOM_ELEMENT) score += 120
        if (formatLabel == "HLS" || formatLabel == "MP4") score += 60
        if (!isBlobStream) score += 250 else score -= 100

        when {
            sizeBytes >= 10_000_000L -> score += 240
            sizeBytes >= 2_000_000L -> score += 140
            sizeBytes in 1L..250_000L -> score -= 180
        }

        return score
    }

    fun prioritizeVideos(videos: List<DetectedVideo>): List<DetectedVideo> {
        val nonAd = videos.filterNot { isAdOrTrackerVideoUrl(it.url) }
        if (nonAd.isEmpty()) return emptyList()

        val hasStrongRealVideo = nonAd.any {
            it.qualityScore >= 150 || it.durationSec >= 20.0 || it.videoWidth >= 240 || it.videoHeight >= 150 || it.sizeBytes >= 1_000_000L
        }
        val filtered = if (hasStrongRealVideo) {
            nonAd.filter { it.qualityScore >= -50 || it.isActivelyPlaying }
        } else {
            nonAd
        }
        val hasDirectHttpStream = filtered.any { !it.isBlobStream }
        val streamPreferred = if (hasDirectHttpStream) {
            filtered.filterNot { it.isBlobStream }
        } else {
            filtered
        }

        return streamPreferred.sortedWith(
            compareBy<DetectedVideo> { it.isBlobStream }
                .thenByDescending { it.isActivelyPlaying }
                .thenByDescending { it.qualityScore }
                .thenByDescending { it.sizeBytes }
                .thenByDescending { it.detectedAtMs },
        )
    }

    fun selectBestPlayableVideo(videos: List<DetectedVideo>): DetectedVideo? {
        return prioritizeVideos(videos).firstOrNull()
    }

    private fun deriveDisplayTitle(uri: URI, pageTitle: String, formatLabel: String): String {
        val rawPath = uri.path.orEmpty().trimEnd('/')
        val lastSegment = rawPath.substringAfterLast('/', "").trim()
        val ext = if (formatLabel == "HLS") "m3u8" else formatLabel.lowercase(Locale.US)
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
                function isInsideAdContainer(v) {
                    try {
                        if (!v || !v.closest) return false;
                        return !!v.closest(
                            'ins.adsbygoogle, [id^="div-gpt-ad"], [id*="google_ads"], [id*="ad-player"], [id*="ima_"], .adsbygoogle, .ad-banner, .ad-container, .ad-wrapper, .advertisement, .sponsored-ad, .outstream, [class*="ad-player"], [class*="ima-"], [data-ad-slot], [data-ad], [data-ads], [class*="preroll"], [class*="midroll"], [class*="postroll"], [class*="vast-"]'
                        );
                    } catch (e) {
                        return false;
                    }
                }
                function extractSrc(v) {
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
                    return src;
                }
                function reportVideo(src, title, mime, isPlaying, width, height, dur, doc) {
                    if (!src) return;
                    var resolvedTitle = title || (doc && doc.title) || document.title || '';
                    if (src.indexOf('data:') === 0) return;
                    if (src.indexOf('blob:') === 0) {
                        var isRealBlob = width >= 240 || height >= 150 || !!isPlaying || (isFinite(dur) && dur >= 20);
                        if (isPlaying && window.SuperBrowserVideo.onPlaybackActive) {
                            window.SuperBrowserVideo.onPlaybackActive(resolvedTitle);
                        }
                        if (!isRealBlob) return;
                    }
                    window.SuperBrowserVideo.onVideoDetected(
                        src,
                        resolvedTitle,
                        mime || '',
                        !!isPlaying,
                        Math.round(width || 0),
                        Math.round(height || 0),
                        Number(isFinite(dur) && dur > 0 ? dur : 0)
                    );
                }
                function inspectElement(v, forcePlaying, doc) {
                    if (!v || v.tagName !== 'VIDEO') return;
                    if (isInsideAdContainer(v)) return;
                    var w = v.videoWidth || v.clientWidth || 0;
                    var h = v.videoHeight || v.clientHeight || 0;
                    var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : 0;
                    if (v.clientWidth > 0 && v.clientWidth < 120 && v.clientHeight > 0 && v.clientHeight < 90) {
                        return;
                    }
                    var isPlaying = !!forcePlaying || (!v.paused && !v.ended && v.readyState >= 2);
                    var resolvedTitle = v.title || (doc && doc.title) || document.title || '';
                    var src = extractSrc(v);
                    if (src) {
                        reportVideo(src, resolvedTitle, '', isPlaying, w, h, dur, doc);
                    } else if (isPlaying && window.SuperBrowserVideo.onPlaybackActive) {
                        window.SuperBrowserVideo.onPlaybackActive(resolvedTitle);
                    }
                    var sources = v.querySelectorAll('source');
                    for (var j = 0; j < sources.length; j++) {
                        var s = sources[j];
                        if (s.src) {
                            reportVideo(s.src, resolvedTitle, s.type || '', isPlaying, w, h, dur, doc);
                        }
                    }
                }
                function attachListenersToDoc(doc) {
                    if (!doc || doc.__sbListenersAttached) return;
                    doc.__sbListenersAttached = true;
                    ['play', 'playing', 'loadeddata', 'loadedmetadata', 'canplay'].forEach(function(evtName) {
                        doc.addEventListener(evtName, function(ev) {
                            var target = ev.target;
                            if (!target) return;
                            if (target.tagName === 'VIDEO') {
                                var playingNow = evtName === 'play' || evtName === 'playing' || (!target.paused && !target.ended);
                                inspectElement(target, playingNow, doc);
                            } else if (target.tagName === 'SOURCE' && target.parentElement && target.parentElement.tagName === 'VIDEO') {
                                var parentVid = target.parentElement;
                                inspectElement(parentVid, !parentVid.paused && !parentVid.ended, doc);
                            }
                        }, true);
                    });
                    doc.addEventListener('timeupdate', function(ev) {
                        var target = ev.target;
                        if (target && target.tagName === 'VIDEO' && !target.paused && !target.ended) {
                            var now = Date.now();
                            if (!target.__sbLastTick || now - target.__sbLastTick > 1400) {
                                target.__sbLastTick = now;
                                inspectElement(target, true, doc);
                            }
                        }
                    }, true);
                    ['fullscreenchange', 'webkitfullscreenchange'].forEach(function(fsEvt) {
                        doc.addEventListener(fsEvt, function() {
                            var fsEl = doc.fullscreenElement || doc.webkitFullscreenElement;
                            if (fsEl) {
                                var vid = fsEl.tagName === 'VIDEO' ? fsEl : fsEl.querySelector('video');
                                if (vid) inspectElement(vid, true, doc);
                            }
                        }, true);
                    });
                }
                function scanDocument(doc, depth) {
                    if (!doc || depth > 2) return;
                    attachListenersToDoc(doc);
                    var videos = doc.querySelectorAll('video');
                    for (var i = 0; i < videos.length; i++) {
                        inspectElement(videos[i], false, doc);
                    }
                    var iframes = doc.querySelectorAll('iframe');
                    for (var k = 0; k < iframes.length; k++) {
                        try {
                            var frameDoc = iframes[k].contentDocument || (iframes[k].contentWindow && iframes[k].contentWindow.document);
                            if (frameDoc) {
                                scanDocument(frameDoc, depth + 1);
                            }
                        } catch (crossOriginErr) {}
                    }
                }
                scanDocument(document, 0);
                if (!window.__sbVideoObserverAttached && document.body) {
                    window.__sbVideoObserverAttached = true;
                    var obs = new MutationObserver(function() { scanDocument(document, 0); });
                    obs.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['src'] });
                }
                if (!window.__sbVideoPollAttached) {
                    window.__sbVideoPollAttached = true;
                    setInterval(function() {
                        scanDocument(document, 0);
                    }, 1500);
                }
            } catch (e) {}
        })();
    """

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
