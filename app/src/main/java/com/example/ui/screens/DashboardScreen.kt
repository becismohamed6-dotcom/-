package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.example.model.RecoveryCategory
import com.example.model.StorageStats
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.WarningAmber
import com.example.util.FormatUtils

@Composable
fun DashboardScreen(
    storageStats: StorageStats,
    permissionState: PermissionState,
    trashGuardEnabled: Boolean,
    watchedFoldersCount: Int,
    vaultItemsCount: Int,
    lastResultCount: Int,
    onStartDeepScan: () -> Unit,
    onQuickScanCategory: (RecoveryCategory) -> Unit,
    onOpenCarver: () -> Unit,
    onOpenTrashGuard: () -> Unit,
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
            // Permission banner if full access not granted yet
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
                                    text = "Limited scope: enable All Files Access to scan hidden .thumbnails & caches.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(
                                onClick = onOpenPermissions,
                                modifier = Modifier.testTag("dashboard_fix_permissions_button"),
                            ) {
                                Text("Grant")
                            }
                        }
                    }
                }
            }

            // Hero Header Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(156.dp)
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_recovery_hero),
                        contentDescription = stringResource(R.string.app_name),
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
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "NO-ROOT FORENSIC ENGINE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF8EF4FF),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                            )
                            Text(
                                text = "Deep scan caches, hidden folders, & carve raw .img streams",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.84f),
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
                                text = "${(storageStats.usedFraction * 100).toInt()}% Used",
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
                            if (storageStats.recoveredCount > 0) {
                                Text(
                                    text = "${storageStats.recoveredCount} restored",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = VerifiedGreen,
                                )
                            }
                        }
                    }
                }
            }

            // Prominent Start Deep Scan CTA
            item {
                Button(
                    onClick = onStartDeepScan,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("start_deep_scan_button"),
                ) {
                    Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.dashboard_start_deep_scan),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (lastResultCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onOpenResults,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("view_last_results_button"),
                    ) {
                        Text("View Previous Scan Results ($lastResultCount items)")
                    }
                }
            }

            // Quick Category Scans
            item {
                Text(
                    text = stringResource(R.string.dashboard_quick_scans),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        QuickActionCard(
                            title = stringResource(R.string.cat_photos),
                            subtitle = stringResource(R.string.cat_photos_desc),
                            icon = Icons.Filled.PhotoLibrary,
                            accent = MaterialTheme.colorScheme.primary,
                            onClick = { onQuickScanCategory(RecoveryCategory.IMAGES) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_scan_photos"),
                        )
                        QuickActionCard(
                            title = stringResource(R.string.cat_videos),
                            subtitle = stringResource(R.string.cat_videos_desc),
                            icon = Icons.Filled.VideoLibrary,
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = { onQuickScanCategory(RecoveryCategory.VIDEOS) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_scan_videos"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        QuickActionCard(
                            title = stringResource(R.string.cat_audio),
                            subtitle = stringResource(R.string.cat_audio_desc),
                            icon = Icons.Filled.AudioFile,
                            accent = MaterialTheme.colorScheme.tertiary,
                            onClick = { onQuickScanCategory(RecoveryCategory.AUDIO) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_scan_audio"),
                        )
                        QuickActionCard(
                            title = stringResource(R.string.cat_docs),
                            subtitle = stringResource(R.string.cat_docs_desc),
                            icon = Icons.Filled.Description,
                            accent = Color(0xFF6366F1),
                            onClick = { onQuickScanCategory(RecoveryCategory.DOCUMENTS) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_scan_docs"),
                        )
                    }
                }
            }

            // Forensic Tools
            item {
                Text(
                    text = stringResource(R.string.dashboard_advanced_tools),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuickActionCard(
                        title = stringResource(R.string.cat_deep_carve),
                        subtitle = stringResource(R.string.cat_carve_desc),
                        icon = Icons.Filled.Memory,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onOpenCarver,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_deep_carve_card"),
                    )
                    QuickActionCard(
                        title = stringResource(R.string.cat_recycle_bin),
                        subtitle = stringResource(R.string.cat_trash_desc, vaultItemsCount),
                        icon = Icons.Filled.DeleteSweep,
                        accent = VerifiedGreen,
                        onClick = onOpenTrashGuard,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_recycle_bin_card"),
                    )
                }
            }

            // Trash Guard Status Footer Card
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (trashGuardEnabled) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenTrashGuard)
                        .testTag("dashboard_trash_guard_status"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = if (trashGuardEnabled) VerifiedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (trashGuardEnabled) {
                                    stringResource(R.string.trash_guard_banner_active)
                                } else {
                                    stringResource(R.string.trash_guard_banner_paused)
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(R.string.trash_guard_watching_count, watchedFoldersCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "$vaultItemsCount",
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionCard(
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
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accent,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}
