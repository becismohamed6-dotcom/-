package com.example.data

import android.net.Uri
import com.example.model.DetectedVideo
import com.example.model.VideoSourceType
import java.util.Locale

object VideoSnifferEngine {

    private val videoExtensions = listOf(".mp4", ".webm", ".mkv", ".m3u8", ".mov", ".m4v")
    private val ignoredExtensions = listOf(".ts", ".m4s", ".vtt", ".srt", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".css", ".js")

    fun inspectNetworkRequest(url: String?, pageTitle: String?): DetectedVideo? {
        return try {
            if (url.isNullOrBlank() || url.startsWith("blob:", ignoreCase = true) || url.startsWith("data:", ignoreCase = true)) {
                return null
            }
            val uri = Uri.parse(url) ?: return null
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null

            val path = uri.path?.lowercase(Locale.US).orEmpty()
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

            val fileName = deriveDisplayTitle(uri, pageTitle.orEmpty(), formatLabel)

            DetectedVideo(
                url = url,
                title = fileName,
                mimeType = mimeType,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.SNIFFED_NETWORK,
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun fromDomVideo(url: String?, pageTitle: String?, mimeHint: String?): DetectedVideo? {
        return try {
            if (url.isNullOrBlank() || url.startsWith("blob:", ignoreCase = true) || url.startsWith("data:", ignoreCase = true)) {
                return null
            }
            val uri = Uri.parse(url) ?: return null
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null

            val path = uri.path?.lowercase(Locale.US).orEmpty()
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

            DetectedVideo(
                url = url,
                title = deriveDisplayTitle(uri, pageTitle.orEmpty(), formatLabel),
                mimeType = mimeType,
                formatLabel = formatLabel,
                sourceType = VideoSourceType.DOM_ELEMENT,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun deriveDisplayTitle(uri: Uri, pageTitle: String, formatLabel: String): String {
        val lastSegment = uri.lastPathSegment.orEmpty().trim()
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
                    return src;
                }
                function reportVideo(src, title, mime, isPlaying, doc) {
                    if (!src) return;
                    var resolvedTitle = title || (doc && doc.title) || document.title || '';
                    if (src.indexOf('blob:') === 0 || src.indexOf('data:') === 0) {
                        if (isPlaying && window.SuperBrowserVideo.onPlaybackActive) {
                            window.SuperBrowserVideo.onPlaybackActive(resolvedTitle);
                        }
                        return;
                    }
                    window.SuperBrowserVideo.onVideoDetected(src, resolvedTitle, mime || '', !!isPlaying);
                }
                function inspectElement(v, forcePlaying, doc) {
                    if (!v || v.tagName !== 'VIDEO') return;
                    var isPlaying = !!forcePlaying || (!v.paused && !v.ended && v.readyState >= 2);
                    var resolvedTitle = v.title || (doc && doc.title) || document.title || '';
                    var src = extractSrc(v, doc);
                    if (src) {
                        reportVideo(src, resolvedTitle, '', isPlaying, doc);
                    } else if (isPlaying && window.SuperBrowserVideo.onPlaybackActive) {
                        window.SuperBrowserVideo.onPlaybackActive(resolvedTitle);
                    }
                    var sources = v.querySelectorAll('source');
                    for (var j = 0; j < sources.length; j++) {
                        var s = sources[j];
                        if (s.src) {
                            reportVideo(s.src, resolvedTitle, s.type || '', isPlaying, doc);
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
}
