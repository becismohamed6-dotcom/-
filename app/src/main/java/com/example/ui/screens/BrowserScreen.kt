package com.example.ui.screens

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.AdBlockerEngine
import com.example.data.VideoSnifferEngine
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DetectedVideo
import com.example.model.FindInPageState
import com.example.model.QuickAccessSite
import com.example.model.ReaderArticle
import com.example.model.VideoRescanState
import com.example.util.UrlUtils
import kotlin.math.abs

@Composable
fun BrowserScreen(
    tab: BrowserTab,
    settings: BrowserSettings,
    totalAdsBlocked: Long,
    totalVideosCaptured: Int,
    quickAccessSites: List<QuickAccessSite>,
    bookmarks: List<BookmarkItem>,
    playingVideoPrompt: DetectedVideo?,
    activeWebVideoSpeed: Float,
    activeWebVideoScale: Int,
    videoRescanState: VideoRescanState,
    findInPage: FindInPageState,
    readerArticle: ReaderArticle?,
    webViewProvider: (String) -> WebView,
    onOpenUrl: (String) -> Unit,
    onOpenVideosSheet: () -> Unit,
    onPlayVideoInPlayer: (DetectedVideo) -> Unit,
    onDownloadVideo: (DetectedVideo) -> Unit,
    onSetWebVideoSpeed: (Float) -> Unit,
    onSetWebVideoScale: (Int) -> Unit,
    onRescanVideos: () -> Unit,
    onForceOpenVideoPlayer: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onCloseFindInPage: () -> Unit,
    onExitReaderMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (tab.isHomePage) {
            BrowserStartPage(
                isIncognito = tab.isIncognito,
                settings = settings,
                totalAdsBlocked = totalAdsBlocked,
                totalVideosCaptured = totalVideosCaptured,
                quickAccessSites = quickAccessSites,
                bookmarks = bookmarks,
                onOpenUrl = onOpenUrl,
            )
        } else {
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
                    val targetWebView = webViewProvider(tab.id)
                    val alreadyAttached = container.childCount == 1 && container.getChildAt(0) === targetWebView
                    if (!alreadyAttached) {
                        container.removeAllViews()
                        (targetWebView.parent as? ViewGroup)?.removeView(targetWebView)
                        container.addView(targetWebView)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Compact Find-in-Page Bar
        AnimatedVisibility(
            visible = !tab.isHomePage && !tab.isReaderMode && findInPage.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(12f)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            FindInPageBar(
                state = findInPage,
                onQueryChange = onFindQueryChange,
                onPrev = { onFindNext(false) },
                onNext = { onFindNext(true) },
                onClose = onCloseFindInPage,
            )
        }

        // Distraction-Free Reader View Overlay
        AnimatedVisibility(
            visible = !tab.isHomePage && tab.isReaderMode && readerArticle != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(8f),
        ) {
            readerArticle?.let { article ->
                ReaderModeOverlay(
                    article = article,
                    onExitReader = onExitReaderMode,
                )
            }
        }

        // Conditional Ultra-Compact Floating Video Indicator — visible EXCLUSIVELY while a video is actively playing
        val currentPageHost = remember(tab.url) { UrlUtils.extractHost(tab.url) }
        val safePromptVideo = remember(playingVideoPrompt, currentPageHost) {
            playingVideoPrompt?.takeIf {
                VideoSnifferEngine.isGenuineContentVideoForFloatingPlayer(it, currentPageHost)
            }
        }
        val downloadableVideos = remember(tab.detectedVideos) {
            tab.detectedVideos.filter {
                it.isDownloadable &&
                    !AdBlockerEngine.isAdUrl(it.url) &&
                    !VideoSnifferEngine.isAudioOnlyUrl(it.url, it.mimeType)
            }
        }
        val downloadableCandidate = remember(safePromptVideo, downloadableVideos) {
            safePromptVideo?.takeIf { it.isDownloadable } ?: downloadableVideos.firstOrNull()
        }
        var quickMenuExpanded by remember(tab.id) { mutableStateOf(false) }
        var topStatusPopupExpanded by remember(tab.id) { mutableStateOf(false) }

        LaunchedEffect(safePromptVideo == null, tab.isHomePage) {
            if (safePromptVideo == null || tab.isHomePage) {
                quickMenuExpanded = false
            }
        }
        LaunchedEffect(tab.isHomePage, tab.isReaderMode) {
            if (tab.isHomePage || tab.isReaderMode) {
                topStatusPopupExpanded = false
            }
        }

        // Persistent Top Video Status Indicator & Interactive Detection Popup
        if (!tab.isHomePage && !tab.isReaderMode) {
            val nonAdStreams = remember(tab.detectedVideos) {
                tab.detectedVideos.filterNot {
                    AdBlockerEngine.isAdUrl(it.url) ||
                        VideoSnifferEngine.isAudioOnlyUrl(it.url, it.mimeType)
                }
            }
            val hasActivePlayback = safePromptVideo != null || videoRescanState.lastScanActivePlayingCount > 0
            val hasDetectedVideo = hasActivePlayback ||
                nonAdStreams.isNotEmpty() ||
                videoRescanState.lastScanVideoCount > 0

            if (topStatusPopupExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(9f)
                        .pointerInput(Unit) {
                            detectTapGestures { topStatusPopupExpanded = false }
                        },
                )
            }

            AnimatedVisibility(
                visible = topStatusPopupExpanded,
                enter = scaleIn(initialScale = 0.9f) + fadeIn(),
                exit = scaleOut(targetScale = 0.9f) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(10f)
                    .padding(top = if (findInPage.visible) 114.dp else 56.dp, end = 12.dp),
            ) {
                TopVideoStatusPopup(
                    isActivePlaying = hasActivePlayback,
                    detectedStreamCount = nonAdStreams.size,
                    domVideoCount = videoRescanState.lastScanVideoCount,
                    detectedTitle = safePromptVideo?.title
                        ?: nonAdStreams.firstOrNull()?.title,
                    rescanState = videoRescanState,
                    onRescan = onRescanVideos,
                    onOpenPlayer = {
                        topStatusPopupExpanded = false
                        val best = safePromptVideo ?: VideoSnifferEngine.selectBestPlayableVideo(nonAdStreams)
                        if (best != null) {
                            onPlayVideoInPlayer(best)
                        } else {
                            onForceOpenVideoPlayer()
                        }
                    },
                    onOpenAllStreams = {
                        topStatusPopupExpanded = false
                        onOpenVideosSheet()
                    },
                    onDismiss = { topStatusPopupExpanded = false },
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(10f)
                    .padding(top = if (findInPage.visible) 62.dp else 6.dp, end = 8.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { topStatusPopupExpanded = !topStatusPopupExpanded }
                    .testTag("top_video_status_indicator"),
            ) {
                TopVideoStatusLogoBadge(
                    hasActivePlayback = hasActivePlayback,
                    hasDetectedVideo = hasDetectedVideo,
                    isScanning = videoRescanState.isScanning,
                    streamCount = nonAdStreams.size,
                )
            }
        }

        if (!tab.isHomePage && safePromptVideo != null && quickMenuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(11f)
                    .pointerInput(Unit) {
                        detectTapGestures { quickMenuExpanded = false }
                    },
            )
        }

        AnimatedVisibility(
            visible = !tab.isHomePage && safePromptVideo != null && quickMenuExpanded,
            enter = scaleIn(initialScale = 0.88f) + fadeIn(),
            exit = scaleOut(targetScale = 0.88f) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .zIndex(12f)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 14.dp, bottom = 70.dp),
        ) {
            safePromptVideo?.let { video ->
                CompactVideoQuickActionMenu(
                    video = video,
                    downloadCandidate = if (settings.videoDownloaderEnabled) downloadableCandidate else null,
                    extraStreamCount = downloadableVideos.size,
                    activeSpeed = activeWebVideoSpeed,
                    activeScaleIndex = activeWebVideoScale,
                    onFullscreen = {
                        quickMenuExpanded = false
                        onPlayVideoInPlayer(video)
                    },
                    onDownload = { target ->
                        quickMenuExpanded = false
                        onDownloadVideo(target)
                    },
                    onSelectSpeed = onSetWebVideoSpeed,
                    onSelectScale = onSetWebVideoScale,
                    onOpenAllStreams = {
                        quickMenuExpanded = false
                        onOpenVideosSheet()
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = !tab.isHomePage && safePromptVideo != null,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .zIndex(12f)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 10.dp, bottom = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { quickMenuExpanded = !quickMenuExpanded }
                    .testTag("floating_video_indicator"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0B1220).copy(alpha = 0.90f),
                    border = BorderStroke(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFEF4444), Color(0xFF2563EB)),
                        ),
                    ),
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (quickMenuExpanded) Icons.Rounded.Close else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.floating_video_indicator_cd),
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopVideoStatusLogoBadge(
    hasActivePlayback: Boolean,
    hasDetectedVideo: Boolean,
    isScanning: Boolean,
    streamCount: Int,
) {
    val statusDotColor = when {
        isScanning -> Color(0xFFF59E0B)
        hasActivePlayback -> Color(0xFF10B981)
        hasDetectedVideo -> Color(0xFF38BDF8)
        else -> Color(0xFF64748B)
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0B1220).copy(alpha = 0.88f),
        border = BorderStroke(
            width = 1.4.dp,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFEF4444), Color(0xFF2563EB)),
            ),
        ),
        shadowElevation = 5.dp,
        modifier = Modifier.height(32.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFEF4444), Color(0xFF2563EB)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.top_video_status_cd),
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
            if (streamCount > 0) {
                Text(
                    text = streamCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(statusDotColor),
            )
        }
    }
}

