package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PermissionState
import com.example.model.SizeThresholdMode
import com.example.model.StorageStats
import com.example.model.VideoSortOption
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.WarningAmber
import com.example.util.FormatUtils

@Composable
fun DashboardScreen(
    storageStats: StorageStats,
    permissionState: PermissionState,
    thresholdMode: SizeThresholdMode,
    sortOption: VideoSortOption,
    lastFoundCount: Int,
    onSelectThreshold: (SizeThresholdMode) -> Unit,
    onSelectSort: (VideoSortOption) -> Unit,
    onStartFullVideoScan: () -> Unit,
    onStartHiddenCacheScan: () -> Unit,
    onOpenCarver: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val animatedStorageFraction by animateFloatAsState(
        targetValue = storageStats.usedFraction,
        animationSpec = tween(durationMillis = 700),
        label = "storage_fraction",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!permissionState.hasAllFilesAccess) {
                item {
                    Surface(
                        color = WarningAmber.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = WarningAmber)
                                Text(
                                    text = stringResource(R.string.dashboard_perm_warning),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(
                                onClick = onOpenPermissions,
                                modifier = Modifier.testTag("dashboard_fix_permissions_button"),
                            ) {
                                Text(stringResource(R.string.action_grant))
                            }
                        }
                    }
                }
            }

            // Hero Banner focusing on > 1 MB Video Recovery
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp)
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_recovery_hero),
                        contentDescription = stringResource(R.string.dashboard_hero_title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFF061318).copy(alpha = 0.90f),
                                        Color(0xFF061318).copy(alpha = 0.45f),
                                    )
                                )
                            )
                            .padding(20.dp),
                    ) {
                        Column(
                            modifier = Modifier.align(Alignment.CenterStart),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.dashboard_badge_filter),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF8EF4FF),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.dashboard_hero_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                            )
                            Text(
                                text = stringResource(R.string.dashboard_hero_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.86f),
                            )
                        }
                    }
                }
            }

            // Storage Usage Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Storage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(R.string.dashboard_storage_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Text(
                                text = "${(storageStats.usedFraction * 100).toInt()}%",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        LinearProgressIndicator(
                            progress = { animatedStorageFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            strokeCap = StrokeCap.Round,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.dashboard_storage_summary,
                                    FormatUtils.formatBytes(storageStats.usedBytes),
                                    FormatUtils.formatBytes(storageStats.totalBytes),
                                    FormatUtils.formatBytes(storageStats.freeBytes),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (storageStats.recoveredVideosCount > 0) {
                                Text(
                                    text = stringResource(
                                        R.string.dashboard_restored_count,
                                        storageStats.recoveredVideosCount,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = VerifiedGreen,
                                )
                            }
                        }
                    }
                }
            }

            // Prominent Start Video Scan (+1MB) CTA
            item {
                Button(
                    onClick = onStartFullVideoScan,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("start_video_scan_button"),
                ) {
                    Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.dashboard_start_video_scan),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (lastFoundCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = onOpenResults,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("view_last_results_button"),
                    ) {
                        Text(stringResource(R.string.dashboard_view_previous, lastFoundCount))
                    }
                }
            }

            // Minimum Size Threshold & Default Sort Options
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
                            text = stringResource(R.string.dashboard_threshold_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SizeThresholdMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = thresholdMode == mode,
                                    onClick = { onSelectThreshold(mode) },
                                    label = { Text(mode.arabicLabel) },
                                    modifier = Modifier.testTag("threshold_${mode.name.lowercase()}"),
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.dashboard_default_sort),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VideoSortOption.entries.forEach { option ->
                                FilterChip(
                                    selected = sortOption == option,
                                    onClick = { onSelectSort(option) },
                                    label = { Text(option.arabicLabel) },
                                    modifier = Modifier.testTag("dashboard_sort_${option.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }

            // Quick Scan & Carving Cards
            item {
                Text(
                    text = stringResource(R.string.dashboard_quick_actions),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VideoModeCard(
                        title = stringResource(R.string.dashboard_scan_hidden_title),
                        subtitle = stringResource(R.string.dashboard_scan_hidden_desc),
                        icon = Icons.Filled.FolderSpecial,
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = onStartHiddenCacheScan,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_scan_hidden_cache"),
                    )
                    VideoModeCard(
                        title = stringResource(R.string.dashboard_carver_title),
                        subtitle = stringResource(R.string.dashboard_carver_desc),
                        icon = Icons.Filled.Memory,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onOpenCarver,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_video_carver_card"),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoModeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = icon, contentDescription = title, tint = accent)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
            }
        }
    }
}
