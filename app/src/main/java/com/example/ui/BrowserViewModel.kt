package com.example.ui

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AdBlockerEngine
import com.example.data.DownloadManagerRepository
import com.example.data.HistoryBookmarksRepository
import com.example.data.SettingsRepository
import com.example.data.VideoSnifferEngine
import com.example.model.AppLanguage
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DetectedVideo
import com.example.model.DnsPreset
import com.example.model.DownloadConfirmPrompt
import com.example.model.DownloadItem
import com.example.model.DownloadLocationPreset
import com.example.model.FindInPageState
import com.example.model.HistoryEntry
import com.example.model.MainDestination
import com.example.model.PendingPopupRequest
import com.example.model.QuickAccessSite
import com.example.model.ReaderArticle
import com.example.model.SearchEngine
import com.example.model.ThemeMode
import com.example.model.VideoSourceType
import com.example.util.UrlUtils
import org.json.JSONObject
import org.json.JSONTokener
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class PendingDownloadRequest(
    val url: String,
    val suggestedFileName: String?,
    val mimeType: String?,
    val referer: String? = null,
    val knownSizeBytes: Long = -1L,
)

data class FullscreenCustomViewState(
    val tabId: String,
    val view: View,
    val callback: WebChromeClient.CustomViewCallback?,
    val playableVideo: DetectedVideo?,
)

sealed interface BrowserUiEvent {
    data class ShowMessage(val text: String) : BrowserUiEvent
    data class RequestLegacyStoragePermission(val pending: PendingDownloadRequest) : BrowserUiEvent
    data class RequestNotificationPermissionThenDownload(val pending: PendingDownloadRequest) : BrowserUiEvent
    data class LaunchVideoPlayer(
        val video: DetectedVideo,
        val referer: String?,
        val userAgent: String,
    ) : BrowserUiEvent
    data object RecreateForLanguage : BrowserUiEvent
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val settingsRepository = SettingsRepository(appContext)
    val downloadRepository = DownloadManagerRepository.getInstance(appContext)
    val historyBookmarksRepository = HistoryBookmarksRepository(appContext)

    val settings: StateFlow<BrowserSettings> = settingsRepository.settings
    val totalAdsBlocked: StateFlow<Long> = settingsRepository.totalAdsBlocked
    val history: StateFlow<List<HistoryEntry>> = historyBookmarksRepository.history
    val bookmarks: StateFlow<List<BookmarkItem>> = historyBookmarksRepository.bookmarks
    val downloads: StateFlow<List<DownloadItem>> = downloadRepository.downloads
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val initialTab = BrowserTab(
        isDesktopMode = settingsRepository.settings.value.desktopModeDefault,
    )

    private val _tabs = MutableStateFlow(listOf(initialTab))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(initialTab.id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _destination = MutableStateFlow(MainDestination.BROWSER)
    val destination: StateFlow<MainDestination> = _destination.asStateFlow()

    private val _showVideosSheet = MutableStateFlow(false)
    val showVideosSheet: StateFlow<Boolean> = _showVideosSheet.asStateFlow()

    private val _showShieldSheet = MutableStateFlow(false)
    val showShieldSheet: StateFlow<Boolean> = _showShieldSheet.asStateFlow()

    private val _fullscreenCustomView = MutableStateFlow<FullscreenCustomViewState?>(null)
    val fullscreenCustomView: StateFlow<FullscreenCustomViewState?> = _fullscreenCustomView.asStateFlow()

    private val _playingVideoPrompt = MutableStateFlow<DetectedVideo?>(null)
    val playingVideoPrompt: StateFlow<DetectedVideo?> = _playingVideoPrompt.asStateFlow()

    private val _pendingPopupRequest = MutableStateFlow<PendingPopupRequest?>(null)
    val pendingPopupRequest: StateFlow<PendingPopupRequest?> = _pendingPopupRequest.asStateFlow()

    private val _pendingDownloadConfirm = MutableStateFlow<DownloadConfirmPrompt?>(null)
    val pendingDownloadConfirm: StateFlow<DownloadConfirmPrompt?> = _pendingDownloadConfirm.asStateFlow()

    private val _totalVideosCaptured = MutableStateFlow(0)
    val totalVideosCaptured: StateFlow<Int> = _totalVideosCaptured.asStateFlow()

    private val _findInPageState = MutableStateFlow(FindInPageState())
    val findInPageState: StateFlow<FindInPageState> = _findInPageState.asStateFlow()

    private val _activeReaderArticle = MutableStateFlow<ReaderArticle?>(null)
    val activeReaderArticle: StateFlow<ReaderArticle?> = _activeReaderArticle.asStateFlow()

    private val _events = MutableSharedFlow<BrowserUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<BrowserUiEvent> = _events.asSharedFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val webViews = ConcurrentHashMap<String, WebView>()
    private val currentHostByTab = ConcurrentHashMap<String, String>()
    private val currentTitleByTab = ConcurrentHashMap<String, String>()
    private val incognitoOriginsByTab = ConcurrentHashMap<String, MutableSet<String>>()
    private val playbackActiveByTab = ConcurrentHashMap<String, Long>()
    private val latestPlayableVideoByTab = ConcurrentHashMap<String, DetectedVideo>()
    private val dismissedPromptUrlByTab = ConcurrentHashMap<String, String>()
    private val readerArticleByTab = ConcurrentHashMap<String, ReaderArticle>()
    private val probedSizes = ConcurrentHashMap<String, Long>()
    private val reloadNoCacheTabs = ConcurrentHashMap<String, Boolean>()
    private var notificationPermissionPrompted = false

    init {
        downloadRepository.updateDnsSettings(settingsRepository.settings.value)
    }

    val quickAccessSites: List<QuickAccessSite> = listOf(
        QuickAccessSite("Google", "https://www.google.com", 0xFF2563EB, "G"),
        QuickAccessSite("YouTube", "https://m.youtube.com", 0xFFDC2626, "YT"),
        QuickAccessSite("Wikipedia", "https://www.wikipedia.org", 0xFF475569, "W"),
        QuickAccessSite("DuckDuckGo", "https://duckduckgo.com", 0xFFEA580C, "D"),
        QuickAccessSite("GitHub", "https://github.com", 0xFF1E293B, "GH"),
        QuickAccessSite("Archive", "https://archive.org", 0xFF0D9488, "AR"),
    )

    fun activeTab(): BrowserTab {
        val currentId = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == currentId } ?: _tabs.value.first()
    }

    fun navigateToDestination(dest: MainDestination) {
        _destination.value = dest
    }

    fun navigateBackInApp(): Boolean {
        if (_fullscreenCustomView.value != null) {
            exitWebViewFullscreen()
            return true
        }
        if (_pendingDownloadConfirm.value != null) {
            _pendingDownloadConfirm.value = null
            return true
        }
        if (_pendingPopupRequest.value != null) {
            _pendingPopupRequest.value = null
            return true
        }
        if (_destination.value != MainDestination.BROWSER) {
            _destination.value = MainDestination.BROWSER
            return true
        }
        if (_findInPageState.value.visible) {
            closeFindInPage()
            return true
        }
        val tab = activeTab()
        if (tab.isReaderMode) {
            exitReaderModeForActiveTab()
            return true
        }
        val wv = webViews[tab.id]
        if (!tab.isHomePage && wv != null && wv.canGoBack()) {
            wv.goBack()
            return true
        }
        if (!tab.isHomePage) {
            goHomeInActiveTab()
            return true
        }
        return false
    }

    fun loadInputInActiveTab(rawInput: String) {
        val resolved = UrlUtils.resolveInputToUrl(rawInput, settings.value.searchEngine)
        if (resolved == BrowserTab.HOME_URL) {
            goHomeInActiveTab()
            return
        }
        val tabId = _activeTabId.value
        val host = UrlUtils.extractHost(resolved)
        currentHostByTab[tabId] = host
        latestPlayableVideoByTab.remove(tabId)
        dismissedPromptUrlByTab.remove(tabId)
        playbackActiveByTab.remove(tabId)
        readerArticleByTab.remove(tabId)
        _playingVideoPrompt.value = null
        _activeReaderArticle.value = null
        closeFindInPage()
        updateTab(tabId) {
            it.copy(
                url = resolved,
                isHomePage = false,
                isLoading = true,
                progress = 10,
                isReaderMode = false,
                isSecure = UrlUtils.isHttpsUrl(resolved),
                blockedCountOnPage = 0,
                detectedVideos = emptyList(),
            )
        }
        _destination.value = MainDestination.BROWSER
        val wv = getOrCreateWebView(tabId)
        wv.loadUrl(resolved)
    }

