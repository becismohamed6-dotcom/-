package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CustomDnsResolver
import com.example.model.AppLanguage
import com.example.model.BrowserSettings
import com.example.model.DnsPreset
import com.example.model.DnsTestStatus
import com.example.model.DownloadLocationPreset
import com.example.model.SearchEngine
import com.example.model.ThemeMode
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    dnsTestStatus: DnsTestStatus,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleAdBlocker: (Boolean) -> Unit,
    onToggleVideoDownloader: (Boolean) -> Unit,
    onToggleBlockPopups: (Boolean) -> Unit,
    onToggleAskBeforePopups: (Boolean) -> Unit,
    onToggleDesktopDefault: (Boolean) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectDownloadPreset: (DownloadLocationPreset) -> Unit,
    onPickCustomFolder: () -> Unit,
    onToggleCustomDns: (Boolean) -> Unit,
    onSelectDnsPreset: (DnsPreset) -> Unit,
    onSaveCustomDnsAddress: (String) -> Unit,
    onTestCustomDns: () -> Unit,
    onRemoveAllowlistedHost: (String) -> Unit,
    onClearBrowsingData: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    var showAllowlistDialog by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    var dnsAddressDraft by remember(settings.customDnsAddress) {
        mutableStateOf(settings.customDnsAddress)
    }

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
                    modifier = Modifier.testTag("settings_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.nav_back),
                    )
                }
                Text(
                    text = stringResource(R.string.settings_title),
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Appearance & Language
            item {
                SettingsSectionCard(title = stringResource(R.string.section_appearance)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.theme_setting_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = settings.themeMode == ThemeMode.SYSTEM,
                                onClick = { onSelectTheme(ThemeMode.SYSTEM) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.SettingsBrightness, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(stringResource(R.string.theme_system)) },
                                modifier = Modifier.testTag("theme_system_chip"),
                            )
                            FilterChip(
                                selected = settings.themeMode == ThemeMode.LIGHT,
                                onClick = { onSelectTheme(ThemeMode.LIGHT) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.LightMode, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(stringResource(R.string.theme_light)) },
                                modifier = Modifier.testTag("theme_light_chip"),
                            )
                            FilterChip(
                                selected = settings.themeMode == ThemeMode.DARK,
                                onClick = { onSelectTheme(ThemeMode.DARK) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(stringResource(R.string.theme_dark)) },
                                modifier = Modifier.testTag("theme_dark_chip"),
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.language_setting_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilterChip(
                                selected = settings.language == AppLanguage.ARABIC,
                                onClick = { onSelectLanguage(AppLanguage.ARABIC) },
                                label = { Text(stringResource(R.string.language_arabic)) },
                                modifier = Modifier.testTag("language_arabic_chip"),
                            )
                            FilterChip(
                                selected = settings.language == AppLanguage.ENGLISH,
                                onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
                                label = { Text(stringResource(R.string.language_english)) },
                                modifier = Modifier.testTag("language_english_chip"),
                            )
                        }
                    }
                }
            }

            // 2. Ad Blocker & Privacy
            item {
                SettingsSectionCard(title = stringResource(R.string.section_privacy)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Shield,
                            title = stringResource(R.string.enable_ad_blocker),
                            subtitle = stringResource(R.string.enable_ad_blocker_desc),
                            checked = settings.adBlockerEnabled,
                            onCheckedChange = onToggleAdBlocker,
                            testTag = "settings_adblock_switch",
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.HelpOutline,
                            title = stringResource(R.string.ask_before_popups),
                            subtitle = stringResource(R.string.ask_before_popups_desc),
                            checked = settings.askBeforePopups,
                            onCheckedChange = onToggleAskBeforePopups,
                            testTag = "settings_ask_popup_switch",
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.Block,
                            title = stringResource(R.string.block_popups),
                            subtitle = stringResource(R.string.block_popups_desc),
                            checked = settings.blockPopups,
                            onCheckedChange = onToggleBlockPopups,
                            testTag = "settings_popup_switch",
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAllowlistDialog = true }
                                .padding(vertical = 4.dp)
                                .testTag("manage_allowlist_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.allowlisted_sites_title),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.allowlisted_sites_count,
                                            settings.allowlistedHosts.size,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.search_engine_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SearchEngine.entries.forEach { engine ->
                                FilterChip(
                                    selected = settings.searchEngine == engine,
                                    onClick = { onSelectSearchEngine(engine) },
                                    label = { Text(engine.displayName) },
                                    modifier = Modifier.testTag("search_engine_${engine.key}"),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.Dns,
                            title = stringResource(R.string.custom_dns_title),
                            subtitle = stringResource(R.string.custom_dns_desc),
                            checked = settings.customDnsEnabled,
                            onCheckedChange = onToggleCustomDns,
                            testTag = "settings_custom_dns_switch",
                        )

                        if (settings.customDnsEnabled) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DnsPreset.entries.forEach { preset ->
                                    val labelText = if (preset == DnsPreset.CUSTOM) {
                                        stringResource(R.string.custom_dns_preset_custom)
                                    } else {
                                        preset.displayName
                                    }
                                    FilterChip(
                                        selected = settings.dnsPreset == preset,
                                        onClick = { onSelectDnsPreset(preset) },
                                        label = { Text(labelText) },
                                        modifier = Modifier.testTag("dns_preset_${preset.key}"),
                                    )
                                }
                            }

                            val isDnsInputValid = dnsAddressDraft.isBlank() ||
                                CustomDnsResolver.isValidDnsInput(dnsAddressDraft)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = dnsAddressDraft,
                                    onValueChange = { dnsAddressDraft = it },
                                    singleLine = true,
                                    isError = !isDnsInputValid,
                                    label = { Text(stringResource(R.string.custom_dns_address_label)) },
                                    placeholder = { Text(stringResource(R.string.custom_dns_address_hint)) },
                                    supportingText = if (!isDnsInputValid) {
                                        { Text(stringResource(R.string.custom_dns_invalid_msg)) }
                                    } else {
                                        null
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("custom_dns_address_input"),
                                )
                                Button(
                                    onClick = { onSaveCustomDnsAddress(dnsAddressDraft) },
                                    enabled = dnsAddressDraft.isNotBlank() && isDnsInputValid,
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .testTag("save_custom_dns_button"),
                                ) {
                                    Text(stringResource(R.string.save))
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onTestCustomDns,
                                    enabled = !dnsTestStatus.isTesting,
                                    modifier = Modifier.testTag("test_custom_dns_button"),
                                ) {
                                    if (dnsTestStatus.isTesting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.custom_dns_testing))
                                    } else {
                                        Text(stringResource(R.string.custom_dns_test_btn))
                                    }
                                }
                            }

                            if (!dnsTestStatus.isTesting && dnsTestStatus.lastSuccess != null) {
                                val isOk = dnsTestStatus.lastSuccess == true
                                val statusText = if (isOk) {
                                    stringResource(
                                        R.string.custom_dns_status_ok,
                                        dnsTestStatus.providerSummary,
                                        dnsTestStatus.latencyMs.coerceAtLeast(1L),
                                        dnsTestStatus.resolvedIps.joinToString(", ").ifBlank { "OK" },
                                    )
                                } else {
                                    stringResource(
                                        R.string.custom_dns_status_fail,
                                        dnsTestStatus.errorMessage ?: "Error",
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isOk) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("custom_dns_status_card"),
                                ) {
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                        ),
                                        color = if (isOk) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        },
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }

                            Text(
                                text = stringResource(R.string.custom_dns_webview_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 3. Video & Downloads
            item {
                SettingsSectionCard(title = stringResource(R.string.section_media_downloads)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.VideoLibrary,
                            title = stringResource(R.string.enable_video_downloader),
                            subtitle = stringResource(R.string.enable_video_downloader_desc),
                            checked = settings.videoDownloaderEnabled,
                            onCheckedChange = onToggleVideoDownloader,
                            testTag = "settings_video_downloader_switch",
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.DesktopWindows,
                            title = stringResource(R.string.default_desktop_mode),
                            subtitle = stringResource(R.string.default_desktop_mode_desc),
                            checked = settings.desktopModeDefault,
                            onCheckedChange = onToggleDesktopDefault,
                            testTag = "settings_desktop_default_switch",
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Text(
                            text = stringResource(R.string.download_path_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = settings.downloadLocationPreset == DownloadLocationPreset.PUBLIC_DOWNLOADS,
                                onClick = { onSelectDownloadPreset(DownloadLocationPreset.PUBLIC_DOWNLOADS) },
                                label = { Text(stringResource(R.string.preset_downloads)) },
                                modifier = Modifier.testTag("preset_downloads_chip"),
                            )
                            FilterChip(
                                selected = settings.downloadLocationPreset == DownloadLocationPreset.MOVIES_SUPER_BROWSER,
                                onClick = { onSelectDownloadPreset(DownloadLocationPreset.MOVIES_SUPER_BROWSER) },
                                label = { Text(stringResource(R.string.preset_movies)) },
                                modifier = Modifier.testTag("preset_movies_chip"),
                            )
                            FilterChip(
                                selected = settings.downloadLocationPreset == DownloadLocationPreset.DOCUMENTS_SUPER_BROWSER,
                                onClick = { onSelectDownloadPreset(DownloadLocationPreset.DOCUMENTS_SUPER_BROWSER) },
                                label = { Text(stringResource(R.string.preset_documents)) },
                                modifier = Modifier.testTag("preset_documents_chip"),
                            )
                        }

                        if (settings.downloadLocationPreset == DownloadLocationPreset.CUSTOM_SAF &&
                            !settings.customDownloadDisplayName.isNullOrBlank()
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.custom_folder_label,
                                    settings.customDownloadDisplayName,
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        OutlinedButton(
                            onClick = onPickCustomFolder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("choose_custom_folder_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.choose_custom_folder))
                        }
                    }
                }
            }

            // 4. Storage & Cache
            item {
                SettingsSectionCard(title = stringResource(R.string.section_data)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showClearDataConfirm = true }
                            .padding(vertical = 4.dp)
                            .testTag("clear_browsing_data_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.clear_browsing_data),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                text = stringResource(R.string.clear_browsing_data_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAllowlistDialog) {
        AlertDialog(
            onDismissRequest = { showAllowlistDialog = false },
            title = { Text(stringResource(R.string.allowlisted_sites_title)) },
            text = {
                if (settings.allowlistedHosts.isEmpty()) {
                    Text(stringResource(R.string.allowlisted_sites_empty))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        settings.allowlistedHosts.sorted().forEach { host ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = host,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { onRemoveAllowlistedHost(host) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteForever,
                                        contentDescription = stringResource(R.string.remove_site),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllowlistDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            title = { Text(stringResource(R.string.clear_data_confirm_title)) },
            text = { Text(stringResource(R.string.clear_data_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDataConfirm = false
                        onClearBrowsingData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_clear_data_button"),
                ) {
                    Text(stringResource(R.string.clear_confirm_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
