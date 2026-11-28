package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.FileSignature
import com.example.model.RecoverableFile
import com.example.ui.RecoveryUiState
import com.example.ui.components.FileBadgesRow
import com.example.ui.components.RecoverableThumbnail
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.FormatUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CarverScreen(
    uiState: RecoveryUiState,
    onPickDiskImage: () -> Unit,
    onGenerateSampleAndCarve: () -> Unit,
    onToggleSignature: (FileSignature) -> Unit,
    onCancelCarving: () -> Unit,
    onToggleCarvedSelection: (String) -> Unit,
    onPreviewFile: (RecoverableFile) -> Unit,
    onRecoverCarved: () -> Unit,
) {
    val progress = uiState.carveProgress
    val progressFraction = if (progress.totalBytes > 0L) {
        (progress.bytesScanned.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.carver_title),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    Text(
                        text = stringResource(R.string.carver_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Target Magic-Byte Signatures
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.carver_signatures_label),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FileSignature.entries.forEach { sig ->
                                val selected = sig in uiState.selectedCarveSignatures
                                FilterChip(
                                    selected = selected,
                                    onClick = { onToggleSignature(sig) },
                                    label = {
                                        Text("${sig.extension.uppercase()} (${sig.headerHexPreview.take(11)})")
                                    },
                                    modifier = Modifier.testTag("carve_sig_${sig.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }

            // Actions: Pick SAF .img/.dd/.bin OR Test Sample Image
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onPickDiskImage,
                        enabled = !progress.isCarving,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("carver_pick_image_button"),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.carver_pick_image))
                    }

                    FilledTonalButton(
                        onClick = onGenerateSampleAndCarve,
                        enabled = !progress.isCarving,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("carver_sample_image_button"),
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.carver_create_sample))
                    }
                }
            }

            // Active Carving Progress Card
            if (progress.isCarving || progress.bytesScanned > 0L) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = progress.sourceDisplayName.ifBlank { "Raw Binary Stream" },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.carver_carved_count, progress.carvedCount),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            if (progress.isCarving) {
                                if (progress.totalBytes > 0L) {
                                    LinearProgressIndicator(
                                        progress = { progressFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                        strokeCap = StrokeCap.Round,
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                        strokeCap = StrokeCap.Round,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.carver_bytes_scanned,
                                        FormatUtils.formatBytes(progress.bytesScanned),
                                        if (progress.totalBytes > 0L) FormatUtils.formatBytes(progress.totalBytes) else "Stream",
                                    ),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    text = progress.currentSignature,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }

                            if (progress.isCarving) {
                                OutlinedButton(
                                    onClick = onCancelCarving,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("carver_cancel_button"),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.carver_stop))
                                }
                            }
                        }
                    }
                }
            }

            // Carved Results
            if (uiState.carvedFiles.isEmpty() && !progress.isCarving) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Filled.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = stringResource(R.string.carver_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.carver_empty_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(items = uiState.carvedFiles, key = { it.id }) { file ->
                    val isSelected = file.id in uiState.selectedCarvedIds
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPreviewFile(file) }
                            .testTag("carved_item_${file.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RecoverableThumbnail(
                                file = file,
                                modifier = Modifier.size(56.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Offset ${FormatUtils.formatHexOffset(file.carvedOffsetBytes ?: 0L)} • ${FormatUtils.formatBytes(file.sizeBytes)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FileBadgesRow(file = file)
                            }
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { onToggleCarvedSelection(file.id) },
                                modifier = Modifier.testTag("carved_checkbox_${file.id}"),
                            )
                        }
                    }
                }

                if (uiState.selectedCarvedIds.isNotEmpty()) {
                    item {
                        Button(
                            onClick = onRecoverCarved,
                            enabled = !uiState.isRecovering,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("recover_carved_button"),
                        ) {
                            Icon(Icons.Filled.Restore, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("${stringResource(R.string.carver_recover_all)} (${uiState.selectedCarvedIds.size})")
                        }
                    }
                }
            }
        }
    }
}
