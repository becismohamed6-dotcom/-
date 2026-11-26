package com.example

import com.example.data.AdBlockerEngine
import com.example.data.CustomDnsResolver
import com.example.data.HistoryBookmarksRepository
import com.example.data.HlsDownloadProtection
import com.example.data.HlsPlaylistParser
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
import com.example.model.VideoQualityVariant
import com.example.model.VideoRescanState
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

    @Test
    fun `hls playlist parser parses qualities resolves relative urls filters audio ads and detects live`() {
        val masterBody = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=854x480,CODECS="avc1.4d401f,mp4a.40.2"
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
            https://cdn.example.com/hls/720p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            1080p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            1080p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS="mp4a.40.2"
            audio/aac.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720
            https://pubads.g.doubleclick.net/ads/preroll.m3u8
        """.trimIndent()

        val result = HlsPlaylistParser.parseMasterPlaylist(
            masterUrl = "https://cdn.example.com/hls/master.m3u8",
            playlistBody = masterBody,
        )
        assertTrue(result.isMaster)
        assertFalse(result.isLive)
        assertEquals(4, result.variants.size)
        assertTrue(result.variants[0].isAutoMaster)
        assertEquals("Auto (Master)", result.variants[0].label)
        assertEquals("1080p", result.variants[1].label)
        assertEquals("https://cdn.example.com/hls/1080p/index.m3u8", result.variants[1].url)
        assertEquals("720p", result.variants[2].label)
        assertEquals("480p", result.variants[3].label)
        assertEquals("https://cdn.example.com/hls/low/index.m3u8", result.variants[3].url)

        val liveMediaPlaylist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg_101.ts
            #EXTINF:6.0,
            seg_102.ts
        """.trimIndent()
        val liveResult = HlsPlaylistParser.parseMasterPlaylist(
            masterUrl = "https://cdn.example.com/live/stream.m3u8",
            playlistBody = liveMediaPlaylist,
        )
        assertFalse(liveResult.isMaster)
        assertTrue(liveResult.isLive)
    }

    @Test
    fun `video sniffer excludes audio only streams labels hls qualities and detects live`() {
        assertTrue(VideoSnifferEngine.isAudioOnlyUrl("https://cdn.example.com/hls/audio_only.m3u8"))
        assertNull(VideoSnifferEngine.inspectNetworkRequest("https://cdn.example.com/hls/audio_only.m3u8", "Audio"))

        val masterHls = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/videos/master.m3u8",
            pageTitle = "Concert",
        )
        assertEquals("HLS • Auto", masterHls?.formatLabel)

        val hdHls = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/videos/stream_720p.m3u8",
            pageTitle = "Concert",
        )
        assertEquals("HLS • 720p", hdHls?.formatLabel)

        val liveDom = VideoSnifferEngine.fromDomVideo(
            url = "https://cdn.example.com/channel/live.m3u8",
            pageTitle = "News Live",
            mimeHint = "application/x-mpegURL",
            videoWidth = 1280,
            videoHeight = 720,
            durationSec = 0.0,
            isActivelyPlaying = true,
            isLive = true,
        )
        assertTrue(liveDom?.isLive == true)
        assertEquals("HLS • LIVE", liveDom?.formatLabel)

        val deduped = VideoSnifferEngine.prioritizeVideos(listOfNotNull(masterHls, masterHls?.copy(id = "dup")))
        assertEquals(1, deduped.size)
    }

    @Test
    fun `ad blocker redirect shield blocks popunder and hijack params safely`() {
        assertTrue(AdBlockerEngine.isHostBlocked("s.exosrv.com"))
        assertTrue(AdBlockerEngine.isHostBlocked("cdn.monetag.com"))
        assertTrue(
            AdBlockerEngine.isSuspiciousRedirectUrl(
                url = "https://tracker.other-site.com/out.php?clickid=123&redirect=https://promo.test",
                currentHost = "example.com",
            ),
        )
        assertFalse(
            AdBlockerEngine.isSuspiciousRedirectUrl(
                url = "https://example.com/watch/episode-2",
                currentHost = "example.com",
            ),
        )
    }

    @Test
    fun `custom dns resolver validates inputs routes transports and parses responses`() {
        assertTrue(CustomDnsResolver.isValidDnsInput("1.1.1.1"))
        assertTrue(CustomDnsResolver.isValidDnsInput("https://dns.google/resolve"))
        assertFalse(CustomDnsResolver.isValidDnsInput("not a valid dns !"))
        assertFalse(CustomDnsResolver.isValidDnsInput("999.1.1.1"))

        val cf = CustomDnsResolver.resolveActiveEndpoint(enabled = true, preset = DnsPreset.CLOUDFLARE, address = "1.1.1.1")
        assertEquals(CustomDnsResolver.TransportKind.DOH_JSON, cf.transport)

        val quad9 = CustomDnsResolver.resolveActiveEndpoint(enabled = true, preset = DnsPreset.QUAD9, address = "9.9.9.9")
        assertEquals(CustomDnsResolver.TransportKind.DOH_WIREFORMAT, quad9.transport)

        val customIp = CustomDnsResolver.resolveActiveEndpoint(enabled = true, preset = DnsPreset.CUSTOM, address = "4.2.2.1")
        assertEquals(CustomDnsResolver.TransportKind.UDP_53, customIp.transport)

        val parsedJson = CustomDnsResolver.parseDohJsonBody("""{"Status":0,"Answer":[{"name":"example.com","type":1,"TTL":300,"data":"93.184.216.34"}]}""")
        assertEquals(listOf("93.184.216.34"), parsedJson.mapNotNull { it.hostAddress })

        val queryPacket = CustomDnsResolver.buildDnsQueryPacket("example.com")
        assertTrue(queryPacket.size > 16)

        // Minimal synthetic DNS A-record response matching QDCOUNT=1, ANCOUNT=1 -> 93.184.216.34
        val responsePacket = byteArrayOf(
            0x12, 0x34, 0x81.toByte(), 0x80.toByte(),
            0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00,
            0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0x00,
            0x00, 0x01, 0x00, 0x01,
            0xC0.toByte(), 0x0C,
            0x00, 0x01, 0x00, 0x01,
            0x00, 0x00, 0x01, 0x2C,
            0x00, 0x04,
            93.toByte(), 184.toByte(), 216.toByte(), 34.toByte(),
        )
        val parsedWire = CustomDnsResolver.parseDnsAResponsePacket(responsePacket)
        assertEquals(listOf("93.184.216.34"), parsedWire.mapNotNull { it.hostAddress })
    }

    @Test
    fun `ad blocker third party scripts and floating player video filter work accurately`() {
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://cdn.thirdparty.net/scripts/popads.js?v=2",
                pageHost = "movies.example.org",
                adBlockerEnabled = true,
                allowlistedHosts = emptySet(),
            ),
        )
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://scripts.partner.io/clickunder.js",
                pageHost = "movies.example.org",
                adBlockerEnabled = true,
                allowlistedHosts = emptySet(),
            ),
        )
        assertTrue(
            AdBlockerEngine.isSuspiciousRedirectUrl(
                url = "https://promo.redirect.net/go?rd=https://spam.example&aff_id=99",
                currentHost = "movies.example.org",
            ),
        )

        val queryHls = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.org/play?id=42&format=m3u8",
            pageTitle = "Live Match",
            pageUrl = "https://movies.example.org/watch/42",
        )
        assertTrue(queryHls != null)
        assertTrue(queryHls!!.formatLabel.startsWith("HLS"))
        assertTrue(VideoSnifferEngine.isGenuineContentVideoForFloatingPlayer(queryHls, "movies.example.org"))

        val weakClip = VideoSnifferEngine.fromDomVideo(
            url = "https://movies.example.org/banner/hero_loop.mp4",
            pageTitle = "Banner",
            mimeHint = "video/mp4",
            videoWidth = 180,
            videoHeight = 100,
            durationSec = 8.0,
            isActivelyPlaying = false,
            pageUrl = "https://movies.example.org/",
        )
        assertFalse(VideoSnifferEngine.isGenuineContentVideoForFloatingPlayer(weakClip, "movies.example.org"))
        assertFalse(VideoSnifferEngine.isGenuineContentVideoForFloatingPlayer(null, "movies.example.org"))

        // Floating indicator MUST only show when tab is actively playing
        assertFalse(
            VideoSnifferEngine.shouldShowFloatingVideoIndicator(
                isTabActivelyPlaying = false,
                video = queryHls,
                pageHost = "movies.example.org",
            ),
        )
        assertTrue(
            VideoSnifferEngine.shouldShowFloatingVideoIndicator(
                isTabActivelyPlaying = true,
                video = queryHls,
                pageHost = "movies.example.org",
            ),
        )
        assertFalse(
            VideoSnifferEngine.shouldShowFloatingVideoIndicator(
                isTabActivelyPlaying = true,
                video = weakClip,
                pageHost = "movies.example.org",
            ),
        )
        val speedJs = VideoSnifferEngine.buildSetPlaybackSpeedJs(1.5f)
        assertTrue(speedJs.contains("playbackRate = 1.5"))
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("onPlaybackStopped"))

        // Display scale helpers (Fit / Fill / Zoom)
        assertTrue(VideoSnifferEngine.buildSetDisplayScaleJs(0).contains("contain"))
        assertTrue(VideoSnifferEngine.buildSetDisplayScaleJs(1).contains("fill"))
        assertTrue(VideoSnifferEngine.buildSetDisplayScaleJs(2).contains("cover"))

        // Request Referer/Origin/UA captured on sniffed streams
        val capturedHls = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.streamhost.org/hls/index.m3u8?token=abc",
            pageTitle = "Episode 1",
            pageUrl = "https://movies.example.org/watch/1",
            requestReferer = "https://embed.streamhost.org/e/123",
            requestOrigin = "https://embed.streamhost.org",
            requestUserAgent = "CustomAgent/1.0",
        )
        assertEquals("https://embed.streamhost.org/e/123", capturedHls?.requestReferer)
        assertEquals("https://embed.streamhost.org", capturedHls?.requestOrigin)
        assertEquals("CustomAgent/1.0", capturedHls?.requestUserAgent)

        // Strict active playback advance tracking and anti-hijack anchor/stub scripts
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("readyState >= 2"))
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("updateAdvanceState"))
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("requestVideoFrameCallback"))
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("onVideoFrameRendered"))
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("observeRoot"))
        assertTrue(VideoSnifferEngine.MANUAL_VIDEO_RESCAN_JS.contains("resetTicks"))
        assertTrue(VideoSnifferEngine.MANUAL_VIDEO_RESCAN_JS.contains("countVideos"))
        assertTrue(VideoSnifferEngine.MANUAL_VIDEO_RESCAN_JS.contains("JSON.stringify"))
        val initialRescan = VideoRescanState()
        assertFalse(initialRescan.isScanning)
        assertEquals(0, initialRescan.lastScanVideoCount)
        assertTrue(AdBlockerEngine.ANTI_HIJACK_JS.contains("createPopupDummyStub"))
        assertTrue(AdBlockerEngine.ANTI_HIJACK_JS.contains("HTMLAnchorElement.prototype.click"))
    }

    @Test
    fun `video sniffer rejects fragment and noise urls and collapses hls subvariants into master`() {
        assertTrue(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/hls/init.mp4"))
        assertTrue(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/hls/seg_12.mp4"))
        assertTrue(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/dash/chunk-3.m4s"))
        assertTrue(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/video.mp4?bytestart=0&byteend=100"))
        assertTrue(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/pixel/1x1.mp4"))

        assertFalse(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/movies/movie.mp4"))
        assertFalse(VideoSnifferEngine.isNoiseOrFragmentVideoUrl("https://cdn.example.com/hls/master.m3u8"))

        assertNull(VideoSnifferEngine.inspectNetworkRequest("https://cdn.example.com/hls/init.mp4", "Movie"))
        assertNull(VideoSnifferEngine.inspectNetworkRequest("https://cdn.example.com/video.mp4?bytestart=0&byteend=100", "Movie"))

        val master = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/hls/master.m3u8",
            pageTitle = "Feature",
            pageUrl = "https://movies.example.org/watch/1",
        )!!.copy(
            qualityVariants = listOf(
                VideoQualityVariant("Auto (Master)", "https://cdn.example.com/hls/master.m3u8", isAutoMaster = true),
                VideoQualityVariant("1080p", "https://cdn.example.com/hls/1080p/index.m3u8", resolutionHeight = 1080),
                VideoQualityVariant("720p", "https://cdn.example.com/hls/720p/index.m3u8", resolutionHeight = 720),
            ),
        )
        val subVariant720 = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/hls/720p/index.m3u8",
            pageTitle = "Feature",
            pageUrl = "https://movies.example.org/watch/1",
        )!!.copy(isActivelyPlaying = true)
        val subVariant1080 = VideoSnifferEngine.inspectNetworkRequest(
            url = "https://cdn.example.com/hls/1080p/index.m3u8",
            pageTitle = "Feature",
            pageUrl = "https://movies.example.org/watch/1",
        )!!

        val collapsed = VideoSnifferEngine.prioritizeVideos(listOf(subVariant720, subVariant1080, master))
        assertEquals(1, collapsed.size)
        assertEquals("https://cdn.example.com/hls/master.m3u8", collapsed.first().url)
        assertTrue(collapsed.first().isActivelyPlaying)
    }

    @Test
    fun `hls assessment classifies ts vod encrypted and live playlists accurately`() {
        val vodTsPlaylist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg_1.ts
            #EXTINF:6.0,
            seg_2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val vodResult = HlsPlaylistParser.assessPlaylistBody(
            playlistUrl = "https://cdn.example.com/hls/720p/index.m3u8",
            playlistBody = vodTsPlaylist,
        )
        assertEquals(HlsDownloadProtection.DOWNLOADABLE_TS, vodResult.status)
        assertEquals(
            listOf(
                "https://cdn.example.com/hls/720p/seg_1.ts",
                "https://cdn.example.com/hls/720p/seg_2.ts",
            ),
            vodResult.segmentUrls,
        )

        val encryptedPlaylist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-KEY:METHOD=AES-128,URI="https://cdn.example.com/key.bin"
            #EXTINF:6.0,
            seg_1.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val encryptedResult = HlsPlaylistParser.assessPlaylistBody(
            playlistUrl = "https://cdn.example.com/hls/enc.m3u8",
            playlistBody = encryptedPlaylist,
        )
        assertEquals(HlsDownloadProtection.ENCRYPTED_OR_PROTECTED, encryptedResult.status)

        val livePlaylist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg_101.ts
            #EXTINF:6.0,
            seg_102.ts
        """.trimIndent()
        val liveResult = HlsPlaylistParser.assessPlaylistBody(
            playlistUrl = "https://cdn.example.com/hls/live.m3u8",
            playlistBody = livePlaylist,
        )
        assertEquals(HlsDownloadProtection.LIVE_UNSUPPORTED, liveResult.status)
    }

    @Test
    fun `player preference defaults and throttled hooks are configured`() {
        val defaults = BrowserSettings()
        assertEquals(1.0f, defaults.playerPlaybackSpeed, 0.001f)
        assertEquals(0, defaults.playerAspectRatioIndex)
        assertTrue(defaults.playerFullscreenPreferred)

        assertTrue(AdBlockerEngine.ANTI_HIJACK_JS.contains("scheduleOverlayCheck"))
        assertTrue(AdBlockerEngine.ANTI_HIJACK_JS.contains("__sbCheckedOverlay"))
        assertTrue(VideoSnifferEngine.VIDEO_SCAN_AND_HOOK_JS.contains("__sbVideoScanNow"))
    }
}
