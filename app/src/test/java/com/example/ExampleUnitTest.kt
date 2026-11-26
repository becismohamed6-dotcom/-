package com.example

import com.example.data.AdBlockerEngine
import com.example.data.HistoryBookmarksRepository
import com.example.data.PlaybackPositionRepository
import com.example.data.VideoSnifferEngine
import com.example.model.AppLanguage
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DnsPreset
import com.example.model.DownloadLocationPreset
import com.example.model.DownloadStatus
import com.example.model.FindInPageState
import com.example.model.HistoryEntry
import com.example.model.MainDestination
import com.example.model.ReaderArticle
import com.example.model.SearchEngine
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

    @Test
    fun `speed formatting and video file classification work accurately`() {
        assertEquals("0 KB/s", UrlUtils.formatSpeed(0L))
        assertEquals("0 KB/s", UrlUtils.formatSpeed(-100L))
        assertEquals("512 B/s", UrlUtils.formatSpeed(512L))
        assertEquals("2.0 MB/s", UrlUtils.formatSpeed(2 * 1024 * 1024L))

        assertTrue(UrlUtils.isVideoFileNameOrMime("movie.mp4", "application/octet-stream"))
        assertTrue(UrlUtils.isVideoFileNameOrMime("clip", "video/webm"))
        assertTrue(UrlUtils.isVideoFileNameOrMime("stream.m3u8", "application/x-mpegURL"))
        assertFalse(UrlUtils.isVideoFileNameOrMime("manual.pdf", "application/pdf"))
        assertFalse(UrlUtils.isVideoFileNameOrMime("archive.zip", "application/zip"))
    }

    @Test
    fun `restricted video platform detection and player resume thresholds work`() {
        assertTrue(VideoSnifferEngine.isRestrictedVideoPlatform("https://m.youtube.com/watch?v=123"))
        assertTrue(VideoSnifferEngine.isRestrictedVideoPlatform("https://youtu.be/abc123"))
        assertTrue(VideoSnifferEngine.isRestrictedVideoPlatform("https://www.netflix.com/title/1"))
        assertFalse(VideoSnifferEngine.isRestrictedVideoPlatform("https://archive.org/details/sample"))
        assertFalse(VideoSnifferEngine.isRestrictedVideoPlatform(null))

        assertFalse(PlaybackPositionRepository.shouldOfferResume(2_000L, 120_000L))
        assertTrue(PlaybackPositionRepository.shouldOfferResume(18_000L, 120_000L))
        assertFalse(PlaybackPositionRepository.shouldOfferResume(117_000L, 120_000L))
        assertTrue(PlaybackPositionRepository.shouldOfferResume(25_000L, 0L))
    }

    @Test
    fun `dns presets find state and reader article models have valid defaults`() {
        assertEquals(DnsPreset.CLOUDFLARE, DnsPreset.fromKey("cloudflare"))
        assertEquals(DnsPreset.ADGUARD, DnsPreset.fromKey("adguard"))
        assertEquals(DnsPreset.CLOUDFLARE, DnsPreset.fromKey("unknown"))

        val defaults = BrowserSettings()
        assertFalse(defaults.customDnsEnabled)
        assertEquals("1.1.1.1", defaults.customDnsAddress)

        val find = FindInPageState(visible = true, query = "kotlin", activeMatch = 2, totalMatches = 5)
        assertTrue(find.visible)
        assertEquals(5, find.totalMatches)

        val article = ReaderArticle(
            title = "Test",
            byline = "Author",
            siteHost = "example.com",
            paragraphs = listOf("First paragraph."),
        )
        assertEquals(1, article.paragraphs.size)
    }

    @Test
    fun `ad url filter blocks video ads and avoids false positives`() {
        assertTrue(AdBlockerEngine.isAdUrl("https://imasdk.googleapis.com/js/sdkloader/ima3.js"))
        assertTrue(AdBlockerEngine.isAdUrl("https://pubads.g.doubleclick.net/gampad/ads?sz=640x480"))
        assertTrue(AdBlockerEngine.isAdUrl("https://cdn.connatix.com/video/clip.mp4"))
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/ads/preroll_promo.mp4"))
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/ad/spot1.mp4"))
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/stream/midroll.m3u8"))
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/vast/tag.mp4"))
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/pop/banner.mp4"))
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/watch?ad_slot=top"))

        assertFalse(AdBlockerEngine.isAdUrl("https://cdn.example.com/downloads/adaptive_stream.m3u8"))
        assertFalse(AdBlockerEngine.isAdUrl("https://cdn.example.com/uploads/badminton_match.mp4"))
        assertFalse(AdBlockerEngine.isAdUrl("https://media.example.org/movies/sample_1080p.mp4"))
        assertFalse(AdBlockerEngine.isAdUrl(null))
    }

    @Test
    fun `video sniffer rejects ad urls and tiny clips and prioritizes real content videos`() {
        assertNull(
            VideoSnifferEngine.inspectNetworkRequest(
                "https://pubads.g.doubleclick.net/video/preroll.mp4",
                "Movie",
            ),
        )
        assertNull(
            VideoSnifferEngine.fromDomVideo(
                url = "https://cdn.example.com/ads/sponsor_clip.mp4",
                pageTitle = "Sponsor",
                mimeHint = "video/mp4",
                videoWidth = 1280,
                videoHeight = 720,
                durationSec = 30.0,
                isActivelyPlaying = true,
            ),
        )
        assertNull(
            VideoSnifferEngine.fromDomVideo(
                url = "https://cdn.example.com/ui/tiny_loop.mp4",
                pageTitle = "Tiny",
                mimeHint = "video/mp4",
                videoWidth = 100,
                videoHeight = 80,
                durationSec = 10.0,
                isActivelyPlaying = false,
            ),
        )

        val smallPausedClip = VideoSnifferEngine.fromDomVideo(
            url = "https://cdn.example.com/preview/teaser.mp4",
            pageTitle = "Teaser",
            mimeHint = "video/mp4",
            videoWidth = 200,
            videoHeight = 120,
            durationSec = 12.0,
            isActivelyPlaying = false,
        )
        val mainFeature = VideoSnifferEngine.fromDomVideo(
            url = "https://cdn.example.com/movies/feature_1080p.mp4",
            pageTitle = "Feature Film",
            mimeHint = "video/mp4",
            videoWidth = 1920,
            videoHeight = 1080,
            durationSec = 420.0,
            isActivelyPlaying = true,
        )
        val networkTrailer = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/streams/trailer.m3u8",
            pageTitle = "Trailer",
        )

        val prioritized = VideoSnifferEngine.prioritizeVideos(
            listOfNotNull(smallPausedClip, networkTrailer, mainFeature),
        )
        assertTrue(prioritized.isNotEmpty())
        assertEquals("https://cdn.example.com/movies/feature_1080p.mp4", prioritized.first().url)
        assertFalse(prioritized.any { it.url == "https://cdn.example.com/preview/teaser.mp4" })

        val best = VideoSnifferEngine.selectBestPlayableVideo(
            listOfNotNull(smallPausedClip, networkTrailer, mainFeature),
        )
        assertEquals("https://cdn.example.com/movies/feature_1080p.mp4", best?.url)
    }

    @Test
    fun `blob and restricted streams stay playable without enabling downloads`() {
        assertTrue(AdBlockerEngine.isAdUrl("https://video.example.com/postroll/promo.mp4"))
        assertTrue(AdBlockerEngine.isAdUrl("https://cdn.example.com/play?adurl=https://ad.example.com"))
        assertTrue(AdBlockerEngine.isAdUrl("https://cdn.example.com/play?ad_tag=vast"))

        assertFalse(VideoSnifferEngine.isGenuineDownloadableVideoUrl("blob:https://example.com/1234", "https://example.com/watch"))
        assertFalse(VideoSnifferEngine.isGenuineDownloadableVideoUrl("https://cdn.example.com/ads/preroll.mp4", "https://example.com/watch"))
        assertFalse(VideoSnifferEngine.isGenuineDownloadableVideoUrl("https://cdn.example.com/video.mp4", "https://www.youtube.com/watch?v=123"))
        assertTrue(VideoSnifferEngine.isGenuineDownloadableVideoUrl("https://cdn.example.com/movies/episode.mp4", "https://example.org/watch"))

        // Tiny non-playing blob is ignored
        assertNull(
            VideoSnifferEngine.fromDomVideo(
                url = "blob:https://example.com/tiny-ad",
                pageTitle = "Tiny",
                mimeHint = "video/mp4",
                videoWidth = 100,
                videoHeight = 80,
                durationSec = 5.0,
                isActivelyPlaying = false,
                pageUrl = "https://example.com/watch",
            ),
        )

        // Real playing/large blob stream is captured as playable but non-downloadable
        val blobVideo = VideoSnifferEngine.fromDomVideo(
            url = "blob:https://example.com/main-stream",
            pageTitle = "Main Stream",
            mimeHint = "video/mp4",
            videoWidth = 1280,
            videoHeight = 720,
            durationSec = 300.0,
            isActivelyPlaying = true,
            pageUrl = "https://example.com/watch",
        )
        assertTrue(blobVideo != null)
        assertTrue(blobVideo!!.isBlobStream)
        assertFalse(blobVideo.isDownloadable)
        assertEquals("https://example.com/watch", blobVideo.pageUrl)

        // When only blob exists, selectBestPlayableVideo returns it
        assertEquals(blobVideo.url, VideoSnifferEngine.selectBestPlayableVideo(listOf(blobVideo))?.url)

        // When a real HTTP/HLS stream also exists, direct stream wins over blob
        val hlsStream = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/live/master.m3u8",
            pageTitle = "Main Stream",
            pageUrl = "https://example.com/watch",
        )!!
        val bestWhenBothPresent = VideoSnifferEngine.selectBestPlayableVideo(listOf(blobVideo, hlsStream))
        assertEquals(hlsStream.url, bestWhenBothPresent?.url)
        assertTrue(bestWhenBothPresent!!.isDownloadable)
    }
}
