package com.example.ui.player

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.AdBlockerEngine
import com.example.data.CustomDnsResolver
import com.example.data.DownloadManagerRepository
import com.example.data.HlsDownloadProtection
import com.example.data.HlsPlaylistParser
import com.example.data.PlaybackPositionRepository
import com.example.data.SettingsRepository
import com.example.data.VideoSnifferEngine
import com.example.model.DownloadStatus
import com.example.model.VideoQualityVariant
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SuperBrowserTheme
import com.example.util.LocaleHelper
import com.example.util.UrlUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import kotlin.math.abs

class VideoPlayerActivity : ComponentActivity() {

    private var isInPipModeState by mutableStateOf(false)
    private var isFullscreenModeState by mutableStateOf(true)
    private var activePlayerRef: ExoPlayer? = null
    private var isTouchLockedRef = false
    private lateinit var settingsRepo: SettingsRepository

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        settingsRepo = SettingsRepository(applicationContext)
        val settings = settingsRepo.settings.value
        CustomDnsResolver.updateSettings(settings)

        isFullscreenModeState = settings.playerFullscreenPreferred
        configureDisplayCutoutAndBars(fullscreen = isFullscreenModeState)

        val videoUrl = intent?.getStringExtra(EXTRA_VIDEO_URL).orEmpty()
        val videoTitle = intent?.getStringExtra(EXTRA_VIDEO_TITLE).orEmpty().ifBlank { "Video" }
        val mimeType = intent?.getStringExtra(EXTRA_VIDEO_MIME).orEmpty().ifBlank { "video/mp4" }
        val formatLabel = intent?.getStringExtra(EXTRA_VIDEO_FORMAT).orEmpty().ifBlank { "MP4" }
        val sizeBytes = intent?.getLongExtra(EXTRA_VIDEO_SIZE, -1L) ?: -1L
        val referer = intent?.getStringExtra(EXTRA_REFERER)
        val originHeader = intent?.getStringExtra(EXTRA_ORIGIN)
        val userAgent = intent?.getStringExtra(EXTRA_USER_AGENT)
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
        val isDownloadableExtra = intent?.getBooleanExtra(EXTRA_IS_DOWNLOADABLE, true) ?: true
        val pageUrlExtra = intent?.getStringExtra(EXTRA_PAGE_URL).orEmpty()
        val isLiveExtra = intent?.getBooleanExtra(EXTRA_IS_LIVE, false) ?: false
        val rawSpeedExtra = intent?.getFloatExtra(EXTRA_INITIAL_SPEED, -1f) ?: -1f
        val initialSpeedExtra = if (rawSpeedExtra > 0f) {
            rawSpeedExtra.coerceIn(0.25f, 4.0f)
        } else {
            settings.playerPlaybackSpeed.coerceIn(0.5f, 2.0f)
        }
        val rawResizeModeExtra = intent?.getIntExtra(EXTRA_INITIAL_RESIZE_MODE, -1) ?: -1
        val initialResizeModeExtra = if (rawResizeModeExtra >= 0) {
            rawResizeModeExtra.coerceIn(0, 2)
        } else {
            settings.playerAspectRatioIndex.coerceIn(0, 2)
        }
        val initialVariants = deserializeVariants(intent?.getStringExtra(EXTRA_QUALITY_VARIANTS))

        if (videoUrl.isBlank()) {
            finish()
            return
        }

        val isBlobStreamMode = videoUrl.startsWith("blob:", ignoreCase = true) && pageUrlExtra.isNotBlank()

