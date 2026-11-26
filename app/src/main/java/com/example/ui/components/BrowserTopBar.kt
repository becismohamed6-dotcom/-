package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AdBlockerEngine
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.ui.theme.AmberWarningLight
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.UrlUtils

@Composable
fun BrowserTopBar(
    tab: BrowserTab,
    settings: BrowserSettings,
    tabCount: Int,
    activeDownloadsCount: Int,
    isBookmarked: Boolean,
    onSubmitUrl: (String) -> Unit,
    onRefreshOrStop: () -> Unit,
    onOpenShield: () -> Unit,
    onOpenTabs: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShareLink: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleReaderMode: () -> Unit,
    onToggleMuteAudio: () -> Unit,
    onReloadWithoutCache: () -> Unit,
    onForceOpenVideoPlayer: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var textValue by remember(tab.id, tab.url, tab.isHomePage) {
        mutableStateOf(if (tab.isHomePage) "" else tab.url)
    }

    LaunchedEffect(tab.url, tab.isHomePage, isFocused) {
        if (!isFocused) {
            textValue = if (tab.isHomePage) "" else tab.url
        }
    }

    val currentHost = remember(tab.url) { UrlUtils.extractHost(tab.url) }
    val isAllowlisted = remember(currentHost, settings.allowlistedHosts) {
        AdBlockerEngine.isSiteAllowlisted(currentHost, settings.allowlistedHosts)
    }

    val shieldTint = when {
        !settings.adBlockerEnabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        isAllowlisted -> AmberWarningLight
        else -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Ad-Blocker Shield Button with Live Counter Badge
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onOpenShield)
                        .padding(6.dp)
                        .testTag("ad_shield_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = stringResource(R.string.ad_shield_cd),
                        tint = shieldTint,
                        modifier = Modifier.size(22.dp),
                    )
                    if (settings.adBlockerEnabled && tab.blockedCountOnPage > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondary)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = if (tab.blockedCountOnPage > 99) "99+" else tab.blockedCountOnPage.toString(),
                                color = MaterialTheme.colorScheme.onSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 10.sp,
                            )
                        }
                    }
                }

                // Chrome-style Pill URL / Search Omnibox
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .border(
                            width = if (isFocused) 1.5.dp else 1.dp,
                            color = if (isFocused) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            },
                            shape = RoundedCornerShape(22.dp),
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val securityIcon = when {
                        tab.isIncognito -> Icons.Rounded.VisibilityOff
                        tab.isHomePage -> Icons.Rounded.Search
                        tab.isSecure -> Icons.Rounded.Lock
                        else -> Icons.Rounded.LockOpen
                    }
                    val securityTint = when {
                        tab.isIncognito -> MaterialTheme.colorScheme.tertiary
                        tab.isHomePage -> MaterialTheme.colorScheme.onSurfaceVariant
                        tab.isSecure -> MaterialTheme.colorScheme.secondary
                        else -> AmberWarningLight
                    }
                    val securityDesc = when {
                        tab.isIncognito -> stringResource(R.string.incognito_badge)
                        tab.isHomePage -> stringResource(R.string.url_bar_hint)
                        tab.isSecure -> stringResource(R.string.secure_connection)
                        else -> stringResource(R.string.insecure_connection)
                    }

                    Icon(
                        imageVector = securityIcon,
                        contentDescription = securityDesc,
                        tint = securityTint,
                        modifier = Modifier.size(16.dp),
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (textValue.isEmpty()) {
                            Text(
                                text = stringResource(R.string.url_bar_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        BasicTextField(
                            value = textValue,
                            onValueChange = { textValue = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = if (!isFocused && !tab.isHomePage) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Go,
                                keyboardType = KeyboardType.Uri,
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    focusManager.clearFocus()
                                    onSubmitUrl(textValue)
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    isFocused = focusState.isFocused
                                }
                                .testTag("url_input"),
                        )
                    }

                    if (isFocused && textValue.isNotEmpty()) {
                        IconButton(
                            onClick = { textValue = "" },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("clear_url_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.clear_url),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else if (!tab.isHomePage) {
                        IconButton(
                            onClick = onRefreshOrStop,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("refresh_stop_button"),
                        ) {
                            Icon(
                                imageVector = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                contentDescription = stringResource(
                                    if (tab.isLoading) R.string.stop_loading else R.string.refresh_page,
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                // Chrome-style Tabs Switcher Button with Tab Count
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onOpenTabs)
                        .padding(6.dp)
                        .testTag("top_tabs_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.onSurface,
                                shape = RoundedCornerShape(6.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (tabCount > 99) "99" else tabCount.toString(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 12.sp,
                        )
                    }
                }

                // Chrome-style Three-Dots Overflow Menu Button
                Box {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { menuExpanded = true }
                            .padding(6.dp)
                            .testTag("top_menu_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.menu_more_cd),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                        if (activeDownloadsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        val canGoBack = tab.canGoBack || !tab.isHomePage
                        val canGoForward = tab.canGoForward

                        // Quick Chrome-style Navigation Icon Strip at top of menu
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    onBack()
                                },
                                enabled = canGoBack,
                                modifier = Modifier.testTag("menu_back_item"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.nav_back),
                                )
                            }

                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    onForward()
                                },
                                enabled = canGoForward,
                                modifier = Modifier.testTag("menu_forward_item"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = stringResource(R.string.nav_forward),
                                )
                            }

                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    onHome()
                                },
                                modifier = Modifier.testTag("menu_home_item"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Home,
                                    contentDescription = stringResource(R.string.nav_home),
                                )
                            }

                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    onToggleBookmark()
                                },
                                enabled = !tab.isHomePage,
                                modifier = Modifier.testTag("menu_bookmark_toggle_item"),
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = stringResource(
                                        if (isBookmarked) R.string.remove_bookmark else R.string.add_bookmark,
                                    ),
                                    tint = if (isBookmarked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }

                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    onShareLink()
                                },
                                enabled = !tab.isHomePage,
                                modifier = Modifier.testTag("menu_share_link_item"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.share_link),
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_incognito_tab)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onNewIncognitoTab()
                            },
                            modifier = Modifier.testTag("menu_incognito_tab_item"),
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.desktop_mode_menu_label)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DesktopWindows,
                                    contentDescription = null,
                                    tint = if (tab.isDesktopMode) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = if (tab.isDesktopMode) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = if (tab.isDesktopMode) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleDesktopMode()
                            },
                            modifier = Modifier.testTag("menu_desktop_mode_item"),
                        )

                        if (!tab.isHomePage) {
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.force_open_video_player),
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (tab.detectedVideos.isNotEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                            ) {
                                                Text(
                                                    text = tab.detectedVideos.size.toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                            }
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onForceOpenVideoPlayer()
                                },
                                modifier = Modifier.testTag("menu_force_open_player_item"),
                            )

                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.find_in_page)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FindInPage,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onFindInPage()
                                },
                                modifier = Modifier.testTag("menu_find_in_page_item"),
                            )

                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.reader_view)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Article,
                                        contentDescription = null,
                                        tint = if (tab.isReaderMode) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = if (tab.isReaderMode) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = if (tab.isReaderMode) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleReaderMode()
                                },
                                modifier = Modifier.testTag("menu_reader_view_item"),
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (tab.isAudioMuted) R.string.menu_unmute_audio else R.string.menu_mute_audio,
                                        ),
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (tab.isAudioMuted) {
                                            Icons.AutoMirrored.Rounded.VolumeUp
                                        } else {
                                            Icons.AutoMirrored.Rounded.VolumeOff
                                        },
                                        contentDescription = null,
                                        tint = if (tab.isAudioMuted) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = if (tab.isAudioMuted) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = if (tab.isAudioMuted) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleMuteAudio()
                                },
                                modifier = Modifier.testTag("menu_mute_audio_item"),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.reload_without_cache)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Cached,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onReloadWithoutCache()
                                },
                                modifier = Modifier.testTag("menu_reload_no_cache_item"),
                            )
                        }

                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(stringResource(R.string.nav_downloads))
                                    if (activeDownloadsCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.tertiary)
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = activeDownloadsCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiary,
                                            )
                                        }
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenDownloads()
                            },
                            modifier = Modifier.testTag("menu_downloads_item"),
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_bookmarks)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Bookmarks,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenBookmarks()
                            },
                            modifier = Modifier.testTag("menu_bookmarks_item"),
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_history)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenHistory()
                            },
                            modifier = Modifier.testTag("menu_history_item"),
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_settings)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenSettings()
                            },
                            modifier = Modifier.testTag("menu_settings_item"),
                        )
                    }
                }
            }

            // Loading progress indicator
            val animatedProgress by animateFloatAsState(
                targetValue = (tab.progress.coerceIn(0, 100)) / 100f,
                label = "page_progress",
            )
            AnimatedVisibility(visible = tab.isLoading) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}
