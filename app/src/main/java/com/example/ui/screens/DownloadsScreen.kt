package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.UrlUtils

@Composable
fun DownloadsScreen(
    downloads: List<DownloadItem>,
    currentSavePath: String,
    onOpenSettingsForPath: () -> Unit,
    onOpenFile: (DownloadItem) -> Intent?,
    onShareFile: (DownloadItem) -> Intent?,
    onPlayInPlayer: (DownloadItem) -> Unit,
    onPauseDownload: (DownloadItem) -> Unit,
    onResumeDownload: (DownloadItem) -> Unit,
    onRetryDownload: (DownloadItem) -> Unit,
    onDeleteDownload: (DownloadItem) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val noAppMsg = stringResource(R.string.no_app_to_open)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("downloads_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.nav_back),
                    )
                }
                Text(
                    text = stringResource(R.string.downloads_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Current Download Folder Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.download_folder_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = currentSavePath,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = onOpenSettingsForPath,
                            modifier = Modifier.testTag("change_download_folder_button"),
                        ) {
                            Text(stringResource(R.string.change_folder))
                        }
                    }
                }
            }

            if (downloads.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.downloads_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.downloads_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                items(downloads, key = { it.id }) { item ->
                    DownloadItemCard(
                        item = item,
                        onOpen = {
                            val intent = onOpenFile(item)
                            if (intent != null) {
                                runCatching { context.startActivity(intent) }
                                    .onFailure { onShowMessage(noAppMsg) }
                            }
                        },
                        onShare = {
                            val intent = onShareFile(item)
                            if (intent != null) {
                                runCatching { context.startActivity(intent) }
                                    .onFailure { onShowMessage(noAppMsg) }
                            }
                        },
                        onPlayInPlayer = { onPlayInPlayer(item) },
                        onPause = { onPauseDownload(item) },
                        onResume = { onResumeDownload(item) },
                        onRetry = { onRetryDownload(item) },
                        onDelete = { onDeleteDownload(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onPlayInPlayer: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val statusIcon = when (item.status) {
        DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
        DownloadStatus.FAILED -> Icons.Rounded.ErrorOutline
        DownloadStatus.PAUSED -> Icons.Rounded.PauseCircleOutline
        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> Icons.Rounded.Downloading
    }
    val statusTint = when (item.status) {
        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        DownloadStatus.PAUSED -> MaterialTheme.colorScheme.tertiary
        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("download_card_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(statusTint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusTint,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = when (item.status) {
                        DownloadStatus.QUEUED -> {
                            if (item.totalBytes > 0L) {
                                "${stringResource(R.string.status_queued)} • ${UrlUtils.formatBytes(item.totalBytes)}"
                            } else {
                                stringResource(R.string.status_queued)
                            }
                        }
                        DownloadStatus.DOWNLOADING -> {
                            val downloaded = UrlUtils.formatBytes(item.downloadedBytes)
                            val speedPart = if (item.speedBytesPerSec > 0L) {
                                " • ${UrlUtils.formatSpeed(item.speedBytesPerSec)}"
                            } else {
                                ""
                            }
                            if (item.totalBytes > 0L) {
                                val pct = if (item.progressPercent >= 0) {
                                    item.progressPercent
                                } else {
                                    ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                                }
                                val total = UrlUtils.formatBytes(item.totalBytes)
                                val etaPart = if (item.etaSeconds >= 0L) {
                                    " • ${stringResource(R.string.download_eta_remaining, UrlUtils.formatEta(item.etaSeconds))}"
                                } else {
                                    ""
                                }
                                "$downloaded / $total ($pct%)$speedPart$etaPart"
                            } else {
                                "${stringResource(R.string.status_downloading)} ($downloaded)$speedPart"
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            val downloaded = UrlUtils.formatBytes(item.downloadedBytes)
                            if (item.totalBytes > 0L) {
                                val pct = if (item.progressPercent >= 0) {
                                    item.progressPercent
                                } else {
                                    ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                                }
                                "${stringResource(R.string.status_paused)} • $downloaded / ${UrlUtils.formatBytes(item.totalBytes)} ($pct%)"
                            } else {
                                "${stringResource(R.string.status_paused)} ($downloaded)"
                            }
                        }
                        DownloadStatus.COMPLETED -> {
                            val sizeStr = UrlUtils.formatBytes(item.downloadedBytes.coerceAtLeast(item.totalBytes))
                            "${stringResource(R.string.status_completed)} • $sizeStr"
                        }
                        DownloadStatus.FAILED -> {
                            "${stringResource(R.string.status_failed)}${item.errorMessage?.let { " ($it)" } ?: ""}"
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == DownloadStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_download_${item.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.delete_download),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING ||
                item.status == DownloadStatus.QUEUED ||
                item.status == DownloadStatus.PAUSED
            ) {
                if (item.totalBytes > 0L) {
                    val progress = (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                    val pct = if (item.progressPercent >= 0) {
                        item.progressPercent
                    } else {
                        (progress * 100f).toInt().coerceIn(0, 100)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = statusTint,
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            fontWeight = FontWeight.Bold,
                            color = statusTint,
                        )
                    }
                } else if (item.status != DownloadStatus.PAUSED) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                FilledTonalButton(
                    onClick = onPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pause_download_${item.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.pause_download))
                }
            } else if (item.status == DownloadStatus.PAUSED) {
                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("resume_download_${item.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.resume_download))
                }
            } else if (item.status == DownloadStatus.COMPLETED) {
                val isPlayableVideo = UrlUtils.isVideoFileNameOrMime(item.fileName, item.mimeType) &&
                    !item.localUriString.isNullOrBlank()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isPlayableVideo) {
                        Button(
                            onClick = onPlayInPlayer,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("play_download_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.download_play_in_player),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpen,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_download_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.open_file),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = onShare,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_download_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.share_file),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Button(
                            onClick = onOpen,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_download_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.open_file))
                        }
                        FilledTonalButton(
                            onClick = onShare,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_download_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.share_file))
                        }
                    }
                }
            } else if (item.status == DownloadStatus.FAILED) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("retry_download_${item.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.retry_download))
                }
            }
        }
    }
}