        setContent {
            var useWebFallback by remember(videoUrl) { mutableStateOf(isBlobStreamMode) }

            SuperBrowserTheme(
                themeMode = settings.themeMode,
                language = settings.language,
            ) {
                if (useWebFallback && pageUrlExtra.isNotBlank()) {
                    WebStreamPlayerContent(
                        pageUrl = pageUrlExtra,
                        videoTitle = videoTitle,
                        userAgent = userAgent,
                        adBlockerEnabled = settings.adBlockerEnabled,
                        allowlistedHosts = settings.allowlistedHosts,
                        initialResizeModeIndex = initialResizeModeExtra,
                        onPersistResizeMode = { idx -> settingsRepo.setPlayerAspectRatioIndex(idx) },
                        isInPipMode = isInPipModeState,
                        isFullscreenMode = isFullscreenModeState,
                        onSetFullscreenMode = { targetFullscreen ->
                            setFullscreenMode(targetFullscreen, updateOrientation = true)
                        },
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
                        originHeader = originHeader,
                        userAgent = userAgent,
                        pageUrl = pageUrlExtra,
                        isLiveInitial = isLiveExtra,
                        initialSpeed = initialSpeedExtra,
                        initialResizeModeIndex = initialResizeModeExtra,
                        initialQualityVariants = initialVariants,
                        allowDownloadCheck = isDownloadableExtra,
                        settingsRepo = settingsRepo,
                        isInPipMode = isInPipModeState,
                        isFullscreenMode = isFullscreenModeState,
                        onSetFullscreenMode = { targetFullscreen ->
                            setFullscreenMode(targetFullscreen, updateOrientation = true)
                        },
                        onPlayerReady = { player -> activePlayerRef = player },
                        onLockChanged = { locked -> isTouchLockedRef = locked },
                        onToggleRotation = { toggleOrientation() },
                        onEnterPip = { enterPipSafely() },
                        onFallbackToWebPlayer = {
                            if (pageUrlExtra.isNotBlank()) {
                                useWebFallback = true
                            }
                        },
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    private fun configureDisplayCutoutAndBars(fullscreen: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode = if (fullscreen) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
                window.attributes = lp
            }
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    private fun setFullscreenMode(fullscreen: Boolean, updateOrientation: Boolean) {
        isFullscreenModeState = fullscreen
        settingsRepo.setPlayerFullscreenPreferred(fullscreen)
        configureDisplayCutoutAndBars(fullscreen = fullscreen)
        if (updateOrientation) {
            requestedOrientation = if (fullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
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
            configureDisplayCutoutAndBars(fullscreen = isFullscreenModeState)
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
        private const val EXTRA_ORIGIN = "extra_origin"
        private const val EXTRA_USER_AGENT = "extra_user_agent"
        private const val EXTRA_IS_DOWNLOADABLE = "extra_is_downloadable"
        private const val EXTRA_PAGE_URL = "extra_page_url"
        private const val EXTRA_IS_LIVE = "extra_is_live"
        private const val EXTRA_INITIAL_SPEED = "extra_initial_speed"
        private const val EXTRA_INITIAL_RESIZE_MODE = "extra_initial_resize_mode"
        private const val EXTRA_QUALITY_VARIANTS = "extra_quality_variants"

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
            isLive: Boolean = false,
            initialSpeed: Float = -1f,
            initialResizeMode: Int = -1,
            originHeader: String? = null,
            qualityVariants: List<VideoQualityVariant> = emptyList(),
        ): Intent {
            return Intent(context, VideoPlayerActivity::class.java).apply {
                putExtra(EXTRA_VIDEO_URL, url)
                putExtra(EXTRA_VIDEO_TITLE, title)
                putExtra(EXTRA_VIDEO_MIME, mimeType)
                putExtra(EXTRA_VIDEO_FORMAT, formatLabel)
                putExtra(EXTRA_VIDEO_SIZE, sizeBytes)
                putExtra(EXTRA_REFERER, referer)
                putExtra(EXTRA_ORIGIN, originHeader)
                putExtra(EXTRA_USER_AGENT, userAgent)
                putExtra(EXTRA_IS_DOWNLOADABLE, isDownloadable)
                putExtra(EXTRA_PAGE_URL, pageUrl)
                putExtra(EXTRA_IS_LIVE, isLive)
                putExtra(EXTRA_INITIAL_SPEED, initialSpeed)
                putExtra(EXTRA_INITIAL_RESIZE_MODE, initialResizeMode)
                if (qualityVariants.isNotEmpty()) {
                    putExtra(EXTRA_QUALITY_VARIANTS, serializeVariants(qualityVariants))
                }
            }
        }

        private fun serializeVariants(variants: List<VideoQualityVariant>): String {
            return runCatching {
                val array = JSONArray()
                variants.forEach { variant ->
                    array.put(
                        JSONObject().apply {
                            put("label", variant.label)
                            put("url", variant.url)
                            put("resolutionHeight", variant.resolutionHeight)
                            put("bandwidthBps", variant.bandwidthBps)
                            put("isAutoMaster", variant.isAutoMaster)
                        },
                    )
                }
                array.toString()
            }.getOrDefault("[]")
        }

        private fun deserializeVariants(raw: String?): List<VideoQualityVariant> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val url = obj.optString("url")
                        if (url.isNotBlank()) {
                            add(
                                VideoQualityVariant(
                                    label = obj.optString("label", "Auto"),
                                    url = url,
                                    resolutionHeight = obj.optInt("resolutionHeight", 0),
                                    bandwidthBps = obj.optLong("bandwidthBps", 0L),
                                    isAutoMaster = obj.optBoolean("isAutoMaster", false),
                                ),
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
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
    initialResizeModeIndex: Int = 0,
    onPersistResizeMode: (Int) -> Unit = {},
    isInPipMode: Boolean,
    isFullscreenMode: Boolean,
    onSetFullscreenMode: (Boolean) -> Unit,
    onLockChanged: (Boolean) -> Unit,
    onToggleRotation: () -> Unit,
    onEnterPip: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val pageHost = remember(pageUrl) { UrlUtils.extractHost(pageUrl) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showQuickSettingsMenu by remember { mutableStateOf(false) }
    var resizeModeIndex by remember(pageUrl, initialResizeModeIndex) { mutableIntStateOf(initialResizeModeIndex.coerceIn(0, 2)) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(resizeModeIndex, webViewRef) {
        webViewRef?.evaluateJavascript(VideoSnifferEngine.buildSetDisplayScaleJs(resizeModeIndex), null)
    }

    val framePaddingH by animateDpAsState(
        targetValue = if (isFullscreenMode || isInPipMode) 0.dp else 12.dp,
        label = "web_player_pad_h",
    )
    val framePaddingV by animateDpAsState(
        targetValue = if (isFullscreenMode || isInPipMode) 0.dp else 14.dp,
        label = "web_player_pad_v",
    )
    val frameRadius by animateDpAsState(
        targetValue = if (isFullscreenMode || isInPipMode) 0.dp else 20.dp,
        label = "web_player_corner",
    )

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
        when {
            showQuickSettingsMenu -> showQuickSettingsMenu = false
            isLocked -> showUnlockPill = true
            else -> onClose()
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
            .background(Color(0xFF050810))
            .then(
                if (!isFullscreenMode && !isInPipMode) {
                    Modifier
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = framePaddingH, vertical = framePaddingV),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(frameRadius))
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
                            val objectFit = when (resizeModeIndex % 3) {
                                1 -> "fill"
                                2 -> "cover"
                                else -> "contain"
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
                                            v.style.objectFit = '$objectFit';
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
                    onClick = { showQuickSettingsMenu = !showQuickSettingsMenu },
                    modifier = Modifier.testTag("player_quick_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.player_quick_settings),
                        tint = if (showQuickSettingsMenu) Color(0xFF38BDF8) else Color.White,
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

        if (!isInPipMode && !isLocked && showQuickSettingsMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
                    .pointerInput(Unit) {
                        detectTapGestures { showQuickSettingsMenu = false }
                    },
            )
            PlayerQuickSettingsOverlayMenu(
                isFullscreenMode = isFullscreenMode,
                onToggleFullscreen = { nextFullscreen ->
                    onSetFullscreenMode(nextFullscreen)
                },
                showPlaybackControls = false,
                selectedSpeed = 1.0f,
                onSelectSpeed = {},
                resizeModeIndex = resizeModeIndex,
                onSelectResizeMode = { idx ->
                    resizeModeIndex = idx
                    onPersistResizeMode(idx)
                },
                qualityVariants = emptyList(),
                selectedQualityLabel = "Auto",
                onSelectQuality = {},
                isLooping = false,
                onToggleLooping = {},
                onDismiss = { showQuickSettingsMenu = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .then(
                        if (isFullscreenMode) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier,
                    )
                    .padding(top = 64.dp, end = 16.dp, start = 16.dp),
            )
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
    originHeader: String?,
    userAgent: String,
    pageUrl: String,
    isLiveInitial: Boolean,
    initialSpeed: Float,
    initialResizeModeIndex: Int,
    initialQualityVariants: List<VideoQualityVariant>,
    allowDownloadCheck: Boolean,
    settingsRepo: SettingsRepository,
    isInPipMode: Boolean,
    isFullscreenMode: Boolean,
    onSetFullscreenMode: (Boolean) -> Unit,
    onPlayerReady: (ExoPlayer?) -> Unit,
    onLockChanged: (Boolean) -> Unit,
    onToggleRotation: () -> Unit,
    onEnterPip: () -> Unit,
    onFallbackToWebPlayer: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val coroutineScope = rememberCoroutineScope()
    val downloadRepo = remember { DownloadManagerRepository.getInstance(context.applicationContext) }
    val allDownloads by downloadRepo.downloads.collectAsState()
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    val positionRepo = remember { PlaybackPositionRepository(context) }
    val savedResumeMs = remember(videoUrl) {
        if (isLiveInitial) 0L else positionRepo.getSavedPositionMs(videoUrl)
    }
    var showResumeBanner by remember(videoUrl) { mutableStateOf(!isLiveInitial && savedResumeMs > 0L) }

    var activeStreamUrl by remember(videoUrl) { mutableStateOf(videoUrl) }
    var pendingSeekAfterQualityMs by remember(videoUrl) { mutableLongStateOf(-1L) }
    var retryAttempt by remember(videoUrl) { mutableIntStateOf(0) }
    var reloadNonce by remember(videoUrl) { mutableIntStateOf(0) }

    var activeDownloadId by remember(videoUrl) { mutableStateOf<String?>(null) }
    var downloadStatusBanner by remember(videoUrl) { mutableStateOf<String?>(null) }
    var isCheckingDownloadStream by remember(videoUrl) { mutableStateOf(false) }
    var pendingNotificationEnqueue by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        pendingNotificationEnqueue?.invoke()
        pendingNotificationEnqueue = null
    }
    val activeDownloadItem = remember(allDownloads, activeDownloadId) {
        activeDownloadId?.let { id -> allDownloads.firstOrNull { it.id == id } }
    }

    var parsedHlsVariants by remember(videoUrl) { mutableStateOf(initialQualityVariants) }
    var adaptiveTrackHeights by remember(videoUrl) { mutableStateOf<List<Int>>(emptyList()) }
    var selectedQualityLabel by remember(videoUrl) {
        mutableStateOf(
            initialQualityVariants.firstOrNull()?.let {
                if (it.isAutoMaster) "Auto" else it.label
            } ?: "Auto",
        )
    }
    var detectedLiveFromStream by remember(videoUrl) { mutableStateOf(isLiveInitial) }
    var isCurrentSeekable by remember(videoUrl) { mutableStateOf(!isLiveInitial) }

    val isHlsSource = remember(videoUrl, mimeType, formatLabel) {
        formatLabel.startsWith("HLS", ignoreCase = true) ||
            mimeType.contains("mpegurl", ignoreCase = true) ||
            videoUrl.contains(".m3u8", ignoreCase = true)
    }

    val isLocalVideo = remember(activeStreamUrl) {
        activeStreamUrl.startsWith("content:", ignoreCase = true) ||
            activeStreamUrl.startsWith("file:", ignoreCase = true)
    }
    val showDownloadButton = !isLocalVideo && allowDownloadCheck && !AdBlockerEngine.isAdUrl(activeStreamUrl)

    LaunchedEffect(downloadStatusBanner) {
        if (downloadStatusBanner != null && !isCheckingDownloadStream) {
            delay(4000L)
            downloadStatusBanner = null
        }
    }

    LaunchedEffect(activeDownloadItem?.status) {
        val status = activeDownloadItem?.status
        if (status == DownloadStatus.COMPLETED || status == DownloadStatus.FAILED) {
            delay(3500L)
            activeDownloadId = null
        }
    }

    val triggerActiveStreamDownload: () -> Unit = {
        val targetUrl = activeStreamUrl.trim()
        val lowerTarget = targetUrl.lowercase()
        val effectiveReferer = referer?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        } ?: pageUrl.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        val effectiveOrigin = originHeader?.takeIf { it.isNotBlank() }

        when {
            targetUrl.startsWith("blob:", ignoreCase = true) ||
                VideoSnifferEngine.isRestrictedVideoPlatform(targetUrl) ||
                VideoSnifferEngine.isRestrictedVideoPlatform(pageUrl) -> {
                val msg = context.getString(R.string.player_download_restricted_platform)
                downloadStatusBanner = msg
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
            detectedLiveFromStream -> {
                val msg = context.getString(R.string.player_download_live_unsupported)
                downloadStatusBanner = msg
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            isCheckingDownloadStream -> Unit
            else -> {
                val isTargetHls = isHlsSource || lowerTarget.contains(".m3u8") || lowerTarget.contains("format=m3u8")
                val qualitySuffix = if (selectedQualityLabel != "Auto" && selectedQualityLabel != "Auto (Master)") {
                    " ($selectedQualityLabel)"
                } else {
                    ""
                }
                val fileTitleHint = "$videoTitle$qualitySuffix"
                val enqueueNow: (String, String, Long) -> Unit = { finalUrl, finalMime, finalSize ->
                    val executeEnqueue = {
                        val item = downloadRepo.enqueueDownload(
                            url = finalUrl,
                            suggestedFileName = fileTitleHint,
                            mimeType = finalMime,
                            userAgent = userAgent,
                            referer = effectiveReferer,
                            knownSizeBytes = finalSize,
                            settings = settingsRepo.settings.value,
                            originHeader = effectiveOrigin,
                            onCompleted = { done ->
                                Handler(Looper.getMainLooper()).post {
                                    downloadStatusBanner = context.getString(R.string.download_completed_msg, done.fileName)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.download_completed_msg, done.fileName),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            onFailed = { failed ->
                                Handler(Looper.getMainLooper()).post {
                                    val errMsg = failed.errorMessage?.takeIf { it.isNotBlank() }
                                        ?: context.getString(R.string.download_failed_msg, failed.fileName)
                                    downloadStatusBanner = errMsg
                                    Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                                }
                            },
                        )
                        activeDownloadId = item.id
                        downloadStatusBanner = context.getString(R.string.download_started_msg, item.fileName)
                        Toast.makeText(
                            context,
                            context.getString(R.string.download_started_msg, item.fileName),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingNotificationEnqueue = executeEnqueue
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        executeEnqueue()
                    }
                }

                if (isTargetHls) {
                    isCheckingDownloadStream = true
                    downloadStatusBanner = context.getString(R.string.player_download_checking)
                    coroutineScope.launch {
                        try {
                            val assessment = HlsPlaylistParser.assessForDownload(
                                playlistUrl = targetUrl,
                                userAgent = userAgent,
                                referer = effectiveReferer,
                                originHeader = effectiveOrigin,
                            )
                            when (assessment.status) {
                                HlsDownloadProtection.DOWNLOADABLE_TS -> {
                                    downloadStatusBanner = null
                                    enqueueNow(targetUrl, "application/x-mpegURL", -1L)
                                }
                                HlsDownloadProtection.LIVE_UNSUPPORTED -> {
                                    detectedLiveFromStream = true
                                    val msg = context.getString(R.string.player_download_live_unsupported)
                                    downloadStatusBanner = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                                HlsDownloadProtection.ENCRYPTED_OR_PROTECTED,
                                HlsDownloadProtection.BLOCKED_OR_RESTRICTED -> {
                                    val msg = context.getString(R.string.player_download_protected_hls)
                                    downloadStatusBanner = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        } finally {
                            isCheckingDownloadStream = false
                        }
                    }
                } else {
                    enqueueNow(targetUrl, mimeType, sizeBytes)
                }
            }
        }
    }

    // Fetch master HLS playlist qualities asynchronously if not passed or incomplete
    LaunchedEffect(videoUrl, isHlsSource) {
        if (isHlsSource &&
            (videoUrl.startsWith("http://", ignoreCase = true) ||
                videoUrl.startsWith("https://", ignoreCase = true))
        ) {
            val parsed = HlsPlaylistParser.fetchAndParse(
                masterUrl = videoUrl,
                userAgent = userAgent,
                referer = referer ?: pageUrl.takeIf { it.startsWith("http", ignoreCase = true) },
            )
            if (parsed.isLive) {
                detectedLiveFromStream = true
            }
            if (parsed.variants.isNotEmpty()) {
                parsedHlsVariants = parsed.variants
            }
        }
    }

    val effectiveQualityVariants = remember(parsedHlsVariants, adaptiveTrackHeights, activeStreamUrl, isHlsSource) {
        when {
            parsedHlsVariants.size > 1 -> parsedHlsVariants
            adaptiveTrackHeights.isNotEmpty() -> {
                listOf(
                    VideoQualityVariant(
                        label = "Auto",
                        url = activeStreamUrl,
                        resolutionHeight = 0,
                        isAutoMaster = true,
                    ),
                ) + adaptiveTrackHeights.sortedDescending().map { h ->
                    VideoQualityVariant(
                        label = "${h}p",
                        url = activeStreamUrl,
                        resolutionHeight = h,
                        isAutoMaster = false,
                    )
                }
            }
            parsedHlsVariants.isNotEmpty() -> parsedHlsVariants
            else -> emptyList()
        }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(savedResumeMs) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isSeekingSlider by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    var selectedSpeed by remember(videoUrl, initialSpeed) { mutableFloatStateOf(initialSpeed) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showQuickSettingsMenu by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(false) }
    var resizeModeIndex by remember(videoUrl, initialResizeModeIndex) { mutableIntStateOf(initialResizeModeIndex.coerceIn(0, 2)) }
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

    val framePaddingH by animateDpAsState(
        targetValue = if (isFullscreenMode || isInPipMode) 0.dp else 12.dp,
        label = "pro_player_pad_h",
    )
    val framePaddingV by animateDpAsState(
        targetValue = if (isFullscreenMode || isInPipMode) 0.dp else 14.dp,
        label = "pro_player_pad_v",
    )
    val frameRadius by animateDpAsState(
        targetValue = if (isFullscreenMode || isInPipMode) 0.dp else 20.dp,
        label = "pro_player_corner",
    )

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

    // Recovery stages:
    // 0 -> OkHttp (Custom DNS) + captured/page Referer & Origin + Cookie + explicit HlsMediaSource when HLS
    // 1 -> OkHttp (Custom DNS) + stream's own origin as Referer & Origin (handles embed/CDN same-origin checks)
    // 2 -> OkHttp (Custom DNS) WITHOUT Referer/Origin (bypasses strict hotlink rejections)
    // 3 -> Android DefaultHttpDataSource + Cookie + cross-protocol redirects (bypasses HTTP/2 / OkHttp edge cases)
    // 4 -> Concrete variant stream fallback / auto MIME source factory fallback
    val stage = retryAttempt
    val useStreamOriginReferer = stage == 1
    val omitRefererHeaders = stage == 2 || stage == 3
    val usePlatformHttpStack = stage >= 3
    val activeIsHls = isHlsSource || activeStreamUrl.contains(".m3u8", ignoreCase = true)

    val exoPlayer = remember(activeStreamUrl, reloadNonce, retryAttempt) {
        val headers = buildMap {
            val streamCookies = runCatching { CookieManager.getInstance().getCookie(activeStreamUrl) }.getOrNull()
            val pageCookies = if (pageUrl.startsWith("http", ignoreCase = true)) {
                runCatching { CookieManager.getInstance().getCookie(pageUrl) }.getOrNull()
            } else {
                null
            }
            val effectiveCookie = streamCookies?.takeIf { it.isNotBlank() }
                ?: pageCookies?.takeIf { it.isNotBlank() }
            if (!effectiveCookie.isNullOrBlank()) {
                put("Cookie", effectiveCookie)
            }

            val streamOriginUrl = runCatching {
                val uri = URI(activeStreamUrl)
                if (!uri.scheme.isNullOrBlank() && !uri.authority.isNullOrBlank()) {
                    "${uri.scheme}://${uri.authority}/"
                } else {
                    null
                }
            }.getOrNull()

            val effectiveReferer = when {
                omitRefererHeaders -> null
                useStreamOriginReferer -> streamOriginUrl
                !referer.isNullOrBlank() &&
                    (referer.startsWith("http://", ignoreCase = true) ||
                        referer.startsWith("https://", ignoreCase = true)) -> referer
                pageUrl.startsWith("http://", ignoreCase = true) ||
                    pageUrl.startsWith("https://", ignoreCase = true) -> pageUrl
                else -> streamOriginUrl
            }
            if (!effectiveReferer.isNullOrBlank()) {
                put("Referer", effectiveReferer)
                val computedOrigin = when {
                    !useStreamOriginReferer && !originHeader.isNullOrBlank() -> originHeader
                    else -> runCatching {
                        val uri = URI(effectiveReferer)
                        if (!uri.scheme.isNullOrBlank() && !uri.authority.isNullOrBlank()) {
                            "${uri.scheme}://${uri.authority}"
                        } else {
                            null
                        }
                    }.getOrNull()
                }
                if (!computedOrigin.isNullOrBlank()) {
                    put("Origin", computedOrigin)
                }
            }
            put("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
            put(
                "Accept",
                if (activeIsHls) {
                    "application/vnd.apple.mpegurl, application/x-mpegURL, */*"
                } else {
                    "video/*, */*;q=0.8"
                },
            )
        }

        val httpFactory = if (usePlatformHttpStack) {
            DefaultHttpDataSource.Factory()
                .setUserAgent(userAgent)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(18_000)
                .setReadTimeoutMs(25_000)
                .setDefaultRequestProperties(headers)
        } else {
            OkHttpMediaDataSource.Factory(CustomDnsResolver.sharedHttpClient)
                .setUserAgent(userAgent)
                .setDefaultRequestProperties(headers)
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val mediaItemBuilder = MediaItem.Builder().setUri(activeStreamUrl)
        val forceHlsSource = activeIsHls && stage < 4
        if (forceHlsSource) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val mediaItem = mediaItemBuilder.build()

        val mediaSourceFactory: MediaSource.Factory = if (forceHlsSource) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
        } else {
            DefaultMediaSourceFactory(dataSourceFactory)
        }

        val initialSeek = when {
            pendingSeekAfterQualityMs > 0L -> pendingSeekAfterQualityMs
            !detectedLiveFromStream && savedResumeMs > 0L -> savedResumeMs
            else -> 0L
        }

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
                if (initialSeek > 0L) {
                    seekTo(initialSeek)
                }
                playbackParameters = PlaybackParameters(selectedSpeed)
                volume = if (isMuted) 0f else 1f
                repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(exoPlayer) {
        onPlayerReady(exoPlayer)
        hasError = false
        isBuffering = true
        pendingSeekAfterQualityMs = -1L

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing && !detectedLiveFromStream) {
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
                    hasError = false
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    isCurrentSeekable = exoPlayer.isCurrentMediaItemSeekable
                    if (exoPlayer.isCurrentMediaItemLive) {
                        detectedLiveFromStream = true
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    controlsVisible = true
                    if (!isLooping && !detectedLiveFromStream) {
                        positionRepo.clearPosition(videoUrl)
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val heights = mutableSetOf<Int>()
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_VIDEO) {
                        for (idx in 0 until group.length) {
                            val h = group.getTrackFormat(idx).height
                            if (h >= 144) {
                                heights.add(h)
                            }
                        }
                    }
                }
                if (heights.isNotEmpty()) {
                    adaptiveTrackHeights = heights.toList()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    runCatching {
                        exoPlayer.seekToDefaultPosition()
                        exoPlayer.prepare()
                    }
                    return
                }
                when (retryAttempt) {
                    0 -> retryAttempt = 1 // Stage 1: stream's own origin Referer/Origin
                    1 -> retryAttempt = 2 // Stage 2: omit Referer/Origin
                    2 -> retryAttempt = 3 // Stage 3: Android DefaultHttpDataSource stack
                    3 -> {
                        val directVariant = parsedHlsVariants.firstOrNull {
                            !it.isAutoMaster && it.url != activeStreamUrl && it.url.startsWith("http", ignoreCase = true)
                        }
                        if (directVariant != null) {
                            selectedQualityLabel = directVariant.label
                            activeStreamUrl = directVariant.url
                            retryAttempt = 4
                        } else if (activeIsHls) {
                            retryAttempt = 4 // Stage 4: DefaultMediaSourceFactory without forced HLS MIME
                        } else {
                            hasError = true
                            isBuffering = false
                        }
                    }
                    else -> {
                        hasError = true
                        isBuffering = false
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onPlayerReady(null)
            if (!detectedLiveFromStream) {
                positionRepo.savePosition(
                    videoUrl = videoUrl,
                    positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                    durationMs = exoPlayer.duration.coerceAtLeast(0L),
                )
            }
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
        showQualityMenu,
        showQuickSettingsMenu,
        gestureMode,
        hasError,
    ) {
        if (controlsVisible &&
            isPlaying &&
            !isLocked &&
            !isSeekingSlider &&
            !showSpeedMenu &&
            !showQualityMenu &&
            !showQuickSettingsMenu &&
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
        when {
            showQuickSettingsMenu -> showQuickSettingsMenu = false
            isLocked -> showUnlockPill = true
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050810))
            .then(
                if (!isFullscreenMode && !isInPipMode) {
                    Modifier
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = framePaddingH, vertical = framePaddingV),
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(frameRadius))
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
                            showQualityMenu = false
                            showQuickSettingsMenu = false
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
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Black.copy(alpha = 0.86f),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                hasError = false
                                retryAttempt = (retryAttempt + 1).coerceAtLeast(2)
                                reloadNonce++
                            },
                            modifier = Modifier.testTag("player_retry_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.player_retry))
                        }
                        if (showDownloadButton) {
                            Button(
                                onClick = triggerActiveStreamDownload,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                ),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.download_video))
                            }
                        }
                    }
                    if (pageUrl.startsWith("http://", ignoreCase = true) ||
                        pageUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        TextButton(
                            onClick = onFallbackToWebPlayer,
                            modifier = Modifier.testTag("player_web_fallback_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.player_open_web_fallback),
                                color = Color(0xFF38BDF8),
                            )
                        }
                    }
                    TextButton(onClick = onClose) {
                        Text(stringResource(R.string.close), color = Color.White.copy(alpha = 0.78f))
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = videoTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (detectedLiveFromStream) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFDC2626))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("player_live_badge"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.player_live_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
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

                    // Quick Settings Overlay Menu Button
                    IconButton(
                        onClick = {
                            interactionTick++
                            showSpeedMenu = false
                            showQualityMenu = false
                            showQuickSettingsMenu = !showQuickSettingsMenu
                        },
                        modifier = Modifier.testTag("player_quick_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.player_quick_settings),
                            tint = if (showQuickSettingsMenu) Color(0xFF38BDF8) else Color.White,
                        )
                    }

                    // Touch Lock Button
                    IconButton(
                        onClick = {
                            showQuickSettingsMenu = false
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

                    // Download Video Button — downloads the currently active stream/variant with full headers
                    if (showDownloadButton) {
                        val isDownloadingNow = isCheckingDownloadStream ||
                            activeDownloadItem?.status == DownloadStatus.DOWNLOADING ||
                            activeDownloadItem?.status == DownloadStatus.QUEUED
                        val pctLabel = activeDownloadItem?.progressPercent?.takeIf { it in 0..100 }
                        Button(
                            onClick = triggerActiveStreamDownload,
                            enabled = !isCheckingDownloadStream,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("player_download_button"),
                        ) {
                            if (isCheckingDownloadStream) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onTertiary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isDownloadingNow && pctLabel != null -> "$pctLabel%"
                                    isCheckingDownloadStream -> "..."
                                    else -> stringResource(R.string.download_video)
                                },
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

                // Bottom Slim Blue Seekbar + Live/Duration + Loop + Mute + Aspect + Quality + Speed + Screen Rotation
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (!detectedLiveFromStream || isCurrentSeekable) {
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
                    }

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
                        val timeText = if (detectedLiveFromStream && durationMs <= 0L) {
                            stringResource(R.string.player_live_badge)
                        } else {
                            "${formatPlayerDuration(displayPos)} / ${formatPlayerDuration(durationMs)}"
                        }
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            color = if (detectedLiveFromStream && durationMs <= 0L) Color(0xFFF87171) else Color.White,
                            fontWeight = if (detectedLiveFromStream && durationMs <= 0L) FontWeight.Bold else FontWeight.Normal,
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
                                    settingsRepo.setPlayerAspectRatioIndex(resizeModeIndex)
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

                            if (effectiveQualityVariants.isNotEmpty() || isHlsSource) {
                                Box {
                                    val qualityDisplay = if (selectedQualityLabel == "Auto" || selectedQualityLabel == "Auto (Master)") {
                                        stringResource(R.string.player_quality_auto)
                                    } else {
                                        selectedQualityLabel
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .clickable {
                                                interactionTick++
                                                showQualityMenu = true
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("player_quality_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.HighQuality,
                                            contentDescription = stringResource(R.string.player_quality),
                                            tint = if (selectedQualityLabel != "Auto" && selectedQualityLabel != "Auto (Master)") {
                                                Color(0xFF1E78FF)
                                            } else {
                                                Color.White
                                            },
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = qualityDisplay,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showQualityMenu,
                                        onDismissRequest = { showQualityMenu = false },
                                    ) {
                                        val menuOptions = effectiveQualityVariants.ifEmpty {
                                            listOf(
                                                VideoQualityVariant(
                                                    label = "Auto (Master)",
                                                    url = activeStreamUrl,
                                                    isAutoMaster = true,
                                                ),
                                            )
                                        }
                                        menuOptions.forEach { variant ->
                                            val itemLabel = if (variant.isAutoMaster) {
                                                stringResource(R.string.player_quality_auto)
                                            } else {
                                                variant.label
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = itemLabel,
                                                        fontWeight = if (selectedQualityLabel == variant.label ||
                                                            (variant.isAutoMaster && (selectedQualityLabel == "Auto" || selectedQualityLabel == "Auto (Master)"))
                                                        ) {
                                                            FontWeight.Bold
                                                        } else {
                                                            FontWeight.Normal
                                                        },
                                                    )
                                                },
                                                onClick = {
                                                    interactionTick++
                                                    showQualityMenu = false
                                                    selectedQualityLabel = if (variant.isAutoMaster) "Auto" else variant.label
                                                    if (variant.url != activeStreamUrl) {
                                                        pendingSeekAfterQualityMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                                        retryAttempt = 0
                                                        hasError = false
                                                        activeStreamUrl = variant.url
                                                    } else {
                                                        val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
                                                        if (variant.isAutoMaster || variant.resolutionHeight <= 0) {
                                                            paramsBuilder.clearVideoSizeConstraints()
                                                        } else {
                                                            paramsBuilder
                                                                .setMaxVideoSize(Int.MAX_VALUE, variant.resolutionHeight)
                                                                .setMinVideoSize(0, 0)
                                                        }
                                                        exoPlayer.trackSelectionParameters = paramsBuilder.build()
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(4.dp))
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
                                                settingsRepo.setPlayerPlaybackSpeed(speed)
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

        val bannerMessage = when {
            downloadStatusBanner != null -> downloadStatusBanner
            activeDownloadItem?.status == DownloadStatus.DOWNLOADING -> {
                val pct = activeDownloadItem.progressPercent
                val bytesLabel = UrlUtils.formatBytes(activeDownloadItem.downloadedBytes)
                if (pct in 0..100) "$pct% • $bytesLabel" else bytesLabel
            }
            else -> null
        }
        AnimatedVisibility(
            visible = !isInPipMode && bannerMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 66.dp, start = 20.dp, end = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0F172A).copy(alpha = 0.90f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                tonalElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = bannerMessage.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!isInPipMode && !isLocked && showQuickSettingsMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .pointerInput(Unit) {
                        detectTapGestures { showQuickSettingsMenu = false }
                    },
            )
            PlayerQuickSettingsOverlayMenu(
                isFullscreenMode = isFullscreenMode,
                onToggleFullscreen = { nextFullscreen ->
                    interactionTick++
                    onSetFullscreenMode(nextFullscreen)
                },
                showPlaybackControls = true,
                selectedSpeed = selectedSpeed,
                onSelectSpeed = { speed ->
                    interactionTick++
                    selectedSpeed = speed
                    settingsRepo.setPlayerPlaybackSpeed(speed)
                    runCatching {
                        exoPlayer.playbackParameters = PlaybackParameters(speed)
                    }
                },
                resizeModeIndex = resizeModeIndex,
                onSelectResizeMode = { idx ->
                    interactionTick++
                    resizeModeIndex = idx
                    settingsRepo.setPlayerAspectRatioIndex(idx)
                },
                qualityVariants = effectiveQualityVariants,
                selectedQualityLabel = selectedQualityLabel,
                onSelectQuality = { variant ->
                    interactionTick++
                    selectedQualityLabel = if (variant.isAutoMaster) "Auto" else variant.label
                    if (variant.url != activeStreamUrl) {
                        pendingSeekAfterQualityMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        retryAttempt = 0
                        hasError = false
                        activeStreamUrl = variant.url
                    } else {
                        val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
                        if (variant.isAutoMaster || variant.resolutionHeight <= 0) {
                            paramsBuilder.clearVideoSizeConstraints()
                        } else {
                            paramsBuilder
                                .setMaxVideoSize(Int.MAX_VALUE, variant.resolutionHeight)
                                .setMinVideoSize(0, 0)
                        }
                        exoPlayer.trackSelectionParameters = paramsBuilder.build()
                    }
                },
                isLooping = isLooping,
                onToggleLooping = { nextLoop ->
                    interactionTick++
                    isLooping = nextLoop
                    exoPlayer.repeatMode = if (nextLoop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                },
                onDismiss = { showQuickSettingsMenu = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .then(
                        if (isFullscreenMode) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier,
                    )
                    .padding(top = 64.dp, end = 16.dp, start = 16.dp),
            )
        }
    }
    }
}

@Composable
private fun PlayerQuickSettingsOverlayMenu(
    isFullscreenMode: Boolean,
    onToggleFullscreen: (Boolean) -> Unit,
    showPlaybackControls: Boolean,
    selectedSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    resizeModeIndex: Int,
    onSelectResizeMode: (Int) -> Unit,
    qualityVariants: List<VideoQualityVariant>,
    selectedQualityLabel: String,
    onSelectQuality: (VideoQualityVariant) -> Unit,
    isLooping: Boolean,
    onToggleLooping: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.92f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        tonalElevation = 10.dp,
        shadowElevation = 14.dp,
        modifier = modifier
            .widthIn(min = 260.dp, max = 330.dp)
            .testTag("player_quick_settings_menu"),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_quick_settings),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // Dedicated Seamless Fullscreen / Embedded Theater Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { onToggleFullscreen(!isFullscreenMode) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isFullscreenMode) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = stringResource(R.string.player_fullscreen_mode),
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.player_fullscreen_mode),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(
                            if (isFullscreenMode) R.string.player_fullscreen_on_hint else R.string.player_fullscreen_off_hint,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.70f),
                    )
                }
                Switch(
                    checked = isFullscreenMode,
                    onCheckedChange = { onToggleFullscreen(it) },
                    modifier = Modifier.testTag("quick_settings_fullscreen_toggle"),
                )
            }

            // Display Scaling Quick Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.player_display_scaling),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.78f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val labels = listOf(
                        stringResource(R.string.player_aspect_fit),
                        stringResource(R.string.player_aspect_fill),
                        stringResource(R.string.player_aspect_zoom),
                    )
                    labels.forEachIndexed { index, label ->
                        QuickSettingChip(
                            label = label,
                            selected = (resizeModeIndex % 3) == index,
                            onClick = { onSelectResizeMode(index) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (showPlaybackControls) {
                // Playback Speed Quick Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.player_speed),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                            val selected = abs(selectedSpeed - speed) < 0.01f
                            QuickSettingChip(
                                label = "${speed}x",
                                selected = selected,
                                onClick = { onSelectSpeed(speed) },
                            )
                        }
                    }
                }

                // Quality Selector Chips (when HLS / adaptive tracks exist)
                if (qualityVariants.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.player_quality),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            qualityVariants.forEach { variant ->
                                val itemLabel = if (variant.isAutoMaster) {
                                    stringResource(R.string.player_quality_auto)
                                } else {
                                    variant.label
                                }
                                val selected = selectedQualityLabel == variant.label ||
                                    (variant.isAutoMaster && (selectedQualityLabel == "Auto" || selectedQualityLabel == "Auto (Master)"))
                                QuickSettingChip(
                                    label = itemLabel,
                                    selected = selected,
                                    onClick = { onSelectQuality(variant) },
                                )
                            }
                        }
                    }
                }

                // Loop Video Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { onToggleLooping(!isLooping) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = if (isLooping) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.player_loop),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                        )
                    }
                    Switch(
                        checked = isLooping,
                        onCheckedChange = onToggleLooping,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSettingChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color(0xFF1E78FF) else Color.White.copy(alpha = 0.12f),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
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
