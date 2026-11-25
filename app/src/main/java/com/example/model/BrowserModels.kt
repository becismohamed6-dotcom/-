package com.example.model

import java.util.UUID

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class AppLanguage(val code: String) {
    ARABIC("ar"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ARABIC
    }
}

enum class SearchEngine(
    val key: String,
    val displayName: String,
    val searchUrlTemplate: String,
) {
    GOOGLE("google", "Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BING("bing", "Bing", "https://www.bing.com/search?q=%s"),
    BRAVE("brave", "Brave Search", "https://search.brave.com/search?q=%s");

    companion object {
        fun fromKey(key: String?): SearchEngine =
            entries.firstOrNull { it.key == key } ?: GOOGLE
    }
}

enum class DownloadLocationPreset(val key: String, val subFolder: String) {
    PUBLIC_DOWNLOADS("downloads", "SuperBrowser"),
    MOVIES_SUPER_BROWSER("movies", "SuperBrowser"),
    DOCUMENTS_SUPER_BROWSER("documents", "SuperBrowser"),
    CUSTOM_SAF("custom", "");

    companion object {
        fun fromKey(key: String?): DownloadLocationPreset =
            entries.firstOrNull { it.key == key } ?: PUBLIC_DOWNLOADS
    }
}

data class BrowserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ARABIC,
    val adBlockerEnabled: Boolean = true,
    val videoDownloaderEnabled: Boolean = true,
    val blockPopups: Boolean = true,
    val askBeforePopups: Boolean = true,
    val desktopModeDefault: Boolean = false,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val downloadLocationPreset: DownloadLocationPreset = DownloadLocationPreset.PUBLIC_DOWNLOADS,
    val customDownloadTreeUri: String? = null,
    val customDownloadDisplayName: String? = null,
    val allowlistedHosts: Set<String> = emptySet(),
)

data class PendingPopupRequest(
    val id: String = UUID.randomUUID().toString(),
    val targetUrl: String,
    val host: String,
    val openInNewTab: Boolean,
)

enum class VideoSourceType {
    SNIFFED_NETWORK,
    DOM_ELEMENT,
}

data class DetectedVideo(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val mimeType: String,
    val formatLabel: String,
    val sourceType: VideoSourceType,
    val sizeBytes: Long = -1L,
    val isProbingSize: Boolean = false,
    val detectedAtMs: Long = System.currentTimeMillis(),
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val url: String = HOME_URL,
    val isHomePage: Boolean = true,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isIncognito: Boolean = false,
    val isSecure: Boolean = true,
    val blockedCountOnPage: Int = 0,
    val detectedVideos: List<DetectedVideo> = emptyList(),
) {
    companion object {
        const val HOME_URL = "about:home"
    }
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
}

data class DownloadItem(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val url: String,
    val mimeType: String,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val progressPercent: Int = -1,
    val etaSeconds: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val localUriString: String? = null,
    val filePathDisplay: String = "",
    val referer: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
)

data class DownloadConfirmPrompt(
    val url: String,
    val suggestedFileName: String,
    val mimeType: String,
    val referer: String?,
    val sizeBytes: Long? = null,
    val isCheckingSize: Boolean = true,
)

enum class MainDestination {
    BROWSER,
    TABS,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    SETTINGS,
}

data class QuickAccessSite(
    val title: String,
    val url: String,
    val accentHex: Long,
    val badgeText: String,
)

data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val visitedAtMs: Long = System.currentTimeMillis(),
)

data class BookmarkItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)
