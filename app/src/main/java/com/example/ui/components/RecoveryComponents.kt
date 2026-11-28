package com.example.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.RecoverableVideo
import com.example.model.VideoIntegrityStatus
import com.example.model.VideoOrigin
import com.example.ui.theme.CorruptedRed
import com.example.ui.theme.HiddenPurple
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VerifiedGreen
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private object VideoThumbLruCache {
    private val cache = object : LruCache<String, Bitmap>(64) {}
    fun get(id: String): Bitmap? = cache.get(id)
    fun put(id: String, bitmap: Bitmap) {
        cache.put(id, bitmap)
    }
}

@Composable
fun VideoThumbnailBox(
    video: RecoverableVideo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)

    val frameBitmap by produceState<Bitmap?>(initialValue = VideoThumbLruCache.get(video.id), key1 = video.id) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    val f = File(video.path)
                    if (f.exists() && f.canRead()) {
                        retriever.setDataSource(f.absolutePath)
                    } else if (video.contentUriString != null) {
                        retriever.setDataSource(context, Uri.parse(video.contentUriString))
                    } else {
                        return@runCatching null
                    }
                    retriever.getFrameAtTime(600_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?.also { bmp -> VideoThumbLruCache.put(video.id, bmp) }
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (frameBitmap != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(frameBitmap)
                    .crossfade(true)
                    .build(),
                contentDescription = video.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.VideoFile,
                contentDescription = video.name,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
        }

        // Play indicator overlay
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.60f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }

        // Duration pill at bottom corner
        if (video.durationMs > 0L) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
            ) {
                Text(
                    text = FormatUtils.formatDuration(video.durationMs),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
fun VideoBadgesRow(video: RecoverableVideo) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (video.origin) {
            VideoOrigin.HIDDEN_FOLDER, VideoOrigin.THUMBNAIL_CACHE -> {
                StatusPill(
                    label = video.origin.arabicLabel,
                    containerColor = HiddenPurple.copy(alpha = 0.16f),
                    contentColor = HiddenPurple,
                )
            }
            VideoOrigin.APP_CACHE -> {
                StatusPill(
                    label = stringResource(R.string.badge_cache),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            VideoOrigin.CARVED_IMAGE -> {
                StatusPill(
                    label = stringResource(R.string.badge_carved),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            else -> Unit
        }

        if (video.integrityStatus == VideoIntegrityStatus.VERIFIED) {
            StatusPill(
                label = stringResource(R.string.badge_verified),
                containerColor = VerifiedGreen.copy(alpha = 0.16f),
                contentColor = VerifiedGreen,
            )
        } else if (video.integrityStatus == VideoIntegrityStatus.CORRUPTED) {
            StatusPill(
                label = stringResource(R.string.badge_corrupted),
                containerColor = CorruptedRed.copy(alpha = 0.16f),
                contentColor = CorruptedRed,
            )
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun VideoPreviewDialog(
    video: RecoverableVideo,
    onDismiss: () -> Unit,
    onRecover: () -> Unit,
    onOpenExternally: () -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current

    val hexDump by produceState(initialValue = "", key1 = video.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = ByteArray(48)
                val read = File(video.path).takeIf { it.exists() && it.canRead() }
                    ?.inputStream()?.use { it.read(bytes) }
                    ?: video.contentUriString?.let {
                        context.contentResolver.openInputStream(Uri.parse(it))?.use { s -> s.read(bytes) }
                    } ?: 0
                if (read <= 0) "" else {
                    bytes.take(read).chunked(12).joinToString("\n") { row ->
                        val hex = row.joinToString(" ") { "%02X".format(it) }
                        val ascii = row.joinToString("") { b ->
                            val c = b.toInt() and 0xFF
                            if (c in 32..126) c.toChar().toString() else "."
                        }
                        "$hex  |$ascii|"
                    }
                }
            }.getOrDefault("")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .padding(vertical = 20.dp),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.preview_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = video.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("preview_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }

                // Inline Video Player Preview
                val fileObj = File(video.path)
                val videoUri = if (fileObj.exists() && fileObj.canRead()) {
                    Uri.fromFile(fileObj)
                } else {
                    video.contentUriString?.let(Uri::parse)
                }
                if (videoUri != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoURI(videoUri)
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = true
                                        start()
                                    }
                                    setOnErrorListener { _, _, _ -> true }
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                VideoBadgesRow(video)
                HorizontalDivider()

                MetadataLine(
                    label = stringResource(R.string.preview_size),
                    value = "${FormatUtils.formatMegabytes(video.sizeBytes)} (${FormatUtils.formatBytes(video.sizeBytes)}) • ${video.extension.uppercase()}",
                )
                MetadataLine(
                    label = stringResource(R.string.preview_duration),
                    value = buildString {
                        append(FormatUtils.formatDuration(video.durationMs))
                        if (video.resolutionLabel.isNotBlank()) {
                            append(" • ${video.resolutionLabel}")
                        }
                    },
                )
                MetadataLine(
                    label = stringResource(R.string.preview_path),
                    value = video.path,
                    forceLtrMono = true,
                )
                video.carvedOffsetBytes?.let { offset ->
                    MetadataLine(
                        label = "موضع البداية في الصورة الخام (Offset)",
                        value = FormatUtils.formatHexOffset(offset),
                        forceLtrMono = true,
                    )
                }

                if (hexDump.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "ترويسة البايتات السحرية (Magic Bytes)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = hexDump,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val isValid = video.integrityStatus != VideoIntegrityStatus.CORRUPTED
                    Icon(
                        imageVector = if (isValid) Icons.Filled.VerifiedUser else Icons.Filled.Warning,
                        contentDescription = null,
                        tint = if (isValid) VerifiedGreen else CorruptedRed,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isValid) {
                            stringResource(R.string.preview_integrity_ok)
                        } else {
                            stringResource(R.string.preview_integrity_corrupt)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isValid) VerifiedGreen else CorruptedRed,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenExternally,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preview_open_button"),
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_open))
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preview_share_button"),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_share))
                    }
                }

                Button(
                    onClick = onRecover,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("preview_recover_button"),
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.preview_recover_one))
                }
            }
        }
    }
}

@Composable
private fun MetadataLine(
    label: String,
    value: String,
    forceLtrMono: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (forceLtrMono) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = value,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
