package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.DownloadNotificationHelper
import com.example.data.HistoryBookmarksRepository
import com.example.data.VideoSnifferEngine
import com.example.model.DownloadStatus
import com.example.model.MainDestination
import com.example.ui.BrowserUiEvent
import com.example.ui.BrowserViewModel
import com.example.ui.PendingDownloadRequest
import com.example.ui.components.AdShieldSheet
import com.example.ui.components.BrowserTopBar
import com.example.ui.components.DetectedVideosSheet
import com.example.ui.player.VideoPlayerActivity
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabsScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SuperBrowserTheme
import com.example.util.LocaleHelper
import com.example.util.UrlUtils
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var latestIntentState by mutableStateOf<Intent?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        latestIntentState = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        latestIntentState = intent
        setContent {
            val viewModel: BrowserViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val currentIntent = latestIntentState

            LaunchedEffect(currentIntent) {
                val externalUrl = currentIntent?.dataString
                if (!externalUrl.isNullOrBlank()) {
                    viewModel.loadInputInActiveTab(externalUrl)
                }
                if (currentIntent?.getBooleanExtra(DownloadNotificationHelper.EXTRA_OPEN_DOWNLOADS, false) == true) {
                    viewModel.navigateToDestination(MainDestination.DOWNLOADS)
                }
            }

            SuperBrowserTheme(
                themeMode = settings.themeMode,
                language = settings.language,
            ) {
                SuperBrowserRoot(
                    viewModel = viewModel,
                    onRecreateActivity = { recreate() },
                )
            }
        }
    }
}