    fun goHomeInActiveTab() {
        val tabId = _activeTabId.value
        currentHostByTab.remove(tabId)
        currentTitleByTab.remove(tabId)
        latestPlayableVideoByTab.remove(tabId)
        dismissedPromptUrlByTab.remove(tabId)
        playbackActiveByTab.remove(tabId)
        readerArticleByTab.remove(tabId)
        _playingVideoPrompt.value = null
        _activeReaderArticle.value = null
        closeFindInPage()
        webViews[tabId]?.stopLoading()
        updateTab(tabId) {
            it.copy(
                url = BrowserTab.HOME_URL,
                title = "",
                isHomePage = true,
                isLoading = false,
                progress = 0,
                isReaderMode = false,
                isSecure = true,
                blockedCountOnPage = 0,
                detectedVideos = emptyList(),
                canGoBack = webViews[tabId]?.canGoBack() == true,
                canGoForward = webViews[tabId]?.canGoForward() == true,
            )
        }
    }

    fun goBackInActiveTab() {
        val tab = activeTab()
        val wv = webViews[tab.id] ?: return
        if (wv.canGoBack()) {
            wv.goBack()
        } else if (!tab.isHomePage) {
            goHomeInActiveTab()
        }
    }

    fun goForwardInActiveTab() {
        val tab = activeTab()
        val wv = webViews[tab.id] ?: return
        if (tab.isHomePage && wv.url != null) {
            updateTab(tab.id) {
                it.copy(
                    isHomePage = false,
                    url = wv.url ?: it.url,
                    title = wv.title.orEmpty(),
                    canGoBack = wv.canGoBack(),
                    canGoForward = wv.canGoForward(),
                )
            }
        } else if (wv.canGoForward()) {
            wv.goForward()
        }
    }

    fun refreshOrStopActiveTab() {
        val tab = activeTab()
        if (tab.isHomePage) return
        val wv = webViews[tab.id] ?: return
        if (tab.isLoading) {
            wv.stopLoading()
            updateTab(tab.id) { it.copy(isLoading = false, progress = 0) }
        } else {
            readerArticleByTab.remove(tab.id)
            _activeReaderArticle.value = null
            updateTab(tab.id) {
                it.copy(
                    isLoading = true,
                    progress = 10,
                    isReaderMode = false,
                    blockedCountOnPage = 0,
                    detectedVideos = emptyList(),
                )
            }
            wv.reload()
        }
    }

    fun reloadWithoutCacheActiveTab() {
        val tab = activeTab()
        if (tab.isHomePage) return
        val wv = webViews[tab.id] ?: return
        readerArticleByTab.remove(tab.id)
        latestPlayableVideoByTab.remove(tab.id)
        dismissedPromptUrlByTab.remove(tab.id)
        playbackActiveByTab.remove(tab.id)
        _playingVideoPrompt.value = null
        _activeReaderArticle.value = null
        closeFindInPage()
        updateTab(tab.id) {
            it.copy(
                isLoading = true,
                progress = 10,
                isReaderMode = false,
                blockedCountOnPage = 0,
                detectedVideos = emptyList(),
            )
        }
        reloadNoCacheTabs[tab.id] = true
        mainHandler.post {
            runCatching {
                wv.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                val targetUrl = currentUrlOrNull(tab.id) ?: tab.url
                if (targetUrl.startsWith("http://", ignoreCase = true) ||
                    targetUrl.startsWith("https://", ignoreCase = true)
                ) {
                    wv.loadUrl(
                        targetUrl,
                        mapOf(
                            "Cache-Control" to "no-cache, no-store, must-revalidate",
                            "Pragma" to "no-cache",
                        ),
                    )
                } else {
                    wv.reload()
                }
            }
        }
    }

    fun toggleDesktopModeForActiveTab() {
        val tab = activeTab()
        val newDesktop = !tab.isDesktopMode
        updateTab(tab.id) { it.copy(isDesktopMode = newDesktop) }
        webViews[tab.id]?.let { wv ->
            applyWebViewUserAgentAndViewport(wv, newDesktop)
            if (!tab.isHomePage) {
                wv.reload()
            }
        }
        val msg = if (newDesktop) {
            appContext.getString(R.string.desktop_mode_on)
        } else {
            appContext.getString(R.string.desktop_mode_off)
        }
        _events.tryEmit(BrowserUiEvent.ShowMessage(msg))
    }

    fun openNewIncognitoTab(url: String = BrowserTab.HOME_URL): BrowserTab =
        openNewTab(url = url, switchToTab = true, isIncognito = true)

    fun openNewTab(
        url: String = BrowserTab.HOME_URL,
        switchToTab: Boolean = true,
        isIncognito: Boolean = false,
    ): BrowserTab {
        val isHome = url == BrowserTab.HOME_URL
        val newTab = BrowserTab(
            url = url,
            isHomePage = isHome,
            isDesktopMode = settings.value.desktopModeDefault,
            isIncognito = isIncognito,
            isSecure = isHome || UrlUtils.isHttpsUrl(url),
        )
        _tabs.update { it + newTab }
        if (switchToTab) {
            _activeTabId.value = newTab.id
            _destination.value = MainDestination.BROWSER
            _playingVideoPrompt.value = null
            _activeReaderArticle.value = null
            closeFindInPage()
        }
        if (!isHome) {
            currentHostByTab[newTab.id] = UrlUtils.extractHost(url)
            getOrCreateWebView(newTab.id).loadUrl(url)
        }
        return newTab
    }

    fun selectTab(tabId: String) {
        val targetTab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        closeFindInPage()
        _activeTabId.value = tabId
        _destination.value = MainDestination.BROWSER
        _activeReaderArticle.value = if (!targetTab.isHomePage && targetTab.isReaderMode) {
            readerArticleByTab[tabId]
        } else {
            null
        }
        if (targetTab.isHomePage) {
            _playingVideoPrompt.value = null
        } else {
            val candidate = latestPlayableVideoByTab[tabId] ?: targetTab.detectedVideos.firstOrNull()
            val dismissedUrl = dismissedPromptUrlByTab[tabId]
            _playingVideoPrompt.value = if (candidate != null && candidate.url != dismissedUrl) {
                candidate
            } else {
                null
            }
        }
    }

