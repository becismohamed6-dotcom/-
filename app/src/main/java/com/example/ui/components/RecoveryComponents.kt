package com.example.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.util.LruCache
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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.FileOrigin
import com.example.model.IntegrityStatus
import com.example.model.RecoverableFile
import com.example.model.RecoveryCategory
import com.example.ui.theme.CorruptedRed
import com.example.ui.theme.HiddenPurple
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.WarningAmber
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private object VideoThumbnailCache {
    private val cache = object : LruCache<String, Bitmap>(48) {}

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

@Composable
fun RecoverableThumbnail(
    file: RecoverableFile,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when (file.category) {
            RecoveryCategory.IMAGES -> {
                val modelData: Any = file.contentUriString?.let { Uri.parse(it) } ?: File(file.path)
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(modelData)
                        .crossfade(true)
                        .size(256)
                        .build(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            RecoveryCategory.VIDEOS -> {
                val videoBitmap by produceState<Bitmap?>(initialValue = VideoThumbnailCache.get(file.id), key1 = file.id) {
                    if (value != null) return@produceState
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val retriever = MediaMetadataRetriever()
                            try {
                                val f = File(file.path)
                                if (f.exists() && f.canRead()) {
                                    retriever.setDataSource(f.absolutePath)
                                } else if (file.contentUriString != null) {
                                    retriever.setDataSource(context, Uri.parse(file.contentUriString))
                                } else {
                                    return@runCatching null
                                }
                                retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?.also { bmp -> VideoThumbnailCache.put(file.id, bmp) }
                            } finally {
                                runCatching { retriever.release() }
                            }
                        }.getOrNull()
                    }
                }
                if (videoBitmap != null) {
                    Image(
                        bitmap = videoBitmap!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.VideoFile,
                        contentDescription = file.name,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            RecoveryCategory.AUDIO -> {
                Icon(
                    imageVector = Icons.Filled.AudioFile,
                    contentDescription = file.name,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(28.dp),
                )
            }

            RecoveryCategory.DOCUMENTS -> {
                Icon(
                    imageVector = Icons.Filled.Description,
                    contentDescription = file.name,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
fun StatusBadgePill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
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
fun FileBadgesRow(file: RecoverableFile) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (file.origin) {
            FileOrigin.HIDDEN_FOLDER, FileOrigin.THUMBNAIL_CACHE -> {
                StatusBadgePill(
                    label = file.origin.badgeLabel,
                    containerColor = HiddenPurple.copy(alpha = 0.16f),
                    contentColor = HiddenPurple,
                )
            }
            FileOrigin.APP_CACHE -> {
                StatusBadgePill(
                    label = stringResource(R.string.badge_cache),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            FileOrigin.CARVED_IMAGE -> {
                StatusBadgePill(
                    label = stringResource(R.string.badge_carved),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            else -> Unit
        }

        if (file.integrityStatus == IntegrityStatus.CORRUPTED) {
            StatusBadgePill(
                label = stringResource(R.string.badge_corrupted),
                containerColor = CorruptedRed.copy(alpha = 0.16f),
                contentColor = CorruptedRed,
            )
        } else if (file.integrityStatus == IntegrityStatus.VERIFIED) {
            StatusBadgePill(
                label = stringResource(R.string.badge_verified),
                containerColor = VerifiedGreen.copy(alpha = 0.16f),
                contentColor = VerifiedGreen,
            )
        }

        if (file.duplicateCount > 1) {
            StatusBadgePill(
                label = stringResource(R.string.badge_duplicate, file.duplicateCount),
                containerColor = WarningAmber.copy(alpha = 0.18f),
                contentColor = WarningAmber,
            )
        }
    }
}

@Composable
fun FilePreviewDialog(
    file: RecoverableFile,
    onDismiss: () -> Unit,
    onRecover: () -> Unit,
    onOpenExternally: () -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    var isPlayingAudio by remember { mutableStateOf(false) }

    val mediaPlayer = remember(file.id) { MediaPlayer() }
    DisposableEffect(file.id) {
        onDispose {
            runCatching {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            }
        }
    }

    val hexDump by produceState(initialValue = "", key1 = file.id) {
        if (file.category == RecoveryCategory.DOCUMENTS || file.carvedOffsetBytes != null || file.integrityStatus == IntegrityStatus.CORRUPTED) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ByteArray(96)
                    val read = File(file.path).takeIf { it.exists() && it.canRead() }
                        ?.inputStream()?.use { it.read(bytes) }
                        ?: file.contentUriString?.let {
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
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 24.dp),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                            text = file.name,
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

                // Media Preview Area
                when (file.category) {
                    RecoveryCategory.IMAGES -> {
                        val modelData: Any = file.contentUriString?.let { Uri.parse(it) } ?: File(file.path)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (file.integrityStatus == IntegrityStatus.CORRUPTED) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Filled.BrokenImage,
                                        contentDescription = null,
                                        tint = CorruptedRed,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = stringResource(R.string.preview_integrity_corrupt),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CorruptedRed,
                                    )
                                }
                            }
                            AsyncImage(
                                model = modelData,
                                contentDescription = file.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    RecoveryCategory.VIDEOS -> {
                        val f = File(file.path)
                        val videoUri = if (f.exists() && f.canRead()) Uri.fromFile(f) else file.contentUriString?.let(Uri::parse)
                        if (videoUri != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black),
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        VideoView(ctx).apply {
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
                    }

                    RecoveryCategory.AUDIO -> {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Filled.AudioFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Column {
                                        Text(
                                            text = "${file.extension.uppercase()} Audio",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = FormatUtils.formatBytes(file.sizeBytes),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    onClick = {
                                        if (isPlayingAudio) {
                                            runCatching { mediaPlayer.stop(); mediaPlayer.reset() }
                                            isPlayingAudio = false
                                        } else {
                                            runCatching {
                                                mediaPlayer.reset()
                                                val f = File(file.path)
                                                if (f.exists() && f.canRead()) {
                                                    mediaPlayer.setDataSource(f.absolutePath)
                                                } else if (file.contentUriString != null) {
                                                    mediaPlayer.setDataSource(context, Uri.parse(file.contentUriString))
                                                }
                                                mediaPlayer.setOnCompletionListener { isPlayingAudio = false }
                                                mediaPlayer.prepare()
                                                mediaPlayer.start()
                                                isPlayingAudio = true
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("preview_audio_toggle"),
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingAudio) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isPlayingAudio) {
                                            stringResource(R.string.preview_stop_audio)
                                        } else {
                                            stringResource(R.string.preview_play_audio)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    RecoveryCategory.DOCUMENTS -> Unit
                }

                // Hex Magic-Bytes Preview (useful for docs, carved artifacts, or corrupted headers)
                if (hexDump.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Magic Bytes / Header Dump",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = hexDump,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                // Forensic Metadata
                FileBadgesRow(file)
                HorizontalDivider()

                MetadataLine(
                    label = stringResource(R.string.preview_size),
                    value = "${FormatUtils.formatBytes(file.sizeBytes)} • ${FormatUtils.formatDate(file.lastModifiedMs)}",
                )
                MetadataLine(
                    label = stringResource(R.string.preview_path),
                    value = file.path,
                    mono = true,
                )
                file.carvedOffsetBytes?.let { offset ->
                    MetadataLine(
                        label = "Raw Stream Sector Offset",
                        value = FormatUtils.formatHexOffset(offset),
                        mono = true,
                    )
                }
                file.sha256Hash?.let { hash ->
                    MetadataLine(
                        label = stringResource(R.string.preview_hash),
                        value = hash,
                        mono = true,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val isValid = file.integrityStatus != IntegrityStatus.CORRUPTED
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

                // Actions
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
    mono: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (mono) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) JetBrainsMonoFontFamily else null,
        )
    }
}