@Composable
fun SuperBrowserRoot(
    viewModel: BrowserViewModel,
    onRecreateActivity: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val totalAdsBlocked by viewModel.totalAdsBlocked.collectAsStateWithLifecycle()
    val totalVideosCaptured by viewModel.totalVideosCaptured.collectAsStateWithLifecycle()
    val showVideosSheet by viewModel.showVideosSheet.collectAsStateWithLifecycle()
    val showShieldSheet by viewModel.showShieldSheet.collectAsStateWithLifecycle()
    val fullscreenCustomView by viewModel.fullscreenCustomView.collectAsStateWithLifecycle()
    val playingVideoPrompt by viewModel.playingVideoPrompt.collectAsStateWithLifecycle()
    val activeWebVideoSpeed by viewModel.activeWebVideoSpeed.collectAsStateWithLifecycle()
    val activeWebVideoScale by viewModel.activeWebVideoScale.collectAsStateWithLifecycle()
    val videoRescanState by viewModel.videoRescanState.collectAsStateWithLifecycle()
    val pendingPopupRequest by viewModel.pendingPopupRequest.collectAsStateWithLifecycle()
    val pendingDownloadConfirm by viewModel.pendingDownloadConfirm.collectAsStateWithLifecycle()
    val findInPageState by viewModel.findInPageState.collectAsStateWithLifecycle()
    val activeReaderArticle by viewModel.activeReaderArticle.collectAsStateWithLifecycle()
    val dnsTestStatus by viewModel.dnsTestStatus.collectAsStateWithLifecycle()

    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val isActiveBookmarked = remember(activeTab.url, activeTab.isHomePage, bookmarks) {
        if (activeTab.isHomePage) {
            false
        } else {
            val normalized = HistoryBookmarksRepository.normalizeUrl(activeTab.url)
            normalized != null && bookmarks.any {
                HistoryBookmarksRepository.normalizeUrl(it.url) == normalized
            }
        }
    }
    val activeDownloadsCount = downloads.count {
        it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
    }

    var pendingLegacyDownload by remember { mutableStateOf<PendingDownloadRequest?>(null) }
    var pendingNotificationDownload by remember { mutableStateOf<PendingDownloadRequest?>(null) }

    val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val pending = pendingLegacyDownload
        pendingLegacyDownload = null
        if (pending != null) {
            viewModel.enqueueDownloadInternal(
                url = pending.url,
                suggestedFileName = pending.suggestedFileName,
                mimeType = pending.mimeType,
                referer = pending.referer,
                knownSizeBytes = pending.knownSizeBytes,
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val pending = pendingNotificationDownload
        pendingNotificationDownload = null
        if (pending != null) {
            viewModel.enqueueDownloadInternal(
                url = pending.url,
                suggestedFileName = pending.suggestedFileName,
                mimeType = pending.mimeType,
                referer = pending.referer,
                knownSizeBytes = pending.knownSizeBytes,
            )
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val displayName = DocumentFile.fromTreeUri(context, treeUri)?.name
                ?: treeUri.lastPathSegment
                ?: "Custom"
            viewModel.setCustomDownloadFolder(treeUri.toString(), displayName)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BrowserUiEvent.ShowMessage -> {
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(event.text)
                    }
                }
                is BrowserUiEvent.RequestLegacyStoragePermission -> {
                    pendingLegacyDownload = event.pending
                }
                is BrowserUiEvent.RequestNotificationPermissionThenDownload -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pendingNotificationDownload = event.pending
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.enqueueDownloadInternal(
                            url = event.pending.url,
                            suggestedFileName = event.pending.suggestedFileName,
                            mimeType = event.pending.mimeType,
                            referer = event.pending.referer,
                            knownSizeBytes = event.pending.knownSizeBytes,
                        )
                    }
                }
                is BrowserUiEvent.LaunchVideoPlayer -> {
                    val intent = VideoPlayerActivity.createIntent(
                        context = context,
                        url = event.video.url,
                        title = event.video.title,
                        mimeType = event.video.mimeType,
                        formatLabel = event.video.formatLabel,
                        sizeBytes = event.video.sizeBytes,
                        referer = event.referer,
                        userAgent = event.userAgent,
                        isDownloadable = event.video.isDownloadable,
                        pageUrl = event.video.pageUrl,
                        isLive = event.video.isLive,
                        initialSpeed = event.initialSpeed,
                        initialResizeMode = event.initialResizeMode,
                        originHeader = event.originHeader,
                        qualityVariants = event.video.qualityVariants,
                    )
                    context.startActivity(intent)
                }
                BrowserUiEvent.RecreateForLanguage -> {
                    onRecreateActivity()
                }
            }
        }
    }

    BackHandler(
        enabled = fullscreenCustomView != null ||
            pendingDownloadConfirm != null ||
            pendingPopupRequest != null ||
            findInPageState.visible ||
            activeTab.isReaderMode ||
            destination != MainDestination.BROWSER ||
            !activeTab.isHomePage ||
            activeTab.canGoBack,
    ) {
        viewModel.navigateBackInApp()
    }

    fullscreenCustomView?.let { customState ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { container ->
                    val target = customState.view
                    if (container.childCount != 1 || container.getChildAt(0) !== target) {
                        container.removeAllViews()
                        (target.parent as? ViewGroup)?.removeView(target)
                        container.addView(target)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (customState.playableVideo != null) {
                        Button(
                            onClick = { viewModel.openFullscreenVideoInBrowserPlayer() },
                            modifier = Modifier.testTag("watch_in_browser_player_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircle,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.watch_in_browser_player))
                        }
                    }
                    IconButton(
                        onClick = { viewModel.exitWebViewFullscreen() },
                        modifier = Modifier.testTag("exit_webview_fullscreen_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.exit_fullscreen),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (destination == MainDestination.BROWSER) {
                BrowserTopBar(
                    tab = activeTab,
                    settings = settings,
                    tabCount = tabs.size,
                    activeDownloadsCount = activeDownloadsCount,
                    isBookmarked = isActiveBookmarked,
                    onSubmitUrl = { input -> viewModel.loadInputInActiveTab(input) },
                    onRefreshOrStop = { viewModel.refreshOrStopActiveTab() },
                    onOpenShield = { viewModel.setShowShieldSheet(true) },
                    onOpenTabs = { viewModel.navigateToDestination(MainDestination.TABS) },
                    onBack = { viewModel.goBackInActiveTab() },
                    onForward = { viewModel.goForwardInActiveTab() },
                    onHome = { viewModel.goHomeInActiveTab() },
                    onToggleBookmark = { viewModel.toggleBookmarkForActiveTab() },
                    onShareLink = {
                        viewModel.createShareActivePageIntent()?.let { shareIntent ->
                            runCatching { context.startActivity(shareIntent) }
                        }
                    },
                    onToggleDesktopMode = { viewModel.toggleDesktopModeForActiveTab() },
                    onFindInPage = { viewModel.openFindInPage() },
                    onToggleReaderMode = { viewModel.toggleReaderModeForActiveTab() },
                    onToggleMuteAudio = { viewModel.toggleMuteAudioForActiveTab() },
                    onReloadWithoutCache = { viewModel.reloadWithoutCacheActiveTab() },
                    onForceOpenVideoPlayer = { viewModel.forceOpenCurrentPageInVideoPlayer() },
                    onNewIncognitoTab = { viewModel.openNewIncognitoTab() },
                    onOpenBookmarks = { viewModel.navigateToDestination(MainDestination.BOOKMARKS) },
                    onOpenHistory = { viewModel.navigateToDestination(MainDestination.HISTORY) },
                    onOpenDownloads = { viewModel.navigateToDestination(MainDestination.DOWNLOADS) },
                    onOpenSettings = { viewModel.navigateToDestination(MainDestination.SETTINGS) },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            AnimatedContent(
                targetState = destination,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "main_destination",
            ) { screen ->
                when (screen) {
                    MainDestination.BROWSER -> {
                        BrowserScreen(
                            tab = activeTab,
                            settings = settings,
                            totalAdsBlocked = totalAdsBlocked,
                            totalVideosCaptured = totalVideosCaptured,
                            quickAccessSites = viewModel.quickAccessSites,
                            bookmarks = bookmarks,
                            playingVideoPrompt = playingVideoPrompt,
                            activeWebVideoSpeed = activeWebVideoSpeed,
                            activeWebVideoScale = activeWebVideoScale,
                            videoRescanState = videoRescanState,
                            findInPage = findInPageState,
                            readerArticle = activeReaderArticle,
                            webViewProvider = { id -> viewModel.getOrCreateWebView(id) },
                            onOpenUrl = { url -> viewModel.loadInputInActiveTab(url) },
                            onOpenVideosSheet = { viewModel.setShowVideosSheet(true) },
                            onPlayVideoInPlayer = { video -> viewModel.openPlayingVideoInFullscreenPlayer(video) },
                            onDownloadVideo = { video -> viewModel.downloadVideoFromQuickAction(video) },
                            onSetWebVideoSpeed = { speed -> viewModel.setActiveWebVideoSpeed(speed) },
                            onSetWebVideoScale = { scale -> viewModel.setActiveWebVideoScale(scale) },
                            onRescanVideos = { viewModel.rescanActiveWebViewForVideos() },
                            onForceOpenVideoPlayer = { viewModel.forceOpenCurrentPageInVideoPlayer() },
                            onFindQueryChange = { query -> viewModel.updateFindQuery(query) },
                            onFindNext = { forward -> viewModel.findNextMatch(forward) },
                            onCloseFindInPage = { viewModel.closeFindInPage() },
                            onExitReaderMode = { viewModel.exitReaderModeForActiveTab() },
                        )
                    }

                    MainDestination.TABS -> {
                        TabsScreen(
                            tabs = tabs,
                            activeTabId = activeTabId,
                            onSelectTab = { id -> viewModel.selectTab(id) },
                            onCloseTab = { id -> viewModel.closeTab(id) },
                            onNewTab = { viewModel.openNewTab() },
                            onNewIncognitoTab = { viewModel.openNewIncognitoTab() },
                            onCloseAllTabs = { viewModel.closeAllTabs() },
                            onBack = { viewModel.navigateToDestination(MainDestination.BROWSER) },
                        )
                    }

                    MainDestination.BOOKMARKS -> {
                        BookmarksScreen(
                            bookmarks = bookmarks,
                            onOpenBookmark = { item -> viewModel.openUrlFromLibrary(item.url) },
                            onDeleteBookmark = { item -> viewModel.removeBookmark(item) },
                            onBack = { viewModel.navigateToDestination(MainDestination.BROWSER) },
                        )
                    }

                    MainDestination.HISTORY -> {
                        HistoryScreen(
                            history = history,
                            onOpenHistoryEntry = { entry -> viewModel.openUrlFromLibrary(entry.url) },
                            onDeleteHistoryEntry = { entry -> viewModel.deleteHistoryEntry(entry) },
                            onClearHistory = { viewModel.clearBrowsingHistory() },
                            onBack = { viewModel.navigateToDestination(MainDestination.BROWSER) },
                        )
                    }

                    MainDestination.DOWNLOADS -> {
                        DownloadsScreen(
                            downloads = downloads,
                            currentSavePath = viewModel.downloadRepository.resolveDestinationDisplay(settings),
                            onOpenSettingsForPath = { viewModel.navigateToDestination(MainDestination.SETTINGS) },
                            onOpenFile = { item -> viewModel.downloadRepository.openFileIntent(item) },
                            onShareFile = { item -> viewModel.downloadRepository.shareFileIntent(item) },
                            onPlayInPlayer = { item -> viewModel.openDownloadedVideoInPlayer(item) },
                            onPauseDownload = { item -> viewModel.pauseDownload(item) },
                            onResumeDownload = { item -> viewModel.resumeDownload(item) },
                            onRetryDownload = { item -> viewModel.retryDownload(item) },
                            onDeleteDownload = { item -> viewModel.deleteDownload(item) },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            onBack = { viewModel.navigateToDestination(MainDestination.BROWSER) },
                        )
                    }

                    MainDestination.SETTINGS -> {
                        SettingsScreen(
                            settings = settings,
                            dnsTestStatus = dnsTestStatus,
                            onSelectTheme = { mode -> viewModel.setThemeMode(mode) },
                            onSelectLanguage = { lang -> viewModel.setLanguage(lang) },
                            onToggleAdBlocker = { enabled -> viewModel.setAdBlockerEnabled(enabled) },
                            onToggleVideoDownloader = { enabled -> viewModel.setVideoDownloaderEnabled(enabled) },
                            onToggleBlockPopups = { enabled -> viewModel.setBlockPopups(enabled) },
                            onToggleAskBeforePopups = { enabled -> viewModel.setAskBeforePopups(enabled) },
                            onToggleDesktopDefault = { enabled -> viewModel.setDesktopModeDefault(enabled) },
                            onSelectSearchEngine = { engine -> viewModel.setSearchEngine(engine) },
                            onSelectDownloadPreset = { preset -> viewModel.setDownloadLocationPreset(preset) },
                            onPickCustomFolder = { folderPickerLauncher.launch(null) },
                            onToggleCustomDns = { enabled -> viewModel.setCustomDnsEnabled(enabled) },
                            onSelectDnsPreset = { preset -> viewModel.setDnsPreset(preset) },
                            onSaveCustomDnsAddress = { address -> viewModel.setCustomDnsAddress(address) },
                            onTestCustomDns = { viewModel.testCustomDns() },
                            onRemoveAllowlistedHost = { host -> viewModel.removeAllowlistedHost(host) },
                            onClearBrowsingData = { viewModel.clearBrowsingDataAndCache() },
                            onBack = { viewModel.navigateToDestination(MainDestination.BROWSER) },
                        )
                    }
                }
            }
        }
    }

    if (showShieldSheet) {
        AdShieldSheet(
            tab = activeTab,
            settings = settings,
            totalAdsBlocked = totalAdsBlocked,
            onToggleGlobalAdBlocker = { enabled -> viewModel.setAdBlockerEnabled(enabled) },
            onToggleAllowlistCurrentSite = { viewModel.toggleAllowlistForCurrentSite() },
            onDismiss = { viewModel.setShowShieldSheet(false) },
        )
    }

    if (showVideosSheet && settings.videoDownloaderEnabled) {
        DetectedVideosSheet(
            videos = activeTab.detectedVideos,
            isRestrictedSite = VideoSnifferEngine.isRestrictedVideoPlatform(activeTab.url),
            onPlayInPlayer = { video -> viewModel.openVideoPlayer(video) },
            onDownloadVideo = { video ->
                viewModel.setShowVideosSheet(false)
                if (video.isDownloadable && !com.example.data.AdBlockerEngine.isAdUrl(video.url)) {
                    viewModel.requestDownload(
                        url = video.url,
                        suggestedFileName = video.title,
                        mimeType = video.mimeType,
                        knownSizeBytes = video.sizeBytes,
                    )
                }
            },
            onForceOpenPagePlayer = {
                viewModel.setShowVideosSheet(false)
                viewModel.forceOpenCurrentPageInVideoPlayer()
            },
            onDismiss = { viewModel.setShowVideosSheet(false) },
        )
    }

    pendingDownloadConfirm?.let { prompt ->
        val sizeDisplay = when {
            prompt.isCheckingSize -> stringResource(R.string.download_size_checking)
            (prompt.sizeBytes ?: -1L) > 0L -> UrlUtils.formatBytes(prompt.sizeBytes!!)
            else -> stringResource(R.string.download_size_unknown)
        }
        val folderDisplay = viewModel.downloadRepository.resolveDestinationDisplay(settings)
        AlertDialog(
            onDismissRequest = { viewModel.dismissDownloadPrompt() },
            title = { Text(stringResource(R.string.download_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = prompt.suggestedFileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.download_confirm_size_label, sizeDisplay),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.download_confirm_folder_label, folderDisplay),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = prompt.url,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDownloadPrompt() },
                    modifier = Modifier.testTag("download_confirm_start_button"),
                ) {
                    Text(stringResource(R.string.download_video))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.dismissDownloadPrompt() },
                    modifier = Modifier.testTag("download_confirm_cancel_button"),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    pendingPopupRequest?.let { popup ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissPendingPopup() },
            title = { Text(stringResource(R.string.popup_confirm_title)) },
            text = {
                Text(
                    text = stringResource(R.string.popup_confirm_body, popup.targetUrl),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                    ),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingPopup() },
                    modifier = Modifier.testTag("popup_confirm_open_button"),
                ) {
                    Text(stringResource(R.string.popup_open_action))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.dismissPendingPopup() },
                    modifier = Modifier.testTag("popup_confirm_cancel_button"),
                ) {
                    Text(stringResource(R.string.popup_cancel_action))
                }
            },
        )
    }

    if (pendingLegacyDownload != null) {
        AlertDialog(
            onDismissRequest = { pendingLegacyDownload = null },
            title = { Text(stringResource(R.string.storage_permission_title)) },
            text = { Text(stringResource(R.string.storage_permission_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    },
                ) {
                    Text(stringResource(R.string.grant_permission))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val pending = pendingLegacyDownload
                        pendingLegacyDownload = null
                        if (pending != null) {
                            viewModel.enqueueDownloadInternal(
                                url = pending.url,
                                suggestedFileName = pending.suggestedFileName,
                                mimeType = pending.mimeType,
                                referer = pending.referer,
                                knownSizeBytes = pending.knownSizeBytes,
                            )
                        }
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