    fun closeTab(tabId: String) {
        val wasIncognito = _tabs.value.firstOrNull { it.id == tabId }?.isIncognito == true
        destroyWebView(tabId, isIncognito = wasIncognito)
        val remaining = _tabs.value.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
            _destination.value = MainDestination.BROWSER
            _playingVideoPrompt.value = null
            _activeReaderArticle.value = null
            closeFindInPage()
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                closeFindInPage()
                val nextId = remaining.last().id
                _activeTabId.value = nextId
                val nextTab = remaining.last()
                _activeReaderArticle.value = if (!nextTab.isHomePage && nextTab.isReaderMode) {
                    readerArticleByTab[nextId]
                } else {
                    null
                }
                val candidate = latestPlayableVideoByTab[nextId] ?: nextTab.detectedVideos.firstOrNull()
                _playingVideoPrompt.value = if (!nextTab.isHomePage && candidate != null && candidate.url != dismissedPromptUrlByTab[nextId]) {
                    candidate
                } else {
                    null
                }
            }
        }
    }

    fun closeAllTabs() {
        val tabSnapshots = _tabs.value
        tabSnapshots.forEach { destroyWebView(it.id, isIncognito = it.isIncognito) }
        val fresh = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        _playingVideoPrompt.value = null
        _activeReaderArticle.value = null
        closeFindInPage()
        _destination.value = MainDestination.BROWSER
    }

    fun getOrCreateWebView(tabId: String): WebView {
        webViews[tabId]?.let { return it }
        val wv = createConfiguredWebView(tabId)
        webViews[tabId] = wv
        return wv
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(tabId: String): WebView {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        val isDesktop = tab?.isDesktopMode ?: settings.value.desktopModeDefault
        val isIncognito = tab?.isIncognito == true
        val currentSettings = settings.value

        return WebView(appContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            this.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = !isIncognito
                saveFormData = !isIncognito
                if (isIncognito) {
                    cacheMode = WebSettings.LOAD_NO_CACHE
                }
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically =
                    currentSettings.askBeforePopups || !currentSettings.blockPopups
            }
            applyWebViewUserAgentAndViewport(this, isDesktop)
            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, !isIncognito)
            }

            addJavascriptInterface(
                VideoBridge(tabId),
                "SuperBrowserVideo",
            )

            setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
                if (tabId == _activeTabId.value) {
                    mainHandler.post {
                        if (_activeTabId.value == tabId) {
                            _findInPageState.update { state ->
                                state.copy(
                                    activeMatch = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0,
                                    totalMatches = numberOfMatches,
                                )
                            }
                        }
                    }
                }
            }

            setDownloadListener { url, _, contentDisposition, mimetype, contentLength ->
                try {
                    if (!url.isNullOrBlank()) {
                        val activeSettings = this@BrowserViewModel.settings.value
                        val pageHost = currentHostByTab[tabId].orEmpty()
                        if (AdBlockerEngine.isAdUrl(url) ||
                            AdBlockerEngine.shouldBlockRequest(
                                requestUrl = url,
                                pageHost = pageHost,
                                adBlockerEnabled = activeSettings.adBlockerEnabled,
                                allowlistedHosts = activeSettings.allowlistedHosts,
                            )
                        ) {
                            settingsRepository.incrementTotalAdsBlocked()
                            updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                            return@setDownloadListener
                        }
                        val guessedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                        promptDownloadConfirmation(
                            url = url,
                            suggestedFileName = guessedName,
                            mimeType = mimetype,
                            referer = currentUrlOrNull(tabId),
                            knownSizeBytes = if (contentLength > 0L) contentLength else null,
                        )
                    }
                } catch (_: Throwable) {
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    return try {
                        val targetUrl = request?.url?.toString() ?: return false
                        val activeSettings = this@BrowserViewModel.settings.value
                        val currentHost = currentHostByTab[tabId].orEmpty()

                        if (targetUrl.startsWith("http://", ignoreCase = true) ||
                            targetUrl.startsWith("https://", ignoreCase = true)
                        ) {
                            val targetHost = UrlUtils.extractHost(targetUrl)

                            // Block known ad/tracker redirects silently when Ad Blocker is enabled
                            if (AdBlockerEngine.shouldBlockRequest(
                                    requestUrl = targetUrl,
                                    pageHost = currentHost,
                                    adBlockerEnabled = activeSettings.adBlockerEnabled,
                                    allowlistedHosts = activeSettings.allowlistedHosts,
                                )
                            ) {
                                settingsRepository.incrementTotalAdsBlocked()
                                updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                                return true
                            }

                            val hasGesture = request.hasGesture()
                            val isMainFrame = request.isForMainFrame

                            // Intercept user-tapped direct download/media links cleanly (never for ad URLs)
                            if (hasGesture && UrlUtils.isLikelyDownloadUrl(targetUrl)) {
                                if (AdBlockerEngine.isAdUrl(targetUrl)) {
                                    settingsRepository.incrementTotalAdsBlocked()
                                    updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                                    return true
                                }
                                val guessedName = runCatching {
                                    URLUtil.guessFileName(targetUrl, null, null)
                                }.getOrNull()
                                promptDownloadConfirmation(
                                    url = targetUrl,
                                    suggestedFileName = guessedName,
                                    mimeType = null,
                                    referer = currentUrlOrNull(tabId),
                                )
                                return true
                            }

                            // Catch unexpected script redirects without user gesture to another domain
                            val tabSnapshot = _tabs.value.firstOrNull { it.id == tabId }
                            val isCrossDomainAutoRedirect = isMainFrame &&
                                !hasGesture &&
                                tabSnapshot != null &&
                                !tabSnapshot.isLoading &&
                                currentHost.isNotBlank() &&
                                targetHost.isNotBlank() &&
                                targetHost != currentHost &&
                                !targetHost.endsWith(".$currentHost") &&
                                !currentHost.endsWith(".$targetHost")

                            if (isCrossDomainAutoRedirect) {
                                if (activeSettings.askBeforePopups) {
                                    promptPopupConfirmation(
                                        targetUrl = targetUrl,
                                        openInNewTab = false,
                                    )
                                    return true
                                } else if (activeSettings.blockPopups) {
                                    settingsRepository.incrementTotalAdsBlocked()
                                    updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                                    return true
                                }
                            }

                            currentHostByTab[tabId] = targetHost
                            return false
                        }

                        // External scheme (mailto:, tel:, intent:, market:, etc.)
                        if (activeSettings.askBeforePopups) {
                            promptPopupConfirmation(
                                targetUrl = targetUrl,
                                openInNewTab = false,
                            )
                        } else if (!activeSettings.blockPopups || request.hasGesture()) {
                            runCatching {
                                val intent = Intent.parseUri(targetUrl, Intent.URI_INTENT_SCHEME).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                appContext.startActivity(intent)
                            }
                        }
                        true
                    } catch (_: Throwable) {
                        true
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    try {
                        super.onPageStarted(view, url, favicon)
                        val safeUrl = url.orEmpty()
                        currentHostByTab[tabId] = UrlUtils.extractHost(safeUrl)
                        if (isIncognito && safeUrl.startsWith("http", ignoreCase = true)) {
                            runCatching {
                                val uri = Uri.parse(safeUrl)
                                val origin = "${uri.scheme}://${uri.authority}"
                                incognitoOriginsByTab
                                    .getOrPut(tabId) { Collections.synchronizedSet(mutableSetOf()) }
                                    .add(origin)
                            }
                        }
                        readerArticleByTab.remove(tabId)
                        updateTab(tabId) {
                            it.copy(
                                url = if (safeUrl.isNotBlank()) safeUrl else it.url,
                                isHomePage = false,
                                isLoading = true,
                                progress = 15,
                                isReaderMode = false,
                                isSecure = UrlUtils.isHttpsUrl(safeUrl),
                                blockedCountOnPage = 0,
                                detectedVideos = emptyList(),
                                canGoBack = view?.canGoBack() == true,
                                canGoForward = view?.canGoForward() == true,
                            )
                        }
                        if (tabId == _activeTabId.value) {
                            latestPlayableVideoByTab.remove(tabId)
                            dismissedPromptUrlByTab.remove(tabId)
                            playbackActiveByTab.remove(tabId)
                            mainHandler.post {
                                if (_activeTabId.value == tabId) {
                                    _playingVideoPrompt.value = null
                                    _activeReaderArticle.value = null
                                }
                            }
                        } else {
                            latestPlayableVideoByTab.remove(tabId)
                            dismissedPromptUrlByTab.remove(tabId)
                            playbackActiveByTab.remove(tabId)
                        }
                    } catch (_: Throwable) {
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    try {
                        super.onPageFinished(view, url)
                        val safeUrl = url.orEmpty()
                        val title = view?.title.orEmpty()
                        currentHostByTab[tabId] = UrlUtils.extractHost(safeUrl)
                        currentTitleByTab[tabId] = title

                        val resolvedTitle = title.ifBlank { UrlUtils.extractHost(safeUrl) }
                        updateTab(tabId) {
                            it.copy(
                                url = if (safeUrl.isNotBlank()) safeUrl else it.url,
                                title = resolvedTitle,
                                isLoading = false,
                                progress = 100,
                                isSecure = UrlUtils.isHttpsUrl(safeUrl),
                                canGoBack = view?.canGoBack() == true,
                                canGoForward = view?.canGoForward() == true,
                            )
                        }

                        if (!isIncognito && safeUrl.startsWith("http", ignoreCase = true)) {
                            historyBookmarksRepository.recordVisit(resolvedTitle, safeUrl)
                        }

                        if (reloadNoCacheTabs.remove(tabId) == true && !isIncognito) {
                            runCatching { view?.settings?.cacheMode = WebSettings.LOAD_DEFAULT }
                        }

                        val activeSettings = this@BrowserViewModel.settings.value
                        val host = currentHostByTab[tabId].orEmpty()
                        if (activeSettings.adBlockerEnabled &&
                            !AdBlockerEngine.isSiteAllowlisted(host, activeSettings.allowlistedHosts)
                        ) {
                            safeEvaluateJavascript(view, AdBlockerEngine.AD_HIDE_CSS_JS)
                        }
                        safeEvaluateJavascript(view, VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS)
                    } catch (_: Throwable) {
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    return try {
                        val reqUrl = request?.url?.toString() ?: return null
                        val activeSettings = this@BrowserViewModel.settings.value
                        val pageHost = currentHostByTab[tabId].orEmpty()

                        if (AdBlockerEngine.shouldBlockRequest(
                                requestUrl = reqUrl,
                                pageHost = pageHost,
                                adBlockerEnabled = activeSettings.adBlockerEnabled,
                                allowlistedHosts = activeSettings.allowlistedHosts,
                            )
                        ) {
                            settingsRepository.incrementTotalAdsBlocked()
                            updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                            return AdBlockerEngine.emptyBlockedResponse()
                        }

                        val pageTitle = currentTitleByTab[tabId].orEmpty()
                        val pageUrl = currentUrlOrNull(tabId)
                        val sniffed = VideoSnifferEngine.inspectNetworkRequest(reqUrl, pageTitle, pageUrl)
                        if (sniffed != null) {
                            registerDetectedVideo(tabId, sniffed, isPlaying = false)
                        }
                        null
                    } catch (_: Throwable) {
                        null
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    try {
                        updateTab(tabId) {
                            it.copy(
                                progress = newProgress,
                                isLoading = newProgress in 1..99,
                                canGoBack = view?.canGoBack() == true,
                                canGoForward = view?.canGoForward() == true,
                            )
                        }
                        if (newProgress >= 30 && newProgress % 30 == 0) {
                            safeEvaluateJavascript(view, VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS)
                        }
                    } catch (_: Throwable) {
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    try {
                        val cleanTitle = title.orEmpty()
                        currentTitleByTab[tabId] = cleanTitle
                        if (cleanTitle.isNotBlank()) {
                            updateTab(tabId) { it.copy(title = cleanTitle) }
                        }
                    } catch (_: Throwable) {
                    }
                }

                override fun onShowCustomView(
                    view: View?,
                    callback: WebChromeClient.CustomViewCallback?,
                ) {
                    try {
                        if (view == null) return
                        safeEvaluateJavascript(webViews[tabId], VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS)
                        val tabSnapshot = _tabs.value.firstOrNull { it.id == tabId }
                        val playable = _playingVideoPrompt.value?.takeIf { prompt ->
                            tabId == _activeTabId.value && !VideoSnifferEngine.isAdOrTrackerVideoUrl(prompt.url)
                        } ?: VideoSnifferEngine.selectBestPlayableVideo(tabSnapshot?.detectedVideos.orEmpty())
                            ?: latestPlayableVideoByTab[tabId]?.takeIf { !VideoSnifferEngine.isAdOrTrackerVideoUrl(it.url) }

                        if (playable != null && !playable.isBlobStream) {
                            runCatching { callback?.onCustomViewHidden() }
                            openVideoPlayer(playable)
                            return
                        }

                        val streamFallback = playable ?: currentUrlOrNull(tabId)?.let { pageUrl ->
                            DetectedVideo(
                                url = "blob:$pageUrl",
                                title = currentTitleByTab[tabId].orEmpty().ifBlank { UrlUtils.extractHost(pageUrl) },
                                mimeType = "video/mp4",
                                formatLabel = "STREAM",
                                sourceType = VideoSourceType.DOM_ELEMENT,
                                pageUrl = pageUrl,
                                isDownloadable = false,
                                isBlobStream = true,
                                isActivelyPlaying = true,
                            )
                        }

                        _fullscreenCustomView.value = FullscreenCustomViewState(
                            tabId = tabId,
                            view = view,
                            callback = callback,
                            playableVideo = streamFallback,
                        )
                    } catch (_: Throwable) {
                        runCatching { callback?.onCustomViewHidden() }
                    }
                }

                override fun onHideCustomView() {
                    runCatching {
                        val current = _fullscreenCustomView.value
                        _fullscreenCustomView.value = null
                        current?.callback?.onCustomViewHidden()
                    }
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?,
                ): Boolean {
                    return try {
                        val activeSettings = this@BrowserViewModel.settings.value
                        val hitUrl = runCatching { view?.hitTestResult?.extra }.getOrNull()

                        // Fast path if hitTestResult already resolved the target URL
                        if (!hitUrl.isNullOrBlank() &&
                            (hitUrl.startsWith("http://", ignoreCase = true) ||
                                hitUrl.startsWith("https://", ignoreCase = true))
                        ) {
                            handlePopupWindowUrl(
                                tabId = tabId,
                                targetUrl = hitUrl,
                                isUserGesture = isUserGesture,
                            )
                            return false
                        }

                        // If asking is OFF and pop-ups are blocked without user gesture, reject cleanly
                        if (!activeSettings.askBeforePopups && activeSettings.blockPopups && !isUserGesture) {
                            settingsRepository.incrementTotalAdsBlocked()
                            updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                            return false
                        }

                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                        val probeWebView = createPopupProbeWebView(
                            tabId = tabId,
                            isUserGesture = isUserGesture,
                        )
                        transport.webView = probeWebView
                        resultMsg.sendToTarget()
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
        }
    }

    private fun createPopupProbeWebView(
        tabId: String,
        isUserGesture: Boolean,
    ): WebView {
        var resolved = false
        val probe = WebView(appContext)

        fun cleanupProbe() {
            mainHandler.post {
                runCatching {
                    probe.stopLoading()
                    (probe.parent as? ViewGroup)?.removeView(probe)
                    probe.removeAllViews()
                    probe.destroy()
                }
            }
        }

        probe.settings.javaScriptEnabled = false
        probe.setDownloadListener { url, _, contentDisposition, mimetype, contentLength ->
            if (!resolved && !url.isNullOrBlank()) {
                resolved = true
                if (!AdBlockerEngine.isAdUrl(url)) {
                    val guessedName = runCatching {
                        URLUtil.guessFileName(url, contentDisposition, mimetype)
                    }.getOrNull()
                    promptDownloadConfirmation(
                        url = url,
                        suggestedFileName = guessedName,
                        mimeType = mimetype,
                        referer = currentUrlOrNull(tabId),
                        knownSizeBytes = if (contentLength > 0L) contentLength else null,
                    )
                }
            }
            cleanupProbe()
        }
        probe.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString()
                if (!resolved && !url.isNullOrBlank()) {
                    resolved = true
                    handlePopupWindowUrl(tabId, url, isUserGesture)
                }
                cleanupProbe()
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (!resolved && !url.isNullOrBlank() && url != "about:blank") {
                    resolved = true
                    handlePopupWindowUrl(tabId, url, isUserGesture)
                }
                cleanupProbe()
            }
        }

        // Fallback cleanup if the pop-up never resolves
        mainHandler.postDelayed({
            if (!resolved) {
                resolved = true
                cleanupProbe()
            }
        }, 3000L)

        return probe
    }

    private fun handlePopupWindowUrl(
        tabId: String,
        targetUrl: String,
        isUserGesture: Boolean,
    ) {
        mainHandler.post {
            try {
                val activeSettings = settings.value
                val pageHost = currentHostByTab[tabId].orEmpty()

                if (AdBlockerEngine.shouldBlockRequest(
                        requestUrl = targetUrl,
                        pageHost = pageHost,
                        adBlockerEnabled = activeSettings.adBlockerEnabled,
                        allowlistedHosts = activeSettings.allowlistedHosts,
                    )
                ) {
                    settingsRepository.incrementTotalAdsBlocked()
                    updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                    return@post
                }

                // Target="_blank" direct file or video download link (never for ad URLs)
                if (isUserGesture && UrlUtils.isLikelyDownloadUrl(targetUrl)) {
                    if (AdBlockerEngine.isAdUrl(targetUrl)) {
                        settingsRepository.incrementTotalAdsBlocked()
                        updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                        return@post
                    }
                    val guessedName = runCatching {
                        URLUtil.guessFileName(targetUrl, null, null)
                    }.getOrNull()
                    promptDownloadConfirmation(
                        url = targetUrl,
                        suggestedFileName = guessedName,
                        mimeType = null,
                        referer = currentUrlOrNull(tabId),
                    )
                    return@post
                }

                if (activeSettings.askBeforePopups) {
                    promptPopupConfirmation(
                        targetUrl = targetUrl,
                        openInNewTab = true,
                    )
                } else if (activeSettings.blockPopups && !isUserGesture) {
                    settingsRepository.incrementTotalAdsBlocked()
                    updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
                } else if (targetUrl.startsWith("http://", ignoreCase = true) ||
                    targetUrl.startsWith("https://", ignoreCase = true)
                ) {
                    openNewTab(url = targetUrl, switchToTab = true)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun promptPopupConfirmation(
        targetUrl: String,
        openInNewTab: Boolean,
    ) {
        val host = UrlUtils.extractHost(targetUrl).ifBlank { targetUrl }
        mainHandler.post {
            _pendingPopupRequest.value = PendingPopupRequest(
                targetUrl = targetUrl,
                host = host,
                openInNewTab = openInNewTab,
            )
        }
    }

    fun confirmPendingPopup() {
        val pending = _pendingPopupRequest.value ?: return
        _pendingPopupRequest.value = null
        val url = pending.targetUrl
        try {
            if (url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true)
            ) {
                if (pending.openInNewTab) {
                    openNewTab(url = url, switchToTab = true)
                } else {
                    loadInputInActiveTab(url)
                }
            } else {
                val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
            }
        } catch (_: Throwable) {
        }
    }

    fun dismissPendingPopup() {
        val tabId = _activeTabId.value
        _pendingPopupRequest.value = null
        settingsRepository.incrementTotalAdsBlocked()
        updateTab(tabId) { it.copy(blockedCountOnPage = it.blockedCountOnPage + 1) }
    }

    private fun safeEvaluateJavascript(webView: WebView?, script: String) {
        if (webView == null) return
        mainHandler.post {
            runCatching {
                webView.evaluateJavascript(script, null)
            }
        }
    }

    private fun applyWebViewUserAgentAndViewport(webView: WebView, desktopMode: Boolean) {
        runCatching {
            webView.settings.apply {
                userAgentString = if (desktopMode) DESKTOP_USER_AGENT else null
                useWideViewPort = true
                loadWithOverviewMode = desktopMode
            }
        }
    }

    private inner class VideoBridge(private val tabId: String) {
        @JavascriptInterface
        fun onVideoDetected(url: String?, title: String?, mime: String?, isPlaying: Boolean) {
            onVideoDetected(url, title, mime, isPlaying, 0, 0, 0.0)
        }

        @JavascriptInterface
        fun onVideoDetected(
            url: String?,
            title: String?,
            mime: String?,
            isPlaying: Boolean,
            width: Int,
            height: Int,
            durationSec: Double,
        ) {
            try {
                val detected = VideoSnifferEngine.fromDomVideo(
                    url = url,
                    pageTitle = title.orEmpty().ifBlank { currentTitleByTab[tabId].orEmpty() },
                    mimeHint = mime,
                    videoWidth = width,
                    videoHeight = height,
                    durationSec = durationSec,
                    isActivelyPlaying = isPlaying,
                    pageUrl = currentUrlOrNull(tabId),
                ) ?: return
                if (isPlaying) {
                    playbackActiveByTab[tabId] = System.currentTimeMillis()
                }
                registerDetectedVideo(tabId, detected, isPlaying)
            } catch (_: Throwable) {
            }
        }

        @JavascriptInterface
        fun onPlaybackActive(title: String?) {
            try {
                playbackActiveByTab[tabId] = System.currentTimeMillis()
                val tabVideos = _tabs.value.firstOrNull { it.id == tabId }?.detectedVideos.orEmpty()
                val existingVideo = (VideoSnifferEngine.selectBestPlayableVideo(tabVideos)
                    ?: latestPlayableVideoByTab[tabId])
                    ?.takeUnless { VideoSnifferEngine.isAdOrTrackerVideoUrl(it.url) }
                val pageUrl = currentUrlOrNull(tabId)
                val tabVideo = existingVideo ?: pageUrl?.let { url ->
                    DetectedVideo(
                        url = "blob:$url",
                        title = title?.trim()?.takeIf { it.isNotBlank() }
                            ?: currentTitleByTab[tabId].orEmpty().ifBlank { UrlUtils.extractHost(url) },
                        mimeType = "video/mp4",
                        formatLabel = "STREAM",
                        sourceType = VideoSourceType.DOM_ELEMENT,
                        pageUrl = url,
                        isDownloadable = false,
                        isBlobStream = true,
                        isActivelyPlaying = true,
                    )
                }
                if (tabVideo != null && tabId == _activeTabId.value) {
                    val updatedTitle = title?.trim()?.takeIf { it.isNotBlank() }
                    val resolved = if (updatedTitle != null) {
                        tabVideo.copy(title = updatedTitle)
                    } else {
                        tabVideo
                    }
                    latestPlayableVideoByTab[tabId] = resolved
                    dismissedPromptUrlByTab.remove(tabId)
                    mainHandler.post {
                        if (_activeTabId.value == tabId) {
                            _playingVideoPrompt.value = resolved
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun registerDetectedVideo(
        tabId: String,
        video: DetectedVideo,
        isPlaying: Boolean,
    ) {
        if (VideoSnifferEngine.isAdOrTrackerVideoUrl(video.url)) return
        val tabSnapshot = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tabSnapshot.isHomePage) return

        val downloaderOn = settings.value.videoDownloaderEnabled
        val cachedSize = if (video.isBlobStream) null else probedSizes[video.url]
        val initialSize = cachedSize ?: video.sizeBytes
        val initialScore = VideoSnifferEngine.computeQualityScore(
            url = video.url,
            formatLabel = video.formatLabel,
            sourceType = video.sourceType,
            videoWidth = video.videoWidth,
            videoHeight = video.videoHeight,
            durationSec = video.durationSec,
            isActivelyPlaying = isPlaying || video.isActivelyPlaying,
            sizeBytes = initialSize,
            isBlobStream = video.isBlobStream,
        )
        val initialVideo = video.copy(
            sizeBytes = initialSize,
            isProbingSize = cachedSize == null && !video.isBlobStream,
            isActivelyPlaying = isPlaying || video.isActivelyPlaying,
            qualityScore = initialScore,
        )

        var bestVideo: DetectedVideo = initialVideo
        if (downloaderOn) {
            var isNew = false
            _tabs.update { currentTabs ->
                currentTabs.map { tab ->
                    if (tab.id != tabId) {
                        tab
                    } else {
                        val hasDirectHttp = tab.detectedVideos.any { !it.isBlobStream }
                        // If a real HTTP/HLS video already exists and a blob <video> started playing,
                        // boost the top HTTP/HLS video with active playback/dimensions rather than replacing it.
                        if (initialVideo.isBlobStream && hasDirectHttp) {
                            val boostedList = tab.detectedVideos.mapIndexed { idx, item ->
                                if (idx == 0 && !item.isBlobStream) {
                                    val w = maxOf(item.videoWidth, initialVideo.videoWidth)
                                    val h = maxOf(item.videoHeight, initialVideo.videoHeight)
                                    val dur = maxOf(item.durationSec, initialVideo.durationSec)
                                    val active = isPlaying || item.isActivelyPlaying
                                    item.copy(
                                        videoWidth = w,
                                        videoHeight = h,
                                        durationSec = dur,
                                        isActivelyPlaying = active,
                                        qualityScore = VideoSnifferEngine.computeQualityScore(
                                            url = item.url,
                                            formatLabel = item.formatLabel,
                                            sourceType = item.sourceType,
                                            videoWidth = w,
                                            videoHeight = h,
                                            durationSec = dur,
                                            isActivelyPlaying = active,
                                            sizeBytes = item.sizeBytes,
                                            isBlobStream = false,
                                        ),
                                    )
                                } else {
                                    item
                                }
                            }
                            val prioritized = VideoSnifferEngine.prioritizeVideos(boostedList)
                            if (prioritized.isNotEmpty()) {
                                bestVideo = prioritized.first()
                            }
                            return@map tab.copy(detectedVideos = prioritized)
                        }

                        val existing = tab.detectedVideos.firstOrNull { it.url == initialVideo.url }
                        val mergedList = if (existing != null) {
                            tab.detectedVideos.map { item ->
                                if (item.url == initialVideo.url) {
                                    val w = maxOf(item.videoWidth, initialVideo.videoWidth)
                                    val h = maxOf(item.videoHeight, initialVideo.videoHeight)
                                    val dur = maxOf(item.durationSec, initialVideo.durationSec)
                                    val active = isPlaying || item.isActivelyPlaying
                                    val resolvedSize = cachedSize ?: item.sizeBytes
                                    val resolvedProbing = if (cachedSize != null || item.isBlobStream) false else item.isProbingSize
                                    item.copy(
                                        title = initialVideo.title.ifBlank { item.title },
                                        videoWidth = w,
                                        videoHeight = h,
                                        durationSec = dur,
                                        isActivelyPlaying = active,
                                        sizeBytes = resolvedSize,
                                        isProbingSize = resolvedProbing,
                                        qualityScore = VideoSnifferEngine.computeQualityScore(
                                            url = item.url,
                                            formatLabel = item.formatLabel,
                                            sourceType = item.sourceType,
                                            videoWidth = w,
                                            videoHeight = h,
                                            durationSec = dur,
                                            isActivelyPlaying = active,
                                            sizeBytes = resolvedSize,
                                            isBlobStream = item.isBlobStream,
                                        ),
                                    )
                                } else if (isPlaying && item.isActivelyPlaying) {
                                    item.copy(
                                        isActivelyPlaying = false,
                                        qualityScore = VideoSnifferEngine.computeQualityScore(
                                            url = item.url,
                                            formatLabel = item.formatLabel,
                                            sourceType = item.sourceType,
                                            videoWidth = item.videoWidth,
                                            videoHeight = item.videoHeight,
                                            durationSec = item.durationSec,
                                            isActivelyPlaying = false,
                                            sizeBytes = item.sizeBytes,
                                            isBlobStream = item.isBlobStream,
                                        ),
                                    )
                                } else {
                                    item
                                }
                            }
                        } else {
                            isNew = true
                            val baseList = if (isPlaying) {
                                tab.detectedVideos.map { item ->
                                    if (item.isActivelyPlaying) {
                                        item.copy(
                                            isActivelyPlaying = false,
                                            qualityScore = VideoSnifferEngine.computeQualityScore(
                                                url = item.url,
                                                formatLabel = item.formatLabel,
                                                sourceType = item.sourceType,
                                                videoWidth = item.videoWidth,
                                                videoHeight = item.videoHeight,
                                                durationSec = item.durationSec,
                                                isActivelyPlaying = false,
                                                sizeBytes = item.sizeBytes,
                                                isBlobStream = item.isBlobStream,
                                            ),
                                        )
                                    } else {
                                        item
                                    }
                                }
                            } else {
                                tab.detectedVideos
                            }
                            listOf(initialVideo) + baseList
                        }

                        val prioritized = VideoSnifferEngine.prioritizeVideos(mergedList)
                        if (prioritized.isNotEmpty()) {
                            bestVideo = prioritized.first()
                        }
                        tab.copy(detectedVideos = prioritized)
                    }
                }
            }
            if (isNew) {
                _totalVideosCaptured.update { it + 1 }
                if (cachedSize == null && !initialVideo.isBlobStream) {
                    probeVideoSizeAsync(tabId, initialVideo.url)
                }
            }
        } else {
            val previousBest = latestPlayableVideoByTab[tabId]
            bestVideo = VideoSnifferEngine.selectBestPlayableVideo(
                listOfNotNull(initialVideo, previousBest),
            ) ?: initialVideo
        }

        latestPlayableVideoByTab[tabId] = bestVideo

        if (isPlaying) {
            dismissedPromptUrlByTab.remove(tabId)
        }
        val isDismissedSameUrl = dismissedPromptUrlByTab[tabId] == bestVideo.url
        if (tabId == _activeTabId.value && (isPlaying || !isDismissedSameUrl)) {
            mainHandler.post {
                if (_activeTabId.value == tabId) {
                    _playingVideoPrompt.value = bestVideo
                }
            }
        }
        _fullscreenCustomView.update { current ->
            if (current != null && current.tabId == tabId && (current.playableVideo == null || current.playableVideo.isBlobStream)) {
                current.copy(playableVideo = bestVideo)
            } else {
                current
            }
        }
    }

    private fun probeVideoSizeAsync(tabId: String, videoUrl: String) {
        viewModelScope.launch {
            val tab = _tabs.value.firstOrNull { it.id == tabId }
            val ua = if (tab?.isDesktopMode == true) DESKTOP_USER_AGENT else safeDefaultUserAgent()
            val referer = currentUrlOrNull(tabId)
            val size = downloadRepository.probeFileSize(videoUrl, ua, referer)
            probedSizes[videoUrl] = size
            var updatedBestForTab: DetectedVideo? = null
            _tabs.update { currentTabs ->
                currentTabs.map { item ->
                    val updatedList = VideoSnifferEngine.prioritizeVideos(
                        item.detectedVideos.map { v ->
                            if (v.url == videoUrl) {
                                v.copy(
                                    sizeBytes = size,
                                    isProbingSize = false,
                                    qualityScore = VideoSnifferEngine.computeQualityScore(
                                        url = v.url,
                                        formatLabel = v.formatLabel,
                                        sourceType = v.sourceType,
                                        videoWidth = v.videoWidth,
                                        videoHeight = v.videoHeight,
                                        durationSec = v.durationSec,
                                        isActivelyPlaying = v.isActivelyPlaying,
                                        sizeBytes = size,
                                    ),
                                )
                            } else {
                                v
                            }
                        },
                    )
                    if (item.id == tabId) {
                        updatedBestForTab = updatedList.firstOrNull()
                    }
                    item.copy(detectedVideos = updatedList)
                }
            }
            val best = updatedBestForTab
            if (best != null) {
                latestPlayableVideoByTab[tabId] = best
                if (tabId == _activeTabId.value && dismissedPromptUrlByTab[tabId] != best.url) {
                    _playingVideoPrompt.update { best }
                }
            } else {
                latestPlayableVideoByTab[tabId]?.let { latest ->
                    if (latest.url == videoUrl) {
                        latestPlayableVideoByTab[tabId] = latest.copy(sizeBytes = size, isProbingSize = false)
                    }
                }
                _playingVideoPrompt.update { current ->
                    if (current?.url == videoUrl) current.copy(sizeBytes = size, isProbingSize = false) else current
                }
            }
            _fullscreenCustomView.update { current ->
                val pv = current?.playableVideo
                if (pv?.url == videoUrl) {
                    current.copy(playableVideo = pv.copy(sizeBytes = size, isProbingSize = false))
                } else {
                    current
                }
            }
        }
    }

    fun dismissPlayingVideoPrompt() {
        val currentPrompt = _playingVideoPrompt.value
        if (currentPrompt != null) {
            dismissedPromptUrlByTab[_activeTabId.value] = currentPrompt.url
        }
        _playingVideoPrompt.value = null
    }

    fun setShowVideosSheet(show: Boolean) {
        _showVideosSheet.value = show
        if (show) {
            val tab = activeTab()
            tab.detectedVideos
                .filter {
                    !it.isBlobStream &&
                        it.sizeBytes < 0L &&
                        !it.isProbingSize &&
                        !probedSizes.containsKey(it.url)
                }
                .forEach { probeVideoSizeAsync(tab.id, it.url) }
        }
    }

    fun setShowShieldSheet(show: Boolean) {
        _showShieldSheet.value = show
    }

    fun openVideoPlayer(video: DetectedVideo) {
        _showVideosSheet.value = false
        val tab = activeTab()
        val ua = if (tab.isDesktopMode) DESKTOP_USER_AGENT else safeDefaultUserAgent()
        val referer = currentUrlOrNull(tab.id)
        val resolvedVideo = if (video.pageUrl.isBlank() && !referer.isNullOrBlank()) {
            video.copy(pageUrl = referer)
        } else {
            video
        }
        _events.tryEmit(
            BrowserUiEvent.LaunchVideoPlayer(
                video = resolvedVideo,
                referer = referer,
                userAgent = ua,
            ),
        )
    }

    fun openDownloadedVideoInPlayer(item: DownloadItem) {
        val localUri = item.localUriString?.takeIf { it.isNotBlank() } ?: return
        val ext = item.fileName.substringAfterLast('.', "MP4").uppercase()
        val video = DetectedVideo(
            url = localUri,
            title = item.fileName,
            mimeType = item.mimeType.ifBlank { "video/mp4" },
            formatLabel = ext,
            sourceType = VideoSourceType.DOM_ELEMENT,
            sizeBytes = item.downloadedBytes.coerceAtLeast(item.totalBytes),
            isDownloadable = false,
        )
        _events.tryEmit(
            BrowserUiEvent.LaunchVideoPlayer(
                video = video,
                referer = null,
                userAgent = safeDefaultUserAgent(),
            ),
        )
    }

    // Find in Page
    fun openFindInPage() {
        val tab = activeTab()
        if (tab.isHomePage) return
        if (tab.isReaderMode) {
            exitReaderModeForActiveTab()
        }
        val currentQuery = _findInPageState.value.query
        _findInPageState.update { it.copy(visible = true) }
        if (currentQuery.isNotBlank()) {
            webViews[tab.id]?.findAllAsync(currentQuery)
        }
    }

    fun closeFindInPage() {
        _findInPageState.value = FindInPageState()
        val tabId = _activeTabId.value
        runCatching { webViews[tabId]?.clearMatches() }
    }

    fun updateFindQuery(query: String) {
        val tab = activeTab()
        _findInPageState.update {
            it.copy(
                visible = true,
                query = query,
                activeMatch = 0,
                totalMatches = 0,
            )
        }
        val wv = webViews[tab.id] ?: return
        if (query.isBlank()) {
            wv.clearMatches()
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNextMatch(forward: Boolean) {
        val tab = activeTab()
        if (_findInPageState.value.query.isBlank()) return
        webViews[tab.id]?.findNext(forward)
    }

    // Reader View
    fun toggleReaderModeForActiveTab() {
        val tab = activeTab()
        if (tab.isHomePage) return
        if (tab.isReaderMode) {
            exitReaderModeForActiveTab()
            return
        }
        closeFindInPage()
        val wv = webViews[tab.id] ?: return
        mainHandler.post {
            runCatching {
                wv.evaluateJavascript(VideoSnifferEngine.READER_EXTRACT_JS) { rawResult ->
                    val article = parseReaderJson(
                        rawResult = rawResult,
                        fallbackTitle = tab.title,
                        pageUrl = tab.url,
                    )
                    if (article == null || article.paragraphs.isEmpty()) {
                        _events.tryEmit(
                            BrowserUiEvent.ShowMessage(
                                appContext.getString(R.string.reader_view_unavailable),
                            ),
                        )
                    } else {
                        readerArticleByTab[tab.id] = article
                        updateTab(tab.id) { it.copy(isReaderMode = true) }
                        if (_activeTabId.value == tab.id) {
                            _activeReaderArticle.value = article
                        }
                    }
                }
            }.onFailure {
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.reader_view_unavailable),
                    ),
                )
            }
        }
    }

    fun exitReaderModeForActiveTab() {
        val tab = activeTab()
        updateTab(tab.id) { it.copy(isReaderMode = false) }
        _activeReaderArticle.value = null
    }

    private fun parseReaderJson(
        rawResult: String?,
        fallbackTitle: String,
        pageUrl: String,
    ): ReaderArticle? {
        if (rawResult.isNullOrBlank() || rawResult == "null") return null
        return runCatching {
            val decoded = when (val parsed = JSONTokener(rawResult).nextValue()) {
                is String -> JSONObject(parsed)
                is JSONObject -> parsed
                else -> JSONObject(rawResult)
            }
            val title = decoded.optString("title", "").trim().ifBlank { fallbackTitle }
            val byline = decoded.optString("byline", "").trim()
            val arr = decoded.optJSONArray("paragraphs") ?: return@runCatching null
            val paragraphs = buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i, "").trim()
                    if (p.isNotEmpty()) add(p)
                }
            }
            if (paragraphs.isEmpty()) return@runCatching null
            ReaderArticle(
                title = title,
                byline = byline,
                siteHost = UrlUtils.extractHost(pageUrl),
                paragraphs = paragraphs,
            )
        }.getOrNull()
    }

    fun openFullscreenVideoInBrowserPlayer() {
        val current = _fullscreenCustomView.value ?: return
        val video = current.playableVideo
            ?: VideoSnifferEngine.selectBestPlayableVideo(
                _tabs.value.firstOrNull { it.id == current.tabId }?.detectedVideos.orEmpty(),
            )
        exitWebViewFullscreen()
        if (video != null) {
            openVideoPlayer(video)
        }
    }

    fun exitWebViewFullscreen() {
        val current = _fullscreenCustomView.value
        _fullscreenCustomView.value = null
        mainHandler.post {
            runCatching { current?.callback?.onCustomViewHidden() }
        }
    }

    fun promptDownloadConfirmation(
        url: String,
        suggestedFileName: String?,
        mimeType: String?,
        referer: String? = currentUrlOrNull(_activeTabId.value),
        knownSizeBytes: Long? = null,
    ) {
        if (AdBlockerEngine.isAdUrl(url)) {
            return
        }
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            _events.tryEmit(
                BrowserUiEvent.ShowMessage(appContext.getString(R.string.download_invalid_url)),
            )
            return
        }

        val resolvedName = suggestedFileName?.takeIf { it.isNotBlank() }
            ?: runCatching { URLUtil.guessFileName(url, null, mimeType) }.getOrNull()
            ?: "download"
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val cachedSize = knownSizeBytes?.takeIf { it > 0L } ?: probedSizes[url]

        mainHandler.post {
            _pendingDownloadConfirm.value = DownloadConfirmPrompt(
                url = url,
                suggestedFileName = resolvedName,
                mimeType = resolvedMime,
                referer = referer,
                sizeBytes = cachedSize,
                isCheckingSize = cachedSize == null,
            )
        }

        if (cachedSize == null) {
            viewModelScope.launch {
                val ua = if (activeTab().isDesktopMode) DESKTOP_USER_AGENT else safeDefaultUserAgent()
                val size = downloadRepository.probeFileSize(url, ua, referer)
                probedSizes[url] = size
                _pendingDownloadConfirm.update { current ->
                    if (current != null && current.url == url) {
                        current.copy(sizeBytes = size, isCheckingSize = false)
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun confirmDownloadPrompt() {
        val prompt = _pendingDownloadConfirm.value ?: return
        _pendingDownloadConfirm.value = null
        requestDownload(
            url = prompt.url,
            suggestedFileName = prompt.suggestedFileName,
            mimeType = prompt.mimeType,
            referer = prompt.referer,
            knownSizeBytes = prompt.sizeBytes ?: -1L,
        )
    }

    fun dismissDownloadPrompt() {
        _pendingDownloadConfirm.value = null
    }

    fun requestDownload(
        url: String,
        suggestedFileName: String?,
        mimeType: String?,
        referer: String? = currentUrlOrNull(_activeTabId.value),
        knownSizeBytes: Long = probedSizes[url] ?: -1L,
    ) {
        if (AdBlockerEngine.isAdUrl(url)) {
            return
        }
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            _events.tryEmit(
                BrowserUiEvent.ShowMessage(appContext.getString(R.string.download_invalid_url)),
            )
            return
        }

        val pending = PendingDownloadRequest(
            url = url,
            suggestedFileName = suggestedFileName,
            mimeType = mimeType,
            referer = referer,
            knownSizeBytes = knownSizeBytes,
        )

        val currentSettings = settings.value
        val needsLegacyPermission = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q &&
            currentSettings.downloadLocationPreset != DownloadLocationPreset.CUSTOM_SAF &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED

        if (needsLegacyPermission) {
            _events.tryEmit(BrowserUiEvent.RequestLegacyStoragePermission(pending))
            return
        }

        val needsNotificationPermission = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            !notificationPermissionPrompted &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED

        if (needsNotificationPermission) {
            notificationPermissionPrompted = true
            _events.tryEmit(BrowserUiEvent.RequestNotificationPermissionThenDownload(pending))
            return
        }

        enqueueDownloadInternal(
            url = pending.url,
            suggestedFileName = pending.suggestedFileName,
            mimeType = pending.mimeType,
            referer = pending.referer,
            knownSizeBytes = pending.knownSizeBytes,
        )
    }

    fun enqueueDownloadInternal(
        url: String,
        suggestedFileName: String?,
        mimeType: String?,
        referer: String? = currentUrlOrNull(_activeTabId.value),
        knownSizeBytes: Long = -1L,
    ) {
        val activeTab = activeTab()
        val ua = if (activeTab.isDesktopMode) DESKTOP_USER_AGENT else safeDefaultUserAgent()
        val item = downloadRepository.enqueueDownload(
            url = url,
            suggestedFileName = suggestedFileName,
            mimeType = mimeType,
            userAgent = ua,
            referer = referer,
            knownSizeBytes = knownSizeBytes,
            settings = settings.value,
            onCompleted = { done ->
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.download_completed_msg, done.fileName),
                    ),
                )
            },
            onFailed = { failed ->
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.download_failed_msg, failed.fileName),
                    ),
                )
            },
        )
        _events.tryEmit(
            BrowserUiEvent.ShowMessage(
                appContext.getString(R.string.download_started_msg, item.fileName),
            ),
        )
    }

    private fun currentUrlOrNull(tabId: String): String? {
        return _tabs.value.firstOrNull { it.id == tabId }
            ?.url
            ?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
    }

    private fun safeDefaultUserAgent(): String {
        return runCatching { WebSettings.getDefaultUserAgent(appContext) }
            .getOrDefault(DESKTOP_USER_AGENT)
    }

    fun pauseDownload(item: DownloadItem) {
        downloadRepository.pauseDownload(item.id)
    }

    fun resumeDownload(item: DownloadItem) {
        val ua = safeDefaultUserAgent()
        downloadRepository.resumeDownload(
            item = item,
            userAgent = ua,
            settings = settings.value,
            onCompleted = { done ->
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.download_completed_msg, done.fileName),
                    ),
                )
            },
            onFailed = { failed ->
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.download_failed_msg, failed.fileName),
                    ),
                )
            },
        )
    }

    fun retryDownload(item: DownloadItem) {
        val ua = safeDefaultUserAgent()
        downloadRepository.retryDownload(
            item = item,
            userAgent = ua,
            settings = settings.value,
            onCompleted = { done ->
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.download_completed_msg, done.fileName),
                    ),
                )
            },
            onFailed = { failed ->
                _events.tryEmit(
                    BrowserUiEvent.ShowMessage(
                        appContext.getString(R.string.download_failed_msg, failed.fileName),
                    ),
                )
            },
        )
    }

    fun deleteDownload(item: DownloadItem) {
        downloadRepository.deleteDownload(item)
    }

    // Settings actions
    fun setThemeMode(mode: ThemeMode) = settingsRepository.setThemeMode(mode)

    fun setLanguage(language: AppLanguage) {
        if (settings.value.language != language) {
            settingsRepository.setLanguage(language)
            _events.tryEmit(BrowserUiEvent.RecreateForLanguage)
        }
    }

    fun setAdBlockerEnabled(enabled: Boolean) {
        settingsRepository.setAdBlockerEnabled(enabled)
        if (!activeTab().isHomePage) {
            refreshOrStopActiveTab()
        }
    }

    fun setVideoDownloaderEnabled(enabled: Boolean) {
        settingsRepository.setVideoDownloaderEnabled(enabled)
        if (!enabled) {
            _showVideosSheet.value = false
            _playingVideoPrompt.value = null
            _tabs.update { list -> list.map { it.copy(detectedVideos = emptyList()) } }
        } else if (!activeTab().isHomePage) {
            safeEvaluateJavascript(webViews[activeTab().id], VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS)
        }
    }

    fun setBlockPopups(enabled: Boolean) {
        settingsRepository.setBlockPopups(enabled)
        val allowJsPopup = settings.value.askBeforePopups || !enabled
        webViews.values.forEach { wv ->
            runCatching { wv.settings.javaScriptCanOpenWindowsAutomatically = allowJsPopup }
        }
    }

    fun setAskBeforePopups(enabled: Boolean) {
        settingsRepository.setAskBeforePopups(enabled)
        val allowJsPopup = enabled || !settings.value.blockPopups
        webViews.values.forEach { wv ->
            runCatching { wv.settings.javaScriptCanOpenWindowsAutomatically = allowJsPopup }
        }
    }

    fun setDesktopModeDefault(enabled: Boolean) = settingsRepository.setDesktopModeDefault(enabled)

    fun setSearchEngine(engine: SearchEngine) = settingsRepository.setSearchEngine(engine)

    fun setDownloadLocationPreset(preset: DownloadLocationPreset) =
        settingsRepository.setDownloadLocationPreset(preset)

    fun setCustomDownloadFolder(treeUri: String, displayName: String) =
        settingsRepository.setCustomDownloadFolder(treeUri, displayName)

    fun setCustomDnsEnabled(enabled: Boolean) {
        settingsRepository.setCustomDnsEnabled(enabled)
        downloadRepository.updateDnsSettings(settingsRepository.settings.value)
    }

    fun setDnsPreset(preset: DnsPreset) {
        settingsRepository.setDnsPreset(preset)
        downloadRepository.updateDnsSettings(settingsRepository.settings.value)
    }

    fun setCustomDnsAddress(address: String) {
        settingsRepository.setCustomDnsAddress(address)
        downloadRepository.updateDnsSettings(settingsRepository.settings.value)
        _events.tryEmit(
            BrowserUiEvent.ShowMessage(appContext.getString(R.string.custom_dns_saved_msg)),
        )
    }

    fun toggleAllowlistForCurrentSite() {
        val host = UrlUtils.extractHost(activeTab().url)
        if (host.isNotBlank()) {
            settingsRepository.toggleAllowlistHost(host)
            refreshOrStopActiveTab()
        }
    }

    fun removeAllowlistedHost(host: String) {
        settingsRepository.removeAllowlistedHost(host)
    }

    // Bookmarks, History & Quick Share
    fun toggleBookmarkForActiveTab() {
        val tab = activeTab()
        if (tab.isHomePage) return
        val added = historyBookmarksRepository.toggleBookmark(tab.title, tab.url) ?: return
        val msg = if (added) {
            appContext.getString(R.string.bookmark_added_msg)
        } else {
            appContext.getString(R.string.bookmark_removed_msg)
        }
        _events.tryEmit(BrowserUiEvent.ShowMessage(msg))
    }

    fun removeBookmark(item: BookmarkItem) {
        historyBookmarksRepository.removeBookmark(item.id)
    }

    fun deleteHistoryEntry(entry: HistoryEntry) {
        historyBookmarksRepository.deleteHistoryEntry(entry.id)
    }

    fun clearBrowsingHistory() {
        historyBookmarksRepository.clearHistory()
        _events.tryEmit(
            BrowserUiEvent.ShowMessage(appContext.getString(R.string.history_cleared_msg)),
        )
    }

    fun openUrlFromLibrary(url: String) {
        loadInputInActiveTab(url)
    }

    fun createShareActivePageIntent(): Intent? {
        val tab = activeTab()
        if (tab.isHomePage || !HistoryBookmarksRepository.isTrackableWebUrl(tab.url)) {
            return null
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, tab.title.ifBlank { tab.url })
            putExtra(Intent.EXTRA_TEXT, tab.url)
        }
        return Intent.createChooser(shareIntent, appContext.getString(R.string.share_link)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun clearBrowsingDataAndCache() {
        viewModelScope.launch {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            historyBookmarksRepository.clearHistory()
            webViews.values.forEach { wv ->
                wv.clearCache(true)
                wv.clearFormData()
                wv.clearHistory()
            }
            _events.tryEmit(
                BrowserUiEvent.ShowMessage(
                    appContext.getString(R.string.data_cleared_msg),
                ),
            )
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { current ->
            current.map { tab -> if (tab.id == tabId) transform(tab) else tab }
        }
    }

    private fun destroyWebView(tabId: String, isIncognito: Boolean = false) {
        currentHostByTab.remove(tabId)
        currentTitleByTab.remove(tabId)
        playbackActiveByTab.remove(tabId)
        readerArticleByTab.remove(tabId)
        val incognitoOrigins = incognitoOriginsByTab.remove(tabId)
        webViews.remove(tabId)?.let { wv ->
            wv.stopLoading()
            if (isIncognito) {
                runCatching {
                    wv.clearCache(true)
                    wv.clearFormData()
                    wv.clearHistory()
                    incognitoOrigins?.forEach { origin ->
                        WebStorage.getInstance().deleteOrigin(origin)
                    }
                    CookieManager.getInstance().removeSessionCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeAllViews()
            wv.destroy()
        }
    }

    override fun onCleared() {
        settingsRepository.flushStats()
        _tabs.value.forEach { destroyWebView(it.id, isIncognito = it.isIncognito) }
        webViews.keys.toList().forEach { destroyWebView(it) }
        super.onCleared()
    }

    companion object {
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
