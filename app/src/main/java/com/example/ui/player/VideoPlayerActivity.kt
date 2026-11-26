package com.example.ui.player

import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.AdBlockerEngine
import com.example.data.DownloadManagerRepository
import com.example.data.PlaybackPositionRepository
import com.example.data.SettingsRepository
import com.example.data.VideoSnifferEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SuperBrowserTheme
import com.example.util.LocaleHelper
import com.example.util.UrlUtils
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class VideoPlayerActivity : ComponentActivity() {

    private var isInPipModeState by mutableStateOf(false)
    private var activePlayerRef: ExoPlayer? = null
    private var isTouchLockedRef = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveBars()

        val videoUrl = intent?.getStringExtra(EXTRA_VIDEO_URL).orEmpty()
        val videoTitle = intent?.getStringExtra(EXTRA_VIDEO_TITLE).orEmpty().ifBlank { "Video" }
        val mimeType = intent?.getStringExtra(EXTRA_VIDEO_MIME).orEmpty().ifBlank { "video/mp4" }
        val formatLabel = intent?.getStringExtra(EXTRA_VIDEO_FORMAT).orEmpty().ifBlank { "MP4" }
        val sizeBytes = intent?.getLongExtra(EXTRA_VIDEO_SIZE, -1L) ?: -1L
        val referer = intent?.getStringExtra(EXTRA_REFERER)
        val userAgent = intent?.getStringExtra(EXTRA_USER_AGENT)
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
        val isDownloadableExtra = intent?.getBooleanExtra(EXTRA_IS_DOWNLOADABLE, true) ?: true
        val pageUrlExtra = intent?.getStringExtra(EXTRA_PAGE_URL).orEmpty()

        if (videoUrl.isBlank()) {
            finish()
            return
        }

        val canDownload = isDownloadableExtra &&
            !AdBlockerEngine.isAdUrl(videoUrl) &&
            !VideoSnifferEngine.isRestrictedVideoPlatform(videoUrl) &&
            !VideoSnifferEngine.isRestrictedVideoPlatform(pageUrlExtra) &&
            (videoUrl.startsWith("http://", ignoreCase = true) ||
                videoUrl.startsWith("https://", ignoreCase = true))

        val isBlobStreamMode = videoUrl.startsWith("blob:", ignoreCase = true) && pageUrlExtra.isNotBlank()

        val settingsRepo = SettingsRepository(applicationContext)
        val settings = settingsRepo.settings.value

        setContent {
            SuperBrowserTheme(
                themeMode = settings.themeMode,
                language = settings.language,
            ) {
                if (isBlobStreamMode) {
                    WebStreamPlayerContent(
                        pageUrl = pageUrlExtra,
                        videoTitle = videoTitle,
                        userAgent = userAgent,
                        adBlockerEnabled = settings.adBlockerEnabled,
                        allowlistedHosts = settings.allowlistedHosts,
                        isInPipMode = isInPipModeState,
                        onLockChanged = { locked -> isTouchLockedRef = locked },
                        onToggleRotation = { toggleOrientation() },
                        onEnterPip = { enterPipSafely() },
                        onClose = { finish() },
                    )
                } else {
                    ProVideoPlayerContent(
                        videoUrl = videoUrl,
                        videoTitle = videoTitle,
                        mimeType = mimeType,
                        formatLabel = formatLabel,
                        sizeBytes = sizeBytes,
                        referer = referer,
                        userAgent = userAgent,
                        canDownload = canDownload,
                        isInPipMode = isInPipModeState,
                        onPlayerReady = { player -> activePlayerRef = player },
                        onLockChanged = { locked -> isTouchLockedRef = locked },
                        onToggleRotation = { toggleOrientation() },
                        onEnterPip = { enterPipSafely() },
                        onDownloadVideo = {
                            if (canDownload) {
                                DownloadManagerRepository.getInstance(applicationContext).enqueueDownload(
                                    url = videoUrl,
                                    suggestedFileName = videoTitle,
                                    mimeType = mimeType,
                                    userAgent = userAgent,
                                    referer = referer,
                                    knownSizeBytes = sizeBytes,
                                    settings = settingsRepo.settings.value,
                                )
                                Toast.makeText(
                                    this@VideoPlayerActivity,
                                    getString(R.string.download_started_msg, videoTitle),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    private fun configureImmersiveBars() {
        runCatching {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun toggleOrientation() {
        val currentOrientation = resources.configuration.orientation
        requestedOrientation = if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun enterPipSafely() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val videoSize = activePlayerRef?.videoSize
                val aspect = if (videoSize != null && videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = videoSize.width.toFloat() / videoSize.height.toFloat()
                    // PiP aspect ratio must be between 1:2.39 and 2.39:1
                    val clampedWidth = (ratio.coerceIn(0.45f, 2.2f) * 100).toInt()
                    Rational(clampedWidth, 100)
                } else {
                    Rational(16, 9)
                }
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(aspect)
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            activePlayerRef?.isPlaying == true &&
            !isTouchLockedRef
        ) {
            enterPipSafely()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            configureImmersiveBars()
        }
    }

    override fun onStop() {
        super.onStop()
        if (isInPipModeState && !isFinishing) {
            activePlayerRef?.pause()
        }
    }

    companion object {
        private const val EXTRA_VIDEO_URL = "extra_video_url"
        private const val EXTRA_VIDEO_TITLE = "extra_video_title"
        private const val EXTRA_VIDEO_MIME = "extra_video_mime"
        private const val EXTRA_VIDEO_FORMAT = "extra_video_format"
        private const val EXTRA_VIDEO_SIZE = "extra_video_size"
        private const val EXTRA_REFERER = "extra_referer"
        private const val EXTRA_USER_AGENT = "extra_user_agent"
        private const val EXTRA_IS_DOWNLOADABLE = "extra_is_downloadable"
        private const val EXTRA_PAGE_URL = "extra_page_url"

        fun createIntent(
            context: Context,
            url: String,
            title: String,
            mimeType: String,
            formatLabel: String,
            sizeBytes: Long,
            referer: String?,
            userAgent: String?,
            isDownloadable: Boolean = true,
            pageUrl: String? = null,
        ): Intent {
            return Intent(context, VideoPlayerActivity::class.java).apply {
                putExtra(EXTRA_VIDEO_URL, url)
                putExtra(EXTRA_VIDEO_TITLE, title)
                putExtra(EXTRA_VIDEO_MIME, mimeType)
                putExtra(EXTRA_VIDEO_FORMAT, formatLabel)
                putExtra(EXTRA_VIDEO_SIZE, sizeBytes)
                putExtra(EXTRA_REFERER, referer)
                putExtra(EXTRA_USER_AGENT, userAgent)
                putExtra(EXTRA_IS_DOWNLOADABLE, isDownloadable)
                putExtra(EXTRA_PAGE_URL, pageUrl)
            }
        }
    }
}

@Composable
private fun WebStreamPlayerContent(
    pageUrl: String,
    videoTitle: String,
    userAgent: String,
    adBlockerEnabled: Boolean,
    allowlistedHosts: Set<String>,
    isInPipMode: Boolean,
    onLockChanged: (Boolean) -> Unit,
    onToggleRotation: () -> Unit,
    onEnterPip: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val pageHost = remember(pageUrl) { UrlUtils.extractHost(pageUrl) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(isLocked) {
        onLockChanged(isLocked)
    }

    LaunchedEffect(showUnlockPill) {
        if (showUnlockPill) {
            delay(2500L)
            showUnlockPill = false
        }
    }

    BackHandler(enabled = !isInPipMode) {
        if (isLocked) {
            showUnlockPill = true
        } else {
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                (webViewRef?.parent as? ViewGroup)?.removeView(webViewRef)
                webViewRef?.removeAllViews()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        userAgentString = userAgent
                    }
                    runCatching {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    }
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString() ?: return null
                            if (AdBlockerEngine.shouldBlockRequest(
                                    requestUrl = reqUrl,
                                    pageHost = pageHost,
                                    adBlockerEnabled = adBlockerEnabled,
                                    allowlistedHosts = allowlistedHosts,
                                )
                            ) {
                                return AdBlockerEngine.emptyBlockedResponse()
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (adBlockerEnabled && !AdBlockerEngine.isSiteAllowlisted(pageHost, allowlistedHosts)) {
                                view?.evaluateJavascript(AdBlockerEngine.AD_HIDE_CSS_JS, null)
                            }
                            view?.evaluateJavascript(
                                """
                                (function() {
                                    try {
                                        var v = document.querySelector('video');
                                        if (v) {
                                            v.style.position = 'fixed';
                                            v.style.inset = '0';
                                            v.style.width = '100vw';
                                            v.style.height = '100vh';
                                            v.style.maxWidth = '100vw';
                                            v.style.maxHeight = '100vh';
                                            v.style.zIndex = '2147483647';
                                            v.style.backgroundColor = '#000';
                                            v.style.objectFit = 'contain';
                                            v.controls = true;
                                            if (v.paused) { v.play().catch(function(){}); }
                                        }
                                    } catch (e) {}
                                })();
                                """.trimIndent(),
                                null,
                            )
                        }
                    }
                    loadUrl(pageUrl)
                    webViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isLocked && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { showUnlockPill = !showUnlockPill }
                    },
            )
            if (showUnlockPill) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clickable {
                            isLocked = false
                            showUnlockPill = false
                            controlsVisible = true
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = Color.White,
                        )
                        Text(
                            text = stringResource(R.string.player_unlock_touch),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isInPipMode && !isLocked && controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                        ),
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("player_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.nav_back),
                        tint = Color.White,
                    )
                }
                Text(
                    text = videoTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier.testTag("player_pip_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = stringResource(R.string.player_pip),
                            tint = Color.White,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        isLocked = true
                        showUnlockPill = true
                    },
                    modifier = Modifier.testTag("player_lock_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.player_lock_touch),
                        tint = Color.White,
                    )
                }
                IconButton(
                    onClick = onToggleRotation,
                    modifier = Modifier.testTag("player_rotate_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = stringResource(R.string.player_rotate_screen),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ProVideoPlayerContent(
    videoUrl: String,
    videoTitle: String,
    mimeType: String,
    formatLabel: String,
    sizeBytes: Long,
    referer: String?,
    userAgent: String,
    canDownload: Boolean,
    isInPipMode: Boolean,
    onPlayerReady: (ExoPlayer?) -> Unit,
    onLockChanged: (Boolean) -> Unit,
    onToggleRotation: () -> Unit,
    onEnterPip: () -> Unit,
    onDownloadVideo: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    val positionRepo = remember { PlaybackPositionRepository(context) }
    val savedResumeMs = remember(videoUrl) { positionRepo.getSavedPositionMs(videoUrl) }
    var showResumeBanner by remember(videoUrl) { mutableStateOf(savedResumeMs > 0L) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(savedResumeMs) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isSeekingSlider by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    var selectedSpeed by remember { mutableFloatStateOf(1.0f) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(false) }
    var resizeModeIndex by remember { mutableIntStateOf(0) }
    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        )
    }
    val currentResizeMode = resizeModes[resizeModeIndex % resizeModes.size]
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }

    // Gesture HUD state
    var gestureMode by remember { mutableStateOf(PlayerGestureMode.NONE) }
    var brightnessFraction by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (current in 0f..1f) current else 0.5f)
    }
    var volumeFraction by remember {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        mutableFloatStateOf(current.toFloat() / maxVolume.toFloat())
    }
    var seekTargetMs by remember { mutableLongStateOf(0L) }
    var seekDeltaMs by remember { mutableLongStateOf(0L) }
    var doubleTapFeedbackPlaying by remember { mutableStateOf<Boolean?>(null) }

    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    val exoPlayer = remember(videoUrl) {
        val headers = buildMap {
            runCatching { CookieManager.getInstance().getCookie(videoUrl) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { put("Cookie", it) }
            if (!referer.isNullOrBlank() &&
                (referer.startsWith("http://", ignoreCase = true) ||
                    referer.startsWith("https://", ignoreCase = true))
            ) {
                put("Referer", referer)
            }
        }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val mediaItemBuilder = MediaItem.Builder().setUri(videoUrl)
        if (formatLabel.equals("HLS", ignoreCase = true) ||
            mimeType.contains("mpegurl", ignoreCase = true) ||
            videoUrl.contains(".m3u8", ignoreCase = true)
        ) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(mediaItemBuilder.build())
                if (savedResumeMs > 0L) {
                    seekTo(savedResumeMs)
                }
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(exoPlayer) {
        onPlayerReady(exoPlayer)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    positionRepo.savePosition(
                        videoUrl = videoUrl,
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                } else if (playbackState == Player.STATE_ENDED) {
                    controlsVisible = true
                    if (!isLooping) {
                        positionRepo.clearPosition(videoUrl)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                hasError = true
                isBuffering = false
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onPlayerReady(null)
            positionRepo.savePosition(
                videoUrl = videoUrl,
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                durationMs = exoPlayer.duration.coerceAtLeast(0L),
            )
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, isSeekingSlider) {
        var saveCounter = 0
        while (true) {
            if (!isSeekingSlider && gestureMode != PlayerGestureMode.SEEK) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                if (durationMs > 0L) {
                    seekFraction = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                }
                saveCounter++
                if (saveCounter % 10 == 0 && exoPlayer.isPlaying) {
                    positionRepo.savePosition(videoUrl, currentPosMs, durationMs)
                }
            }
            delay(250L)
        }
    }

    LaunchedEffect(showResumeBanner) {
        if (showResumeBanner) {
            delay(4500L)
            showResumeBanner = false
        }
    }

    // Auto-hide top and bottom player controls during playback after inactivity
    LaunchedEffect(
        controlsVisible,
        interactionTick,
        isPlaying,
        isLocked,
        isSeekingSlider,
        showSpeedMenu,
        gestureMode,
        hasError,
    ) {
        if (controlsVisible &&
            isPlaying &&
            !isLocked &&
            !isSeekingSlider &&
            !showSpeedMenu &&
            !hasError &&
            gestureMode == PlayerGestureMode.NONE
        ) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(doubleTapFeedbackPlaying) {
        if (doubleTapFeedbackPlaying != null) {
            delay(650L)
            doubleTapFeedbackPlaying = null
        }
    }

    LaunchedEffect(showUnlockPill) {
        if (showUnlockPill) {
            delay(2500L)
            showUnlockPill = false
        }
    }

    LaunchedEffect(isLocked) {
        onLockChanged(isLocked)
    }

    BackHandler(enabled = !isInPipMode) {
        if (isLocked) {
            showUnlockPill = true
        } else {
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked, selectedSpeed, isInPipMode) {
                if (isInPipMode) return@pointerInput
                detectTapGestures(
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            if (isLongPressBoosting) {
                                isLongPressBoosting = false
                                runCatching {
                                    exoPlayer.playbackParameters = PlaybackParameters(selectedSpeed)
                                }
                            }
                        }
                    },
                    onLongPress = {
                        if (!isLocked && gestureMode == PlayerGestureMode.NONE) {
                            isLongPressBoosting = true
                            runCatching {
                                exoPlayer.playbackParameters = PlaybackParameters(2.0f)
                            }
                        }
                    },
                    onDoubleTap = {
                        if (!isLocked) {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                                doubleTapFeedbackPlaying = false
                            } else {
                                exoPlayer.play()
                                doubleTapFeedbackPlaying = true
                            }
                        } else {
                            showUnlockPill = true
                        }
                    },
                    onTap = {
                        if (isLocked) {
                            showUnlockPill = !showUnlockPill
                        } else {
                            showSpeedMenu = false
                            controlsVisible = !controlsVisible
                            if (controlsVisible) {
                                interactionTick++
                            }
                        }
                    },
                )
            }
            .pointerInput(isLocked, durationMs, isInPipMode) {
                if (isInPipMode || isLocked) return@pointerInput
                var isLeftHalf = true
                var totalDx = 0f
                var totalDy = 0f
                var startBrightness = brightnessFraction
                var startVolume = volumeFraction
                var startPosMs = 0L

                detectDragGestures(
                    onDragStart = { offset ->
                        if (isLongPressBoosting) return@detectDragGestures
                        isLeftHalf = offset.x < size.width / 2f
                        totalDx = 0f
                        totalDy = 0f
                        gestureMode = PlayerGestureMode.NONE
                        val curAttr = activity?.window?.attributes?.screenBrightness ?: -1f
                        startBrightness = if (curAttr in 0f..1f) curAttr else brightnessFraction
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        startVolume = curVol.toFloat() / maxVolume.toFloat()
                        startPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    },
                    onDrag = { change, dragAmount ->
                        if (isLongPressBoosting) return@detectDragGestures
                        change.consume()
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y

                        if (gestureMode == PlayerGestureMode.NONE) {
                            val threshold = 18f
                            if (abs(totalDx) > threshold || abs(totalDy) > threshold) {
                                gestureMode = when {
                                    abs(totalDx) > abs(totalDy) -> PlayerGestureMode.SEEK
                                    isLeftHalf -> PlayerGestureMode.BRIGHTNESS
                                    else -> PlayerGestureMode.VOLUME
                                }
                            }
                        }

                        when (gestureMode) {
                            PlayerGestureMode.BRIGHTNESS -> {
                                val delta = -totalDy / (size.height.coerceAtLeast(1) * 0.65f)
                                val updated = (startBrightness + delta).coerceIn(0.01f, 1.0f)
                                brightnessFraction = updated
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = updated
                                    win.attributes = lp
                                }
                            }

                            PlayerGestureMode.VOLUME -> {
                                val delta = -totalDy / (size.height.coerceAtLeast(1) * 0.65f)
                                val updated = (startVolume + delta).coerceIn(0f, 1f)
                                volumeFraction = updated
                                val targetStep = (updated * maxVolume).toInt().coerceIn(0, maxVolume)
                                runCatching {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                                }
                            }

                            PlayerGestureMode.SEEK -> {
                                val windowSpanMs = if (durationMs in 1L..90_000L) durationMs else 90_000L
                                val rawDelta = ((totalDx / size.width.coerceAtLeast(1).toFloat()) * windowSpanMs).toLong()
                                val target = if (durationMs > 0L) {
                                    (startPosMs + rawDelta).coerceIn(0L, durationMs)
                                } else {
                                    (startPosMs + rawDelta).coerceAtLeast(0L)
                                }
                                seekTargetMs = target
                                seekDeltaMs = target - startPosMs
                                if (durationMs > 0L) {
                                    seekFraction = (target.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                                }
                            }

                            PlayerGestureMode.NONE -> Unit
                        }
                    },
                    onDragEnd = {
                        if (gestureMode == PlayerGestureMode.SEEK) {
                            exoPlayer.seekTo(seekTargetMs)
                            currentPosMs = seekTargetMs
                        }
                        gestureMode = PlayerGestureMode.NONE
                    },
                    onDragCancel = {
                        gestureMode = PlayerGestureMode.NONE
                    },
                )
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    keepScreenOn = true
                    resizeMode = currentResizeMode
                    playerViewRef = this
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = currentResizeMode
                playerViewRef = view
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering && !hasError) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.player_buffering),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                )
            }
        }

        if (hasError && !isInPipMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
                if (canDownload) {
                    Button(onClick = onDownloadVideo) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.player_download_btn))
                    }
                } else {
                    Button(onClick = onClose) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        }

        if (!isInPipMode) {
            PlayerGestureHudOverlays(
                gestureMode = gestureMode,
                brightnessFraction = brightnessFraction,
                volumeFraction = volumeFraction,
                seekTargetMs = seekTargetMs,
                seekDeltaMs = seekDeltaMs,
                durationMs = durationMs,
                isLongPressBoosting = isLongPressBoosting,
                doubleTapFeedbackPlaying = doubleTapFeedbackPlaying,
                isLocked = isLocked,
                showUnlockPill = showUnlockPill,
                onUnlock = {
                    isLocked = false
                    showUnlockPill = false
                    controlsVisible = true
                },
            )

            AnimatedVisibility(
                visible = showResumeBanner && savedResumeMs > 0L && !isLocked && !hasError,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 112.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Black.copy(alpha = 0.82f),
                    tonalElevation = 4.dp,
                    modifier = Modifier.testTag("player_resume_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.player_resumed_from,
                                formatPlayerDuration(savedResumeMs),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                        TextButton(
                            onClick = {
                                showResumeBanner = false
                                positionRepo.clearPosition(videoUrl)
                                exoPlayer.seekTo(0L)
                                currentPosMs = 0L
                                seekFraction = 0f
                            },
                            modifier = Modifier.testTag("player_start_over_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.player_start_over),
                                color = Color(0xFF3B82F6),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isInPipMode && !isLocked && (controlsVisible || hasError),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.84f),
                            ),
                        ),
                    ),
            ) {
                // Top Player Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            tint = Color.White,
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = videoTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sizeSuffix = if (sizeBytes > 0L) " • ${UrlUtils.formatBytes(sizeBytes)}" else ""
                        Text(
                            text = "${stringResource(R.string.player_title)} • $formatLabel$sizeSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Snapshot Button
                    IconButton(
                        onClick = {
                            captureAndSaveSnapshot(
                                context = context,
                                playerView = playerViewRef,
                                titleHint = videoTitle,
                            )
                        },
                        modifier = Modifier.testTag("player_snapshot_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.player_snapshot),
                            tint = Color.White,
                        )
                    }

                    // Picture-in-Picture Button (API 26+)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier.testTag("player_pip_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.player_pip),
                                tint = Color.White,
                            )
                        }
                    }

                    // Touch Lock Button
                    IconButton(
                        onClick = {
                            isLocked = true
                            controlsVisible = false
                            showUnlockPill = true
                            Toast.makeText(
                                context,
                                context.getString(R.string.player_touch_locked_msg),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        modifier = Modifier.testTag("player_lock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.player_lock_touch),
                            tint = Color.White,
                        )
                    }

                    // Download Video Button — only shown when a genuine, non-ad downloadable URL exists
                    if (canDownload) {
                        Button(
                            onClick = onDownloadVideo,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("player_download_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.download_video),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                // Center Play/Pause + Rewind/Forward 10s
                if (!hasError && !isBuffering) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        IconButton(
                            onClick = {
                                interactionTick++
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = stringResource(R.string.player_rewind_10),
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                interactionTick++
                                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                    exoPlayer.seekTo(0L)
                                    exoPlayer.play()
                                } else if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("player_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.player_pause else R.string.player_play,
                                ),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(36.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                interactionTick++
                                val target = if (durationMs > 0L) {
                                    (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)
                                } else {
                                    exoPlayer.currentPosition + 10_000L
                                }
                                exoPlayer.seekTo(target)
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = stringResource(R.string.player_forward_10),
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                // Bottom Slim Blue Seekbar + Loop + Speed + Mute + Screen Rotation
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    val bufferedFraction = if (durationMs > 0L) {
                        (bufferedPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    SlimBlueSeekBar(
                        progress = seekFraction,
                        bufferedProgress = bufferedFraction,
                        onSeekStart = {
                            isSeekingSlider = true
                            interactionTick++
                        },
                        onSeekChange = { frac ->
                            isSeekingSlider = true
                            seekFraction = frac
                            interactionTick++
                        },
                        onSeekFinish = { frac ->
                            if (durationMs > 0L) {
                                val targetMs = (frac * durationMs).toLong()
                                exoPlayer.seekTo(targetMs)
                                currentPosMs = targetMs
                            }
                            isSeekingSlider = false
                            interactionTick++
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_seek_slider"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val displayPos = if (isSeekingSlider && durationMs > 0L) {
                            (seekFraction * durationMs).toLong()
                        } else {
                            currentPosMs
                        }
                        Text(
                            text = "${formatPlayerDuration(displayPos)} / ${formatPlayerDuration(durationMs)}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            color = Color.White,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    interactionTick++
                                    isLooping = !isLooping
                                    exoPlayer.repeatMode = if (isLooping) {
                                        Player.REPEAT_MODE_ONE
                                    } else {
                                        Player.REPEAT_MODE_OFF
                                    }
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            if (isLooping) R.string.player_loop_on_msg else R.string.player_loop_off_msg,
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                modifier = Modifier.testTag("player_loop_button"),
                            ) {
                                Icon(
                                    imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    contentDescription = stringResource(R.string.player_loop),
                                    tint = if (isLooping) Color(0xFF1E78FF) else Color.White,
                                )
                            }

                            IconButton(
                                onClick = {
                                    interactionTick++
                                    isMuted = !isMuted
                                    exoPlayer.volume = if (isMuted) 0f else 1f
                                },
                                modifier = Modifier.testTag("player_mute_button"),
                            ) {
                                Icon(
                                    imageVector = if (isMuted) {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    },
                                    contentDescription = stringResource(R.string.player_mute),
                                    tint = if (isMuted) Color(0xFF1E78FF) else Color.White,
                                )
                            }

                            IconButton(
                                onClick = {
                                    interactionTick++
                                    resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                                    val modeLabelRes = when (resizeModes[resizeModeIndex]) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> R.string.player_aspect_fill
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> R.string.player_aspect_zoom
                                        else -> R.string.player_aspect_fit
                                    }
                                    Toast.makeText(
                                        context,
                                        context.getString(modeLabelRes),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                modifier = Modifier.testTag("player_aspect_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = stringResource(R.string.player_aspect_ratio),
                                    tint = if (resizeModeIndex != 0) Color(0xFF1E78FF) else Color.White,
                                )
                            }

                            Box {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .clickable {
                                            interactionTick++
                                            showSpeedMenu = true
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("player_speed_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = stringResource(R.string.player_speed),
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "${selectedSpeed}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSpeedMenu,
                                    onDismissRequest = { showSpeedMenu = false },
                                ) {
                                    listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                        DropdownMenuItem(
                                            text = { Text("${speed}x") },
                                            onClick = {
                                                interactionTick++
                                                selectedSpeed = speed
                                                runCatching {
                                                    exoPlayer.playbackParameters = PlaybackParameters(speed)
                                                }
                                                showSpeedMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    interactionTick++
                                    onToggleRotation()
                                },
                                modifier = Modifier.testTag("player_rotate_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ScreenRotation,
                                    contentDescription = stringResource(R.string.player_rotate_screen),
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlimBlueSeekBar(
    progress: Float,
    bufferedProgress: Float,
    onSeekStart: () -> Unit,
    onSeekChange: (Float) -> Unit,
    onSeekFinish: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }

    val displayProgress = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 9.dp else 7.dp,
        label = "slim_thumb_radius",
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .height(36.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        onSeekStart()
                        onSeekChange(frac)
                        onSeekFinish(frac)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                            dragFraction = frac
                            onSeekStart()
                            onSeekChange(frac)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                            dragFraction = frac
                            onSeekChange(frac)
                        },
                        onDragEnd = {
                            isDragging = false
                            onSeekFinish(dragFraction)
                        },
                        onDragCancel = {
                            isDragging = false
                            onSeekFinish(dragFraction)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            ) {
                val trackHeightPx = 3.5.dp.toPx()
                val centerY = size.height / 2f
                val trackTop = centerY - (trackHeightPx / 2f)
                val corner = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

                // Subtle grey background track
                drawRoundRect(
                    color = Color(0xFF94A3B8).copy(alpha = 0.36f),
                    topLeft = Offset(0f, trackTop),
                    size = Size(size.width, trackHeightPx),
                    cornerRadius = corner,
                )

                // Buffered progress indicator
                val bufferedWidth = (bufferedProgress.coerceIn(0f, 1f) * size.width)
                if (bufferedWidth > 0f) {
                    drawRoundRect(
                        color = Color(0xFFCBD5E1).copy(alpha = 0.48f),
                        topLeft = Offset(0f, trackTop),
                        size = Size(bufferedWidth, trackHeightPx),
                        cornerRadius = corner,
                    )
                }

                // Active vibrant blue timeline fill
                val activeWidth = (displayProgress * size.width).coerceIn(0f, size.width)
                if (activeWidth > 0f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFF1E78FF), Color(0xFF00B8D9)),
                            startX = 0f,
                            endX = activeWidth.coerceAtLeast(1f),
                        ),
                        topLeft = Offset(0f, trackTop),
                        size = Size(activeWidth, trackHeightPx),
                        cornerRadius = corner,
                    )
                }

                // Clean circular thumb knob
                val thumbX = activeWidth.coerceIn(0f, size.width)
                val thumbRadius = thumbRadiusDp.toPx()
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius + 1.5.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
                drawCircle(
                    color = Color(0xFF1E78FF),
                    radius = thumbRadius,
                    center = Offset(thumbX, centerY),
                )
            }
        }
    }
}

private fun captureAndSaveSnapshot(
    context: Context,
    playerView: PlayerView?,
    titleHint: String,
) {
    val mainHandler = Handler(Looper.getMainLooper())
    try {
        val surfaceView = playerView?.videoSurfaceView
        if (surfaceView is TextureView) {
            val bmp = surfaceView.bitmap
            if (bmp != null) {
                saveBitmapToPictures(context, bmp, titleHint)
            } else {
                Toast.makeText(context, context.getString(R.string.player_snapshot_failed), Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (surfaceView is SurfaceView &&
            surfaceView.holder.surface.isValid &&
            surfaceView.width > 0 &&
            surfaceView.height > 0
        ) {
            val bitmap = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(
                surfaceView,
                bitmap,
                { copyResult ->
                    if (copyResult == PixelCopy.SUCCESS) {
                        saveBitmapToPictures(context, bitmap, titleHint)
                    } else {
                        mainHandler.post {
                            Toast.makeText(
                                context,
                                context.getString(R.string.player_snapshot_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                mainHandler,
            )
        } else {
            Toast.makeText(context, context.getString(R.string.player_snapshot_failed), Toast.LENGTH_SHORT).show()
        }
    } catch (_: Throwable) {
        Toast.makeText(context, context.getString(R.string.player_snapshot_failed), Toast.LENGTH_SHORT).show()
    }
}

private fun saveBitmapToPictures(
    context: Context,
    bitmap: Bitmap,
    titleHint: String,
) {
    try {
        val safeBase = titleHint.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "frame" }
        val fileName = "${safeBase}_${System.currentTimeMillis()}.jpg"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SuperBrowser")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                    out.flush()
                }
                val doneValues = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, doneValues, null, null)
                Toast.makeText(context, context.getString(R.string.player_snapshot_saved), Toast.LENGTH_SHORT).show()
                return
            }
        }

        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "SuperBrowser")
        dir.mkdirs()
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
            out.flush()
        }
        Toast.makeText(context, context.getString(R.string.player_snapshot_saved), Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
        Toast.makeText(context, context.getString(R.string.player_snapshot_failed), Toast.LENGTH_SHORT).show()
    }
}
