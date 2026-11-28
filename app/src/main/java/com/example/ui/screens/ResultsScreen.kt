package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.RecoverableVideo
import com.example.model.VideoFormatFilter
import com.example.model.VideoSortOption
import com.example.ui.RecoveryUiState
import com.example.ui.components.VideoBadgesRow
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.FormatUtils

@Composable
fun ResultsScreen(
    uiState: RecoveryUiState,
    onSelectFormatFilter: (VideoFormatFilter) -> Unit,
    onSelectSort: (VideoSortOption) -> Unit,
    onToggleVerifiedOnly: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onPreviewVideo: (RecoverableVideo) -> Unit,
    onRecoverSelected: () -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val videos = uiState.filteredVideos

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 800.dp)
                .fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.results_title, videos.size),
                        style = MaterialTheme.typography.headlineSmall,
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            IconButton(
                                onClick = { sortMenuExpanded = true },
                                modifier = Modifier.testTag("results_sort_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "ترتيب الفيديوهات",
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                VideoSortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (option == uiState.sortOption) "✓ ${option.arabicLabel}" else option.arabicLabel,
                                            )
                                        },
                                        onClick = {
                                            onSelectSort(option)
                                            sortMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }

                        if (videos.isNotEmpty()) {
                            if (uiState.selectedIds.size == videos.size) {
                                TextButton(
                                    onClick = onClearSelection,
                                    modifier = Modifier.testTag("results_clear_selection"),
                                ) {
                                    Text(stringResource(R.string.results_clear_selection))
                                }
                            } else {
                                TextButton(
                                    onClick = onSelectAll,
                                    modifier = Modifier.testTag("results_select_all"),
                                ) {
                                    Text(stringResource(R.string.results_select_all))
                                }
                            }
                        }
                    }
                }

                // Format Filter Chips + Verified Only
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VideoFormatFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = uiState.formatFilter == filter,
                            onClick = { onSelectFormatFilter(filter) },
                            label = { Text(filter.arabicLabel) },
                            modifier = Modifier.testTag("filter_${filter.name.lowercase()}"),
                        )
                    }
                    if (uiState.discoveredVideos.isNotEmpty()) {
                        FilterChip(
                            selected = uiState.verifiedOnly,
                            onClick = onToggleVerifiedOnly,
                            label = { Text(stringResource(R.string.results_verified_only, uiState.verifiedCount)) },
                            modifier = Modifier.testTag("filter_verified_only"),
                        )
                    }
                }
            }

            if (videos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_vault_empty),
                            contentDescription = stringResource(R.string.results_empty_title),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(170.dp, 128.dp)
                                .clip(RoundedCornerShape(20.dp)),
                        )
                        Text(
                            text = stringResource(R.string.results_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.results_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items = videos, key = { it.id }) { video ->
                        val isSelected = video.id in uiState.selectedIds
                        RecoverableVideoRow(
                            video = video,
                            isSelected = isSelected,
                            onToggleSelect = { onToggleSelection(video.id) },
                            onClickPreview = { onPreviewVideo(video) },
                        )
                    }
                }
            }

            AnimatedVisibility(visible = uiState.selectedIds.isNotEmpty()) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val totalBytes = uiState.discoveredVideos
                            .filter { it.id in uiState.selectedIds }
                            .sumOf { it.sizeBytes }
                        Column {
                            Text(
                                text = "محدد: ${uiState.selectedIds.size} فيديو",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = FormatUtils.formatMegabytes(totalBytes),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Button(
                            onClick = onRecoverSelected,
                            enabled = !uiState.isRecovering,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("recover_selected_button"),
                        ) {
                            if (uiState.isRecovering) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Filled.Restore, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.results_recover_selected, uiState.selectedIds.size))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoverableVideoRow(
    video: RecoverableVideo,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onClickPreview: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClickPreview)
            .testTag("video_item_${video.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VideoThumbnailBox(
                video = video,
                modifier = Modifier.size(width = 86.dp, height = 64.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(FormatUtils.formatMegabytes(video.sizeBytes))
                        append(" • ")
                        append(video.extension.uppercase())
                        if (video.durationMs > 0L) {
                            append(" • ")
                            append(FormatUtils.formatDuration(video.durationMs))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = video.path,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                VideoBadgesRow(video = video)
            }

            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.testTag("video_checkbox_${video.id}"),
            )
        }
    }
}