@Composable
private fun TopVideoStatusPopup(
    isActivePlaying: Boolean,
    detectedStreamCount: Int,
    domVideoCount: Int,
    detectedTitle: String?,
    rescanState: VideoRescanState,
    onRescan: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenAllStreams: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hasAnyDetected = isActivePlaying || detectedStreamCount > 0 || domVideoCount > 0
    val statusDotColor = when {
        rescanState.isScanning -> Color(0xFFF59E0B)
        isActivePlaying -> Color(0xFF10B981)
        hasAnyDetected -> Color(0xFF38BDF8)
        else -> Color(0xFF94A3B8)
    }
    val statusHeadline = when {
        rescanState.isScanning -> stringResource(R.string.video_rescanning_label)
        isActivePlaying -> stringResource(R.string.video_status_active_playing)
        detectedStreamCount > 0 -> stringResource(R.string.video_status_detected_count, detectedStreamCount)
        domVideoCount > 0 -> stringResource(R.string.video_status_dom_elements, domVideoCount)
        else -> stringResource(R.string.video_status_none_detected)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.96f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        modifier = Modifier
            .widthIn(min = 244.dp, max = 296.dp)
            .testTag("top_video_status_popup"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFFEF4444), Color(0xFF2563EB)),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.video_status_popup_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                        Text(
                            text = statusHeadline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("top_status_headline_text"),
                        )
                    }
                    if (!detectedTitle.isNullOrBlank()) {
                        Text(
                            text = detectedTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (rescanState.lastScanCompletedAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.video_status_dom_elements,
                                rescanState.lastScanVideoCount,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onRescan,
                    enabled = !rescanState.isScanning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1E78FF),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("top_status_rescan_button"),
                ) {
                    if (rescanState.isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (rescanState.isScanning) R.string.video_rescanning_label else R.string.video_rescan_button,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onOpenPlayer,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("top_status_open_player_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.open_player_action),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (detectedStreamCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenAllStreams)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("top_status_all_streams_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.quick_action_all_streams, detectedStreamCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactVideoQuickActionMenu(
    video: DetectedVideo,
    downloadCandidate: DetectedVideo?,
    extraStreamCount: Int,
    activeSpeed: Float,
    activeScaleIndex: Int,
    onFullscreen: () -> Unit,
    onDownload: (DetectedVideo) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectScale: (Int) -> Unit,
    onOpenAllStreams: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.94f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        modifier = Modifier
            .widthIn(min = 216.dp, max = 264.dp)
            .testTag("floating_video_quick_menu"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Fullscreen Action -> Launches VideoPlayerActivity
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E78FF).copy(alpha = 0.18f))
                    .clickable(onClick = onFullscreen)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("quick_action_fullscreen"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fullscreen,
                    contentDescription = stringResource(R.string.player_fullscreen_mode),
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.player_fullscreen_mode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            // Direct Download Action -> shown only for valid downloadable media
            if (downloadCandidate != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { onDownload(downloadCandidate) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("quick_action_download"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.quick_action_download),
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.quick_action_download),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = downloadCandidate.formatLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.70f),
                        maxLines = 1,
                    )
                }

                if (extraStreamCount > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenAllStreams)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("quick_action_all_streams"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.quick_action_all_streams, extraStreamCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.80f),
                        )
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

            // Compact Playback Speed Controls
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_speed),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("quick_action_speed_row"),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        val selected = abs(activeSpeed - speed) < 0.01f
                        val label = if (speed == 1.0f) "1x" else "${speed}x"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) Color(0xFF1E78FF) else Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.clickable { onSelectSpeed(speed) },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

            // Compact Display Scaling Controls (Fit / Fill / Zoom)
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AspectRatio,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_display_scaling),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("quick_action_scale_row"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val scaleOptions = listOf(
                        0 to stringResource(R.string.player_aspect_fit),
                        1 to stringResource(R.string.player_aspect_fill),
                        2 to stringResource(R.string.player_aspect_zoom),
                    )
                    scaleOptions.forEach { (index, label) ->
                        val selected = activeScaleIndex == index
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) Color(0xFF1E78FF) else Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.clickable { onSelectScale(index) },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserStartPage(
    isIncognito: Boolean,
    settings: BrowserSettings,
    totalAdsBlocked: Long,
    totalVideosCaptured: Int,
    quickAccessSites: List<QuickAccessSite>,
    bookmarks: List<BookmarkItem>,
    onOpenUrl: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (isIncognito) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiary,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.incognito_banner_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.incognito_banner_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        // Hero Banner Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_browser_hero),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x66060B18),
                                        Color(0xDD060B18),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (settings.adBlockerEnabled) {
                                            Color(0xFF10B981).copy(alpha = 0.25f)
                                        } else {
                                            Color.White.copy(alpha = 0.18f)
                                        },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (settings.adBlockerEnabled) {
                                            R.string.adblock_status_active
                                        } else {
                                            R.string.adblock_status_paused
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.start_hero_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.start_hero_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Privacy Shield & Video Stats Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCard(
                    icon = Icons.Rounded.Shield,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    value = totalAdsBlocked.toString(),
                    label = stringResource(R.string.ads_blocked_total),
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    icon = Icons.Rounded.VideoLibrary,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    value = totalVideosCaptured.toString(),
                    label = stringResource(R.string.videos_captured_total),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Saved Bookmarks Speed Dial Shortcuts
        if (bookmarks.isNotEmpty()) {
            item {
                val bookmarkAccents = listOf(0xFF2563EB, 0xFF7C3AED, 0xFF059669, 0xFFDB2777, 0xFFD97706, 0xFF0891B2)
                val topBookmarks = bookmarks.take(6)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bookmark_shortcuts_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )

                    val chunkedBookmarks = topBookmarks.chunked(3)
                    chunkedBookmarks.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { bm ->
                                val host = UrlUtils.extractHost(bm.url)
                                val displayLabel = bm.title.ifBlank { host }.ifBlank { bm.url }
                                val badge = displayLabel.trim().take(2).uppercase()
                                val accentHex = bookmarkAccents[abs(host.hashCode()) % bookmarkAccents.size]
                                QuickAccessTile(
                                    site = QuickAccessSite(
                                        title = displayLabel,
                                        url = bm.url,
                                        accentHex = accentHex,
                                        badgeText = badge,
                                    ),
                                    onClick = { onOpenUrl(bm.url) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("bookmark_shortcut_${bm.id}"),
                                    isBookmark = true,
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Quick Access Speed Dial
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.quick_access_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                val chunked = quickAccessSites.chunked(3)
                chunked.forEach { rowSites ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowSites.forEach { site ->
                            QuickAccessTile(
                                site = site,
                                onClick = { onOpenUrl(site.url) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - rowSites.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickAccessTile(
    site: QuickAccessSite,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isBookmark: Boolean = false,
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("quick_access_${site.title.lowercase()}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color(site.accentHex).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = site.badgeText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(site.accentHex),
                    )
                }
                if (isBookmark) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = Color(site.accentHex),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(14.dp),
                    )
                }
            }
            Text(
                text = site.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FindInPageBar(
    state: FindInPageState,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(18.dp),
            )
            .testTag("find_in_page_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.find_in_page_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            onNext()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_in_page_input"),
                )
            }

            if (state.query.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.find_match_count,
                        state.activeMatch,
                        state.totalMatches,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            IconButton(
                onClick = onPrev,
                enabled = state.totalMatches > 0,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("find_prev_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.find_prev_cd),
                )
            }

            IconButton(
                onClick = onNext,
                enabled = state.totalMatches > 0,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("find_next_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.find_next_cd),
                )
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("find_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                )
            }
        }
    }
}

@Composable
private fun ReaderModeOverlay(
    article: ReaderArticle,
    onExitReader: () -> Unit,
) {
    BackHandler(onBack = onExitReader)
    var fontSizeSp by remember { mutableFloatStateOf(18f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("reader_mode_overlay"),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Article,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.reader_view_badge),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(14f) },
                    modifier = Modifier.testTag("reader_font_decrease"),
                ) {
                    Text(
                        text = "A-",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(
                    onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(28f) },
                    modifier = Modifier.testTag("reader_font_increase"),
                ) {
                    Text(
                        text = "A+",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = onExitReader,
                    modifier = Modifier.testTag("reader_exit_button"),
                ) {
                    Text(stringResource(R.string.reader_view_exit))
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (article.siteHost.isNotBlank()) {
                        Text(
                            text = article.siteHost,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (article.byline.isNotBlank()) {
                        Text(
                            text = article.byline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    )
                }
            }

            items(article.paragraphs) { paragraph ->
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.58f).sp,
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                )
            }
        }
    }
}
