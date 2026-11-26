package com.example.data

import android.content.Context
import com.example.model.AppLanguage
import com.example.model.BrowserSettings
import com.example.model.DnsPreset
import com.example.model.DownloadLocationPreset
import com.example.model.SearchEngine
import com.example.model.ThemeMode
import com.example.util.LocaleHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SettingsRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<BrowserSettings> = _settings.asStateFlow()

    private val _totalAdsBlocked = MutableStateFlow(prefs.getLong(KEY_TOTAL_ADS_BLOCKED, 0L))
    val totalAdsBlocked: StateFlow<Long> = _totalAdsBlocked.asStateFlow()

    private fun loadSettings(): BrowserSettings {
        val loadedDnsPreset = DnsPreset.fromKey(
            prefs.getString(KEY_DNS_PRESET, DnsPreset.CLOUDFLARE.key),
        )
        val savedDnsAddress = prefs.getString(KEY_CUSTOM_DNS_ADDRESS, null)
            ?.takeIf { it.isNotBlank() }
            ?: loadedDnsPreset.address.ifBlank { DnsPreset.CLOUDFLARE.address }
        return BrowserSettings(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key)),
            language = LocaleHelper.getSavedLanguage(context),
            adBlockerEnabled = prefs.getBoolean(KEY_AD_BLOCKER, true),
            videoDownloaderEnabled = prefs.getBoolean(KEY_VIDEO_DOWNLOADER, true),
            blockPopups = prefs.getBoolean(KEY_BLOCK_POPUPS, true),
            askBeforePopups = prefs.getBoolean(KEY_ASK_BEFORE_POPUPS, true),
            desktopModeDefault = prefs.getBoolean(KEY_DESKTOP_DEFAULT, false),
            searchEngine = SearchEngine.fromKey(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.GOOGLE.key)),
            downloadLocationPreset = DownloadLocationPreset.fromKey(
                prefs.getString(KEY_DOWNLOAD_PRESET, DownloadLocationPreset.PUBLIC_DOWNLOADS.key),
            ),
            customDownloadTreeUri = prefs.getString(KEY_CUSTOM_DOWNLOAD_URI, null),
            customDownloadDisplayName = prefs.getString(KEY_CUSTOM_DOWNLOAD_NAME, null),
            allowlistedHosts = prefs.getStringSet(KEY_ALLOWLISTED_HOSTS, emptySet())?.toSet() ?: emptySet(),
            customDnsEnabled = prefs.getBoolean(KEY_CUSTOM_DNS_ENABLED, false),
            dnsPreset = loadedDnsPreset,
            customDnsAddress = savedDnsAddress,
            playerPlaybackSpeed = prefs.getFloat(KEY_PLAYER_SPEED, 1.0f).coerceIn(0.5f, 2.0f),
            playerAspectRatioIndex = prefs.getInt(KEY_PLAYER_ASPECT_INDEX, 0).coerceIn(0, 2),
            playerFullscreenPreferred = prefs.getBoolean(KEY_PLAYER_FULLSCREEN, true),
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _settings.update { it.copy(themeMode = mode) }
    }

    fun setLanguage(language: AppLanguage) {
        LocaleHelper.saveLanguage(context, language)
        _settings.update { it.copy(language = language) }
    }

    fun setAdBlockerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AD_BLOCKER, enabled).apply()
        _settings.update { it.copy(adBlockerEnabled = enabled) }
    }

    fun setVideoDownloaderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIDEO_DOWNLOADER, enabled).apply()
        _settings.update { it.copy(videoDownloaderEnabled = enabled) }
    }

    fun setBlockPopups(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_POPUPS, enabled).apply()
        _settings.update { it.copy(blockPopups = enabled) }
    }

    fun setAskBeforePopups(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ASK_BEFORE_POPUPS, enabled).apply()
        _settings.update { it.copy(askBeforePopups = enabled) }
    }

    fun setDesktopModeDefault(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DESKTOP_DEFAULT, enabled).apply()
        _settings.update { it.copy(desktopModeDefault = enabled) }
    }

    fun setSearchEngine(engine: SearchEngine) {
        prefs.edit().putString(KEY_SEARCH_ENGINE, engine.key).apply()
        _settings.update { it.copy(searchEngine = engine) }
    }

    fun setDownloadLocationPreset(preset: DownloadLocationPreset) {
        prefs.edit().putString(KEY_DOWNLOAD_PRESET, preset.key).apply()
        _settings.update { it.copy(downloadLocationPreset = preset) }
    }

    fun setCustomDownloadFolder(treeUri: String, displayName: String) {
        prefs.edit()
            .putString(KEY_DOWNLOAD_PRESET, DownloadLocationPreset.CUSTOM_SAF.key)
            .putString(KEY_CUSTOM_DOWNLOAD_URI, treeUri)
            .putString(KEY_CUSTOM_DOWNLOAD_NAME, displayName)
            .apply()
        _settings.update {
            it.copy(
                downloadLocationPreset = DownloadLocationPreset.CUSTOM_SAF,
                customDownloadTreeUri = treeUri,
                customDownloadDisplayName = displayName,
            )
        }
    }

    fun setCustomDnsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_DNS_ENABLED, enabled).apply()
        _settings.update { it.copy(customDnsEnabled = enabled) }
    }

    fun setDnsPreset(preset: DnsPreset) {
        val nextAddress = if (preset == DnsPreset.CUSTOM) {
            _settings.value.customDnsAddress
        } else {
            preset.address
        }
        prefs.edit()
            .putString(KEY_DNS_PRESET, preset.key)
            .putString(KEY_CUSTOM_DNS_ADDRESS, nextAddress)
            .apply()
        _settings.update {
            it.copy(
                dnsPreset = preset,
                customDnsAddress = nextAddress,
            )
        }
    }

    fun setCustomDnsAddress(address: String) {
        val trimmed = address.trim()
        val matchedPreset = DnsPreset.entries.firstOrNull {
            it != DnsPreset.CUSTOM && it.address.equals(trimmed, ignoreCase = true)
        } ?: DnsPreset.CUSTOM
        prefs.edit()
            .putString(KEY_DNS_PRESET, matchedPreset.key)
            .putString(KEY_CUSTOM_DNS_ADDRESS, trimmed)
            .apply()
        _settings.update {
            it.copy(
                dnsPreset = matchedPreset,
                customDnsAddress = trimmed,
            )
        }
    }

    fun toggleAllowlistHost(host: String) {
        val normalized = host.trim().lowercase().removePrefix("www.")
        if (normalized.isEmpty()) return
        val current = _settings.value.allowlistedHosts.toMutableSet()
        if (!current.add(normalized)) {
            current.remove(normalized)
        }
        prefs.edit().putStringSet(KEY_ALLOWLISTED_HOSTS, current).apply()
        _settings.update { it.copy(allowlistedHosts = current) }
    }

    fun removeAllowlistedHost(host: String) {
        val current = _settings.value.allowlistedHosts.toMutableSet()
        if (current.remove(host)) {
            prefs.edit().putStringSet(KEY_ALLOWLISTED_HOSTS, current).apply()
            _settings.update { it.copy(allowlistedHosts = current) }
        }
    }

    fun setPlayerPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_PLAYER_SPEED, clamped).apply()
        _settings.update { it.copy(playerPlaybackSpeed = clamped) }
    }

    fun setPlayerAspectRatioIndex(index: Int) {
        val clamped = index.coerceIn(0, 2)
        prefs.edit().putInt(KEY_PLAYER_ASPECT_INDEX, clamped).apply()
        _settings.update { it.copy(playerAspectRatioIndex = clamped) }
    }

    fun setPlayerFullscreenPreferred(fullscreen: Boolean) {
        prefs.edit().putBoolean(KEY_PLAYER_FULLSCREEN, fullscreen).apply()
        _settings.update { it.copy(playerFullscreenPreferred = fullscreen) }
    }

    fun incrementTotalAdsBlocked() {
        val updated = _totalAdsBlocked.value + 1L
        _totalAdsBlocked.value = updated
        if (updated % 5L == 0L || updated <= 10L) {
            prefs.edit().putLong(KEY_TOTAL_ADS_BLOCKED, updated).apply()
        }
    }

    fun flushStats() {
        prefs.edit().putLong(KEY_TOTAL_ADS_BLOCKED, _totalAdsBlocked.value).apply()
    }

    companion object {
        private const val PREFS_NAME = "super_browser_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_AD_BLOCKER = "ad_blocker_enabled"
        private const val KEY_VIDEO_DOWNLOADER = "video_downloader_enabled"
        private const val KEY_BLOCK_POPUPS = "block_popups"
        private const val KEY_ASK_BEFORE_POPUPS = "ask_before_popups"
        private const val KEY_DESKTOP_DEFAULT = "desktop_mode_default"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_DOWNLOAD_PRESET = "download_preset"
        private const val KEY_CUSTOM_DOWNLOAD_URI = "custom_download_uri"
        private const val KEY_CUSTOM_DOWNLOAD_NAME = "custom_download_name"
        private const val KEY_ALLOWLISTED_HOSTS = "allowlisted_hosts"
        private const val KEY_TOTAL_ADS_BLOCKED = "total_ads_blocked"
        private const val KEY_CUSTOM_DNS_ENABLED = "custom_dns_enabled"
        private const val KEY_DNS_PRESET = "dns_preset"
        private const val KEY_CUSTOM_DNS_ADDRESS = "custom_dns_address"
        private const val KEY_PLAYER_SPEED = "player_playback_speed"
        private const val KEY_PLAYER_ASPECT_INDEX = "player_aspect_ratio_index"
        private const val KEY_PLAYER_FULLSCREEN = "player_fullscreen_preferred"
    }
}
