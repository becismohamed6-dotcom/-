package com.example.util

import android.net.Uri
import com.example.model.BrowserTab
import com.example.model.SearchEngine
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object UrlUtils {
    private val DOMAIN_REGEX = Regex(
        pattern = "^([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/.*)?$",
    )
    private val IP_REGEX = Regex(
        pattern = "^(\\d{1,3}\\.){3}\\d{1,3}(:\\d+)?(/.*)?$",
    )

    private val DOWNLOAD_EXTENSIONS = setOf(
        "apk", "zip", "rar", "7z", "tar", "gz", "bz2",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "epub",
        "mp3", "m4a", "wav", "flac", "ogg", "aac",
        "mp4", "mkv", "webm", "mov", "m4v", "avi",
        "iso", "dmg", "exe", "msi",
    )

    fun resolveInputToUrl(rawInput: String, searchEngine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.equals(BrowserTab.HOME_URL, ignoreCase = true)) {
            return BrowserTab.HOME_URL
        }
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        if (trimmed.startsWith("localhost", ignoreCase = true) ||
            IP_REGEX.matches(trimmed) ||
            (!trimmed.contains(" ") && DOMAIN_REGEX.matches(trimmed))
        ) {
            return "https://$trimmed"
        }
        val encodedQuery = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return String.format(Locale.US, searchEngine.searchUrlTemplate, encodedQuery)
    }

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank() || url == BrowserTab.HOME_URL) return ""
        return runCatching {
            Uri.parse(url).host.orEmpty().lowercase(Locale.US).removePrefix("www.")
        }.getOrDefault("")
    }

    fun isHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.startsWith("https://", ignoreCase = true)
    }

    fun isLikelyDownloadUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val trimmed = url.trim()
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return false
            }

            val parsed = runCatching { java.net.URI(trimmed) }.getOrNull()
            val rawPath = (parsed?.path ?: trimmed.substringBefore('?').substringBefore('#'))
                .lowercase(Locale.US)
            val lastDot = rawPath.lastIndexOf('.')
            val lastSlash = rawPath.lastIndexOf('/')
            if (lastDot > lastSlash && lastDot in 0 until rawPath.length - 1) {
                val ext = rawPath.substring(lastDot + 1)
                if (DOWNLOAD_EXTENSIONS.contains(ext)) return true
            }

            val rawQuery = (parsed?.rawQuery ?: trimmed.substringAfter('?', "").substringBefore('#'))
                .lowercase(Locale.US)
            rawQuery.contains("download=1") ||
                rawQuery.contains("download=true") ||
                rawQuery.contains("attachment=true") ||
                rawQuery.contains("response-content-disposition=attachment")
        } catch (_: Throwable) {
            false
        }
    }

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "mov", "m4v", "avi", "m3u8", "3gp",
    )

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "--"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun isVideoFileNameOrMime(fileName: String?, mimeType: String?): Boolean {
        val cleanMime = mimeType.orEmpty().lowercase(Locale.US).trim()
        if (cleanMime.startsWith("video/") || cleanMime.contains("mpegurl")) {
            return true
        }
        val cleanName = fileName.orEmpty().lowercase(Locale.US).trim()
        val ext = cleanName.substringAfterLast('.', "")
        return ext.isNotEmpty() && VIDEO_EXTENSIONS.contains(ext)
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "--:--"
        val hrs = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
