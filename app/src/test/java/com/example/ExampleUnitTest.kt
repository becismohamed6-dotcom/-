package com.example

import com.example.data.AdBlockerEngine
import com.example.data.VideoSnifferEngine
import com.example.model.AppLanguage
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DownloadLocationPreset
import com.example.model.DownloadStatus
import com.example.model.SearchEngine
import com.example.data.HistoryBookmarksRepository
import com.example.model.BookmarkItem
import com.example.model.HistoryEntry
import com.example.model.MainDestination
import com.example.model.ThemeMode
import com.example.ui.player.formatPlayerDuration
import com.example.util.UrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `ad blocker matches known ad domains and subdomains`() {
        assertTrue(AdBlockerEngine.isHostBlocked("doubleclick.net"))
        assertTrue(AdBlockerEngine.isHostBlocked("pagead2.googlesyndication.com"))
        assertTrue(AdBlockerEngine.isHostBlocked("trc.taboola.com"))
        assertFalse(AdBlockerEngine.isHostBlocked("wikipedia.org"))
        assertFalse(AdBlockerEngine.isHostBlocked("github.com"))
    }

    @Test
    fun `ad blocker handles null and malformed inputs safely without throwing`() {
        assertFalse(AdBlockerEngine.isHostBlocked(null))
        assertFalse(AdBlockerEngine.isHostBlocked(""))
        assertFalse(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = null,
                pageHost = null,
                adBlockerEnabled = true,
                allowlistedHosts = emptySet(),
            ),
        )
        assertFalse(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "not a valid uri :// ???",
                pageHost = "example.com",
                adBlockerEnabled = true,
                allowlistedHosts = emptySet(),
            ),
        )
    }

    @Test
    fun `video sniffer handles null and blob inputs safely`() {
        assertNull(VideoSnifferEngine.inspectNetworkRequest(null, null))
        assertNull(VideoSnifferEngine.inspectNetworkRequest("blob:https://example.com/123", "Video"))
        assertNull(VideoSnifferEngine.fromDomVideo(null, null, null))
    }

    @Test
    fun `ad blocker allowlist matches host and subdomains`() {
        val allowlist = setOf("example.com")
        assertTrue(AdBlockerEngine.isSiteAllowlisted("example.com", allowlist))
        assertTrue(AdBlockerEngine.isSiteAllowlisted("news.example.com", allowlist))
        assertFalse(AdBlockerEngine.isSiteAllowlisted("other.com", allowlist))
    }

    @Test
    fun `url utils formats byte sizes and detects https`() {
        assertEquals("1.0 KB", UrlUtils.formatBytes(1024))
        assertEquals("2.0 MB", UrlUtils.formatBytes(2 * 1024 * 1024))
        assertTrue(UrlUtils.isHttpsUrl("https://example.com"))
        assertFalse(UrlUtils.isHttpsUrl("http://example.com"))
    }

    @Test
    fun `browser model enum keys and popup defaults are valid`() {
        assertEquals(ThemeMode.DARK, ThemeMode.fromKey("dark"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromCode("ar"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("en"))
        assertEquals(SearchEngine.DUCKDUCKGO, SearchEngine.fromKey("duckduckgo"))
        assertEquals(DownloadLocationPreset.MOVIES_SUPER_BROWSER, DownloadLocationPreset.fromKey("movies"))
        assertTrue(BrowserSettings().askBeforePopups)
        assertTrue(MainDestination.entries.contains(MainDestination.BOOKMARKS))
        assertTrue(MainDestination.entries.contains(MainDestination.HISTORY))
    }

    @Test
    fun `url utils formats eta and detects download links`() {
        assertEquals("--:--", UrlUtils.formatEta(-1L))
        assertEquals("00:45", UrlUtils.formatEta(45L))
        assertEquals("01:15", UrlUtils.formatEta(75L))
        assertEquals("1:01:05", UrlUtils.formatEta(3665L))

        assertTrue(UrlUtils.isLikelyDownloadUrl("https://example.com/files/sample.mp4"))
        assertTrue(UrlUtils.isLikelyDownloadUrl("https://cdn.example.com/release/app-debug.apk?v=2"))
        assertTrue(UrlUtils.isLikelyDownloadUrl("https://example.com/export?id=9&download=1"))
        assertFalse(UrlUtils.isLikelyDownloadUrl("https://example.com/articles/hello-world"))
        assertFalse(UrlUtils.isLikelyDownloadUrl("javascript:void(0)"))
    }

    @Test
    fun `incognito tab defaults paused download status and player duration formatter`() {
        assertFalse(BrowserTab().isIncognito)
        assertTrue(BrowserTab(isIncognito = true).isIncognito)
        assertEquals(DownloadStatus.PAUSED, DownloadStatus.valueOf("PAUSED"))
        assertEquals("00:00", formatPlayerDuration(0L))
        assertEquals("01:15", formatPlayerDuration(75_000L))
        assertEquals("1:01:05", formatPlayerDuration(3_665_000L))
    }

    @Test
    fun `history and bookmark helpers normalize deduplicate and toggle cleanly`() {
        assertTrue(HistoryBookmarksRepository.isTrackableWebUrl("https://example.com"))
        assertFalse(HistoryBookmarksRepository.isTrackableWebUrl("about:home"))
        assertEquals("https://example.com", HistoryBookmarksRepository.normalizeUrl("https://example.com/"))

        val initialHistory = listOf(HistoryEntry(title = "Old", url = "https://example.com", visitedAtMs = 100L))
        val dedupedHistory = HistoryBookmarksRepository.addHistoryEntry(
            existing = initialHistory,
            title = "Example Site",
            url = "https://example.com",
            timestampMs = 200L,
        )
        assertEquals(1, dedupedHistory.size)
        assertEquals("Example Site", dedupedHistory.first().title)

        val (addedList, wasAdded) = HistoryBookmarksRepository.toggleBookmarkInList(
            existing = emptyList<BookmarkItem>(),
            title = "Example",
            url = "https://example.com/",
            timestampMs = 300L,
        )
        assertTrue(wasAdded)
        assertEquals(1, addedList.size)

        val (removedList, wasAddedAgain) = HistoryBookmarksRepository.toggleBookmarkInList(
            existing = addedList,
            title = "Example",
            url = "https://example.com",
            timestampMs = 400L,
        )
        assertFalse(wasAddedAgain)
        assertTrue(removedList.isEmpty())
    }
}
