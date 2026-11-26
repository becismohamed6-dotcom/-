package com.example.data

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

object AdBlockerEngine {

    private val blockedDomains: Set<String> = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googletagmanager.com",
        "googletagservices.com",
        "google-analytics.com",
        "analytics.google.com",
        "taboola.com",
        "outbrain.com",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "criteo.com",
        "criteo.net",
        "adroll.com",
        "openx.net",
        "casalemedia.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "juicyads.com",
        "exoclick.com",
        "trafficjunky.net",
        "revcontent.com",
        "mgid.com",
        "bidswitch.net",
        "scorecardresearch.com",
        "quantserve.com",
        "mixpanel.com",
        "hotjar.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "connect.facebook.net",
        "an.facebook.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "admob.com",
        "unityads.unity3d.com",
        "applovin.com",
        "chartboost.com",
        "ironsrc.com",
        "vungle.com",
        "inmobi.com",
        "amazon-adsystem.com",
        "media.net",
        "zedo.com",
        "advertising.com",
        "yieldmo.com",
        "sharethrough.com",
        "teads.tv",
        "spotxchange.com",
        "smartadserver.com",
        "adform.net",
        "adsrvr.org",
        "demdex.net",
        "krxd.net",
        "bluekai.com",
        "mathtag.com",
        "adcolony.com",
        "moatads.com",
        "chartbeat.com",
        "chartbeat.net",
        "newrelic.com",
        "nr-data.net",
        "omtrdc.net",
        "2mdn.net",
        "adition.com",
        "adserver.org",
        "adsterra.com",
        "profitabledisplaycontent.com",
        "hilltopads.net",
        "clickadu.com",
        "admaven.com",
        "onclkds.com",
        "yllix.com",
        "adsymptotic.com",
        "serving-sys.com",
        "liadm.com",
        "rlcdn.com",
        "casalemedia.com",
        "3lift.com",
        "indexww.com",
        "lijit.com",
        "sovrn.com",
        "tribalfusion.com",
        "exponential.com",
        "undertone.com",
        "gumgum.com",
        "zemanta.com",
        "skimresources.com",
        "viglink.com",
        "outbrainimg.com",
        "trc.taboola.com",
        "ads-twitter.com",
        "analytics.twitter.com",
        "ads.linkedin.com",
        "snap.licdn.com",
        "ads.pinterest.com",
        "ct.pinterest.com",
        "app-measurement.com",
        "branch.io",
        "app.link",
        "adjust.com",
        "appsflyer.com",
        "kochava.com",
        "imasdk.googleapis.com",
        "pubads.g.doubleclick.net",
        "innovid.com",
        "flashtalking.com",
        "adsafeprotected.com",
        "moatpixel.com",
        "brightroll.com",
        "tremorhub.com",
        "spotx.tv",
        "springserve.com",
        "aniview.com",
        "connatix.com",
        "vidible.tv",
        "lkqd.net",
        "stickyadstv.com",
    )

    private val adUrlSubstrings = listOf(
        "/pagead/",
        "/adserver",
        "/adservice",
        "popunder",
        "/ads/banner",
        "/banners/ad",
        "doubleclick",
        "googlesyndication",
        "googleads",
        "pubads",
        "gampad",
        "adsystem",
        "prebid",
        "adurl=",
        "ad_tag=",
        "adtag=",
        "vast_url=",
        "imasdk",
    )

    private val adSubdomainPrefixes = listOf(
        "ads.",
        "ad.",
        "adserver.",
        "adservice.",
        "vast.",
        "vpaid.",
        "preroll.",
        "midroll.",
        "postroll.",
        "track.",
        "tracker.",
        "pixel.",
        "telemetry.",
    )

    private val adTokenRegex = Regex(
        pattern = "(^|[/?&._-])(ad|ads|adv|advert|adserver|adservice|pagead|preroll|pre-roll|midroll|mid-roll|postroll|post-roll|vast|vmap|vpaid|banner|banners|popunder|popup|popad|pop_ad|outstream|syndication|doubleclick|googlesyndication|prebid|adunit|ad_unit|adslot|ad_slot|adbreak|ad_break|videoad|video_ad|adclip|ad_clip|admedia|ad_media|adstream|ad_stream|adtag|ad_tag)([/?&._=-]|$)",
        option = RegexOption.IGNORE_CASE,
    )

    private val adPopPathRegex = Regex(
        pattern = "(^|/)pop(/|$)",
        option = RegexOption.IGNORE_CASE,
    )

    fun isSiteAllowlisted(pageHost: String, allowlistedHosts: Set<String>): Boolean {
        return try {
            if (pageHost.isBlank()) return false
            val normalized = pageHost.lowercase(Locale.US).removePrefix("www.")
            allowlistedHosts.any { allowed ->
                val clean = allowed.lowercase(Locale.US).removePrefix("www.")
                clean.isNotEmpty() && (normalized == clean || normalized.endsWith(".$clean"))
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun shouldBlockRequest(
        requestUrl: String?,
        pageHost: String?,
        adBlockerEnabled: Boolean,
        allowlistedHosts: Set<String>,
    ): Boolean {
        return try {
            if (!adBlockerEnabled || requestUrl.isNullOrBlank()) return false
            val safePageHost = pageHost.orEmpty().lowercase(Locale.US).removePrefix("www.")
            if (isSiteAllowlisted(safePageHost, allowlistedHosts)) return false

            val uri = Uri.parse(requestUrl) ?: return false
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "http" && scheme != "https") return false

            val requestHost = uri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return false
            if (requestHost.isBlank()) return false
            if (isHostBlocked(requestHost)) return true

            // Subdomain heuristic for dedicated ad subdomains on third-party hosts
            if (requestHost != safePageHost &&
                (requestHost.startsWith("ads.") ||
                    requestHost.startsWith("ad.") ||
                    requestHost.startsWith("adserver.") ||
                    requestHost.startsWith("track.") ||
                    requestHost.startsWith("tracker."))
            ) {
                return true
            }

            val lowerUrl = requestUrl.lowercase(Locale.US)
            if (requestHost != safePageHost && adUrlSubstrings.any { lowerUrl.contains(it) }) {
                return true
            }

            false
        } catch (_: Throwable) {
            false
        }
    }

    fun isAdUrl(url: String?): Boolean {
        return try {
            if (url.isNullOrBlank()) return false
            val trimmed = url.trim()
            val parsed = runCatching { java.net.URI(trimmed) }.getOrNull()
            val host = parsed?.host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty()
            if (host.isNotEmpty()) {
                if (isHostBlocked(host)) return true
                if (adSubdomainPrefixes.any { host.startsWith(it) }) return true
            }

            val lowerUrl = trimmed.lowercase(Locale.US)
            if (adUrlSubstrings.any { lowerUrl.contains(it) }) return true

            val rawPath = (parsed?.path ?: trimmed.substringAfter("://", trimmed).substringBefore('?').substringBefore('#'))
                .lowercase(Locale.US)
            if (adPopPathRegex.containsMatchIn(rawPath) || adTokenRegex.containsMatchIn(rawPath)) {
                return true
            }

            val rawQuery = (parsed?.rawQuery ?: trimmed.substringAfter('?', "").substringBefore('#'))
                .lowercase(Locale.US)
            if (rawQuery.isNotEmpty() && adTokenRegex.containsMatchIn(rawQuery)) {
                return true
            }

            false
        } catch (_: Throwable) {
            false
        }
    }

    fun isHostBlocked(host: String?): Boolean {
        return try {
            if (host.isNullOrBlank()) return false
            var current = host.lowercase(Locale.US).removePrefix("www.")
            while (current.isNotEmpty()) {
                if (blockedDomains.contains(current)) return true
                val dotIndex = current.indexOf('.')
                if (dotIndex < 0) break
                current = current.substring(dotIndex + 1)
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun emptyBlockedResponse(): WebResourceResponse {
        return try {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                200,
                "OK",
                mapOf("Cache-Control" to "no-store"),
                ByteArrayInputStream(ByteArray(0)),
            )
        } catch (_: Throwable) {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                ByteArrayInputStream(ByteArray(0)),
            )
        }
    }

    const val AD_HIDE_CSS_JS: String = """
        (function() {
            try {
                if (document.getElementById('sb-adblock-style')) return;
                var style = document.createElement('style');
                style.id = 'sb-adblock-style';
                style.textContent = [
                    'ins.adsbygoogle',
                    '[id^="div-gpt-ad"]',
                    '[id*="google_ads_iframe"]',
                    'iframe[src*="doubleclick.net"]',
                    'iframe[src*="googlesyndication.com"]',
                    'iframe[src*="taboola.com"]',
                    'iframe[src*="outbrain.com"]',
                    '.adsbygoogle',
                    '.ad-banner',
                    '.ad-container',
                    '.ad-wrapper',
                    '.advertisement',
                    '.sponsored-ad',
                    '[data-ad-slot]',
                    '[data-ad-client]',
                    '.taboola-widget',
                    '.OUTBRAIN'
                ].join(',') + '{ display: none !important; height: 0 !important; min-height: 0 !important; visibility: hidden !important; pointer-events: none !important; }';
                (document.head || document.documentElement).appendChild(style);
            } catch (e) {}
        })();
    """
}
