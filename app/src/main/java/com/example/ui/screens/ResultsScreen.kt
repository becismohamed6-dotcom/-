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
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.RecoverableFile
import com.example.model.RecoveryCategory
import com.example.model.SortOption
import com.example.ui.RecoveryUiState
import com.example.ui.components.FileBadgesRow
import com.example.ui.components.RecoverableThumbnail
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.FormatUtils

@Composable
fun ResultsScreen(
    uiState: RecoveryUiState,
    onSelectFilter: (RecoveryCategory?) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onToggleHideDuplicates: () -> Unit,
    onToggleHideCorrupted: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onPreviewFile: (RecoverableFile) -> Unit,
    onRecoverSelected: () -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val results = uiState.filteredResults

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
            // Top Header & Controls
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
                        text = stringResource(R.string.results_title, results.size),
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
                                    contentDescription = "Sort results",
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                SortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (option == uiState.sortOption) "✓ ${option.label}" else option.label,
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

                        if (results.isNotEmpty()) {
                            if (uiState.selectedIds.size == results.size && results.isNotEmpty()) {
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

                // Category Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.selectedFilter == null,
                        onClick = { onSelectFilter(null) },
                        label = { Text(stringResource(R.string.results_filter_all)) },
                        modifier = Modifier.testTag("filter_all"),
                    )
                    RecoveryCategory.entries.forEach { category ->
                        FilterChip(
                            selected = uiState.selectedFilter == category,
                            onClick = { onSelectFilter(category) },
                            label = { Text(category.label) },
                            modifier = Modifier.testTag("filter_${category.name.lowercase()}"),
                        )
                    }
                }

                // Duplicate & Corrupted Filter Chips
                if (uiState.duplicateCount > 0 || uiState.corruptedCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (uiState.duplicateCount > 0) {
                            FilterChip(
                                selected = uiState.hideDuplicates,
                                onClick = onToggleHideDuplicates,
                                label = { Text(stringResource(R.string.results_hide_duplicates, uiState.duplicateCount)) },
                                modifier = Modifier.testTag("toggle_hide_duplicates"),
                            )
                        }
                        if (uiState.corruptedCount > 0) {
                            FilterChip(
                                selected = uiState.hideCorrupted,
                                onClick = onToggleHideCorrupted,
                                label = { Text(stringResource(R.string.results_hide_corrupted, uiState.corruptedCount)) },
                                modifier = Modifier.testTag("toggle_hide_corrupted"),
                            )
                        }
                    }
                }
            }

            // Results List or Empty State
            if (results.isEmpty()) {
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
                    items(items = results, key = { it.id }) { file ->
                        val isSelected = file.id in uiState.selectedIds
                        RecoverableFileRow(
                            file = file,
                            isSelected = isSelected,
                            onToggleSelect = { onToggleSelection(file.id) },
                            onClickPreview = { onPreviewFile(file) },
                        )
                    }
                }
            }

            // Bottom Recovery Action Bar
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
                        val totalBytes = uiState.allScannedFiles
                            .filter { it.id in uiState.selectedIds }
                            .sumOf { it.sizeBytes }
                        Column {
                            Text(
                                text = "${uiState.selectedIds.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = FormatUtils.formatBytes(totalBytes),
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
private fun RecoverableFileRow(
    file: RecoverableFile,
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
            .testTag("result_item_${file.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RecoverableThumbnail(
                file = file,
                modifier = Modifier.size(60.dp),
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
                    text = "${FormatUtils.formatBytes(file.sizeBytes)} • ${file.extension.uppercase()} • ${FormatUtils.formatDate(file.lastModifiedMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FileBadgesRow(file = file)
            }

            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.testTag("result_checkbox_${file.id}"),
            )
        }
    }
}
