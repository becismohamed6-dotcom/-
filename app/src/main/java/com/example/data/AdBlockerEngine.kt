package com.example.data

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URI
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
        "exosrv.com",
        "trafficfactory.biz",
        "adskeeper.com",
        "adskeeper.co.uk",
        "tsyndicate.com",
        "realsrv.com",
        "magsrv.com",
        "onclickperformance.com",
        "acscdn.com",
        "a-ads.com",
        "coinzilla.com",
        "bitmedia.io",
        "bidvertiser.com",
        "topcreativeformat.com",
        "highperformanceformat.com",
        "profitablegate.com",
        "effectivegatecpm.com",
        "bidgear.com",
        "monetag.com",
        "galaksion.com",
        "richads.com",
        "adcash.com",
        "ero-advertising.com",
        "plugrush.com",
        "adtng.com",
        "pushame.com",
        "propush.me",
        "notifpush.com",
        "onmarshtomorrow.com",
        "dolohen.com",
        "alwingulla.com",
        "glizauaf.net",
        "traffichunt.com",
        "trafficstars.com",
        "clickaine.com",
        "evadav.com",
        "adspyglass.com",
        "twinrdsrv.com",
        "twinrdengine.com",
        "onclickalgo.com",
        "pemsrv.com",
        "ahecpm.com",
        "go2cloud.org",
        "tracking202.com",
        "voluumtrk.com",
        "shorte.st",
        "ouo.io",
        "adf.ly",
        "linkvertise.com",
        "shrinkme.io",
        "exdynsrv.com",
        "betteradsystem.com",
        "purpleads.io",
        "adsterra.net",
        "clkepd.com",
        "whoursie.com",
        "pushwhy.com",
        "popmyads.com",
        "popunderjs.com",
        "hilltopads.com",
        "onclickads.net",
        "realsrv.net",
        "trafficjunky.com",
    )

    private val adUrlSubstrings = listOf(
        "/pagead/",
        "/adserver",
        "/adservice",
        "popunder",
        "clickunder",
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
        "popunder.js",
        "popads.js",
        "clickunder.js",
        "/pop.js",
        "/pop.php",
        "/ads.js",
        "/ad.js",
        "/vast.js",
        "/vpaid.js",
        "/ima3.js",
        "anti-adblock",
        "antiadblock",
        "adblock-detect",
        "ad-redirect",
        "click_tracker",
        "highperformanceformat",
        "topcreativeformat",
        "vast.xml",
        "vmap.xml",
        "/redirect.php",
        "/out.php",
        "/popunder",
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
        "pop.",
        "clk.",
        "popunder.",
    )

    private val adTokenRegex = Regex(
        pattern = "(^|[/?&._-])(ad|ads|adv|advert|adserver|adservice|pagead|preroll|pre-roll|midroll|mid-roll|postroll|post-roll|vast|vmap|vpaid|banner|banners|popunder|popup|popad|pop_ad|outstream|syndication|doubleclick|googlesyndication|prebid|adunit|ad_unit|adslot|ad_slot|adbreak|ad_break|videoad|video_ad|adclip|ad_clip|admedia|ad_media|adstream|ad_stream|adtag|ad_tag)([/?&._=-]|$)",
        option = RegexOption.IGNORE_CASE,
    )

    private val adPopPathRegex = Regex(
        pattern = "(^|/)pop(/|$)",
        option = RegexOption.IGNORE_CASE,
    )

    private val suspiciousRedirectParams = listOf(
        "redirect=http",
        "dest=http",
        "target=http",
        "rd=http",
        "goto=http",
        "url=http",
        "link=http",
        "clickid=",
        "aff_id=",
        "subid=",
        "offer_id=",
        "zoneid=",
        "bannerid=",
        "popunder",
        "clickunder",
        "adurl=",
        "out.php",
        "redirect.php",
        "utm_campaign=pop",
        "pubid=",
        "campaignid=",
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

            val uri = runCatching { URI(requestUrl.trim()) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "http" && scheme != "https") return false

            val requestHost = uri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return false
            if (requestHost.isBlank()) return false
            if (isHostBlocked(requestHost)) return true

            // Subdomain heuristic for dedicated ad subdomains on third-party hosts
            if (requestHost != safePageHost &&
                adSubdomainPrefixes.any { requestHost.startsWith(it) }
            ) {
                return true
            }

            val lowerUrl = requestUrl.lowercase(Locale.US)
            val isCrossHost = requestHost != safePageHost &&
                !requestHost.endsWith(".$safePageHost") &&
                !safePageHost.endsWith(".$requestHost")
            if (isCrossHost && adUrlSubstrings.any { lowerUrl.contains(it) }) {
                return true
            }
            val pathOnly = uri.path?.lowercase(Locale.US).orEmpty()
            if (isCrossHost && pathOnly.endsWith(".js") &&
                (adTokenRegex.containsMatchIn(pathOnly) || adPopPathRegex.containsMatchIn(pathOnly))
            ) {
                return true
            }

            false
        } catch (_: Throwable) {
            false
        }
    }

    fun isSuspiciousRedirectUrl(url: String?, currentHost: String?): Boolean {
        return try {
            if (url.isNullOrBlank()) return false
            if (isAdUrl(url)) return true
            val parsed = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
            val targetHost = parsed.host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty()
            val safeCurrent = currentHost.orEmpty().lowercase(Locale.US).removePrefix("www.")
            if (targetHost.isNotEmpty() && safeCurrent.isNotEmpty() &&
                targetHost != safeCurrent &&
                !targetHost.endsWith(".$safeCurrent") &&
                !safeCurrent.endsWith(".$targetHost")
            ) {
                val lowerUrl = url.lowercase(Locale.US)
                if (suspiciousRedirectParams.any { lowerUrl.contains(it) }) {
                    return true
                }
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
                if (!document.getElementById('sb-adblock-style')) {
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
                        'iframe[src*="exoclick.com"]',
                        'iframe[src*="adsterra.com"]',
                        '.adsbygoogle',
                        '.ad-banner',
                        '.ad-container',
                        '.ad-wrapper',
                        '.advertisement',
                        '.sponsored-ad',
                        '.sticky-ad',
                        '.floating-ad',
                        '[data-ad-slot]',
                        '[data-ad-client]',
                        '.taboola-widget',
                        '.OUTBRAIN'
                    ].join(',') + '{ display: none !important; height: 0 !important; min-height: 0 !important; visibility: hidden !important; pointer-events: none !important; }';
                    (document.head || document.documentElement).appendChild(style);
                }
            } catch (e) {}
        })();
    """

    const val ANTI_HIJACK_JS: String = """
        (function() {
            try {
                var adPattern = /(doubleclick|googlesyndication|popads|popcash|popmyads|propeller|exoclick|exosrv|exdynsrv|adsterra|clickadu|monetag|galaksion|admaven|juicyads|trafficjunky|tsyndicate|realsrv|magsrv|adskeeper|hilltopads|bidgear|richads|adcash|evadav|trafficstars|clickaine|onclkds|shorte\.st|ouo\.io|linkvertise|shrinkme|popunder|clickunder|\/pop\.|adurl=|zoneid=|clickid=|aff_id=|offer_id=|subid=|out\.php|redirect\.php)/i;
                function createPopupDummyStub() {
                    return {
                        closed: false,
                        focus: function() {},
                        blur: function() {},
                        close: function() {},
                        postMessage: function() {},
                        opener: null,
                        location: { href: 'about:blank', replace: function() {}, assign: function() {} },
                        document: { open: function() {}, write: function() {}, writeln: function() {}, close: function() {} }
                    };
                }
                function isCrossHostHttp(urlStr, baseWin) {
                    try {
                        var refWin = baseWin || window;
                        var u = new URL(urlStr, refWin.location.href);
                        if (u.protocol !== 'http:' && u.protocol !== 'https:') return false;
                        var h1 = (u.hostname || '').replace(/^www\./, '').toLowerCase();
                        var h2 = (refWin.location.hostname || '').replace(/^www\./, '').toLowerCase();
                        return h1 && h2 && h1 !== h2 && !h1.endsWith('.' + h2) && !h2.endsWith('.' + h1);
                    } catch (e) {
                        return false;
                    }
                }
                function installWindowHooks(win, doc) {
                    if (!win || !doc || win.__sbAntiHijackInstalled) return;
                    win.__sbAntiHijackInstalled = true;
                    var origOpen = win.open;
                    win.open = function(url, name, specs) {
                        try {
                            var s = String(url || '').trim().toLowerCase();
                            if (!s || s === 'about:blank' || s.indexOf('javascript:') === 0 || adPattern.test(s)) {
                                return createPopupDummyStub();
                            }
                        } catch (e) {}
                        return origOpen ? origOpen.apply(win, arguments) : createPopupDummyStub();
                    };
                    if (win.HTMLAnchorElement && win.HTMLAnchorElement.prototype && win.HTMLAnchorElement.prototype.click) {
                        var origAnchorClick = win.HTMLAnchorElement.prototype.click;
                        win.HTMLAnchorElement.prototype.click = function() {
                            try {
                                if (!this.hasAttribute('download')) {
                                    var rawHref = String(this.getAttribute('href') || this.href || '').trim();
                                    if (adPattern.test(rawHref)) {
                                        return;
                                    }
                                    var isHiddenBlank = (this.target === '_blank') && (!this.isConnected || this.offsetParent === null);
                                    if (isHiddenBlank && isCrossHostHttp(rawHref, win)) {
                                        return;
                                    }
                                }
                            } catch (e) {}
                            return origAnchorClick.apply(this, arguments);
                        };
                    }
                    doc.addEventListener('click', function(ev) {
                        try {
                            var t = ev.target;
                            var anchor = t && t.closest ? t.closest('a[href]') : null;
                            if (!anchor) return;
                            var href = String(anchor.getAttribute('href') || '');
                            if (!href) return;
                            if (adPattern.test(href)) {
                                ev.preventDefault();
                                ev.stopPropagation();
                                ev.stopImmediatePropagation();
                                return;
                            }
                            var cs = win.getComputedStyle(anchor);
                            var rect = anchor.getBoundingClientRect();
                            var isInvisibleOverlay = cs && (
                                parseFloat(cs.opacity) <= 0.08 ||
                                (rect.width >= (win.innerWidth || 300) * 0.55 && rect.height >= (win.innerHeight || 400) * 0.40 && (anchor.innerText || '').trim().length === 0)
                            );
                            if (isInvisibleOverlay && (anchor.target === '_blank' || !ev.isTrusted || isCrossHostHttp(href, win))) {
                                ev.preventDefault();
                                ev.stopPropagation();
                                ev.stopImmediatePropagation();
                            }
                        } catch (e) {}
                    }, true);
                }
                function guardAccessibleIframes() {
                    try {
                        var iframes = document.querySelectorAll('iframe');
                        for (var k = 0; k < iframes.length; k++) {
                            try {
                                var fw = iframes[k].contentWindow;
                                var fd = iframes[k].contentDocument || (fw && fw.document);
                                if (fw && fd) installWindowHooks(fw, fd);
                            } catch (e) {}
                        }
                    } catch (e) {}
                }
                function neutralizeTransparentOverlays() {
                    try {
                        if (document.hidden) return;
                        var vw = window.innerWidth || 0;
                        var vh = window.innerHeight || 0;
                        if (vw <= 0 || vh <= 0) return;
                        var nodes = document.querySelectorAll('div, a, span, section');
                        var inspected = 0;
                        var maxInspect = 220;
                        for (var i = 0; i < nodes.length && inspected < maxInspect; i++) {
                            var el = nodes[i];
                            if (!el || el.__sbCheckedOverlay) continue;
                            el.__sbCheckedOverlay = true;
                            inspected++;
                            var cs = window.getComputedStyle(el);
                            if (!cs) continue;
                            if (cs.position !== 'fixed' && cs.position !== 'absolute') continue;
                            var z = parseInt(cs.zIndex, 10);
                            if (isNaN(z) || z < 10) continue;
                            var rect = el.getBoundingClientRect();
                            if (rect.width < vw * 0.55 || rect.height < vh * 0.35) continue;
                            if (el.querySelector && el.querySelector('video, audio, iframe, canvas, input, textarea, select, button, [role="dialog"], [class*="player"], [id*="player"], [class*="server"], [id*="server"]')) continue;
                            var op = parseFloat(cs.opacity);
                            var bg = cs.backgroundColor || '';
                            var isTransparent = op <= 0.08 || bg === 'transparent' || bg === 'rgba(0, 0, 0, 0)';
                            var textLen = (el.innerText || '').trim().length;
                            if (isTransparent && textLen === 0) {
                                el.style.setProperty('pointer-events', 'none', 'important');
                            }
                        }
                        guardAccessibleIframes();
                    } catch (e) {}
                }
                function scheduleOverlayCheck() {
                    if (window.__sbOverlayTimer) return;
                    window.__sbOverlayTimer = setTimeout(function() {
                        window.__sbOverlayTimer = null;
                        neutralizeTransparentOverlays();
                    }, 850);
                }
                installWindowHooks(window, document);
                neutralizeTransparentOverlays();
                if (!window.__sbOverlayObserver && document.documentElement && typeof MutationObserver !== 'undefined') {
                    window.__sbOverlayObserver = new MutationObserver(function(mutations) {
                        for (var m = 0; m < mutations.length; m++) {
                            if (mutations[m].addedNodes && mutations[m].addedNodes.length > 0) {
                                scheduleOverlayCheck();
                                break;
                            }
                        }
                    });
                    window.__sbOverlayObserver.observe(document.documentElement, { childList: true, subtree: true });
                }
                if (!window.__sbOverlayInterval) {
                    window.__sbOverlayInterval = setInterval(neutralizeTransparentOverlays, 3000);
                }
            } catch (e) {}
        })();
    """
}
