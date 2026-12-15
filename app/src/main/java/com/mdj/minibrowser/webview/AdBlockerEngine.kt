package com.mdj.minibrowser.webview

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Lightweight, privacy-first built-in Ad & Tracker Blocker for MDJ Mini Browser.
 * Operates completely locally with O(1) domain/subdomain lookups and zero external network calls.
 */
object AdBlockerEngine {

    private val blockedDomains: Set<String> = hashSetOf(
        // Major ad networks & exchanges
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "ade.googlesyndication.com",
        "ads.google.com",
        "admob.com",
        "advertising.com",
        "adtechus.com",
        "adnxs.com",
        "appnexus.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "criteo.com",
        "criteo.net",
        "outbrain.com",
        "taboola.com",
        "mgid.com",
        "revcontent.com",
        "adroll.com",
        "adsafeprotected.com",
        "moatads.com",
        "amazon-adsystem.com",
        "media.net",
        "bidswitch.net",
        "casalemedia.com",
        "indexexchange.com",
        "indexww.com",
        "triplelift.com",
        "smartadserver.com",
        "yieldmo.com",
        "teads.tv",
        "sharethrough.com",
        "adform.net",
        "inmobi.com",
        "vungle.com",
        "unityads.unity3d.com",
        "applovin.com",
        "chartboost.com",
        "mopub.com",
        "adcolony.com",
        "tapjoy.com",
        "fyber.com",
        "ironsrc.com",
        "smaato.net",
        "buysellads.com",
        "carbonads.com",
        "carbonads.net",
        "ethicalads.io",
        "zedo.com",
        "serving-sys.com",
        "sizmek.com",
        "turn.com",
        "mathtag.com",
        "rfihub.com",
        "tapad.com",
        "yieldlab.net",
        "spotxchange.com",
        "spotx.tv",
        "springserve.com",
        "lijit.com",
        "sovrn.com",
        "contextweb.com",
        "pulsepoint.com",
        "33across.com",
        "gumgum.com",
        "kargo.com",
        "nativo.com",
        "shareaholic.com",
        "yandexadexchange.net",
        "adblade.com",
        "adzerk.net",
        "buysellads.net",
        "liveintent.com",
        "sonobi.com",
        "districtm.io",
        "underdogmedia.com",
        "adswizz.com",

        // Trackers, analytics beacons & data brokers
        "google-analytics.com",
        "ssl.google-analytics.com",
        "www.google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "scorecardresearch.com",
        "quantserve.com",
        "quantcount.com",
        "flurry.com",
        "adjust.com",
        "appsflyer.com",
        "branch.io",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "hotjar.com",
        "fullstory.com",
        "crazyegg.com",
        "mouseflow.com",
        "luckyorange.com",
        "newrelic.com",
        "nr-data.net",
        "bugsnag.com",
        "bluekai.com",
        "krxd.net",
        "demdex.net",
        "rlcdn.com",
        "exelator.com",
        "liveramp.com",
        "permutive.com",
        "chartbeat.com",
        "chartbeat.net",
        "omtrdc.net",
        "2o7.net",
        "pixel.facebook.com",
        "an.facebook.com",
        "ads-twitter.com",
        "analytics.twitter.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "bat.bing.com",
        "ads.yahoo.com",
        "analytics.yahoo.com",
        "mc.yandex.ru",
        "sb.scorecardresearch.com",
        "b.scorecardresearch.com",
        "pixel.advertising.com",

        // Popup / aggressive ad networks
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adcash.com",
        "exoclick.com",
        "trafficjunky.net",
        "juicyads.com",
        "adsterra.com",
        "hilltopads.net",
        "clickadu.com",
        "pushame.com",
        "adf.ly"
    )

    private val popupAdDomains: Set<String> = hashSetOf(
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adcash.com",
        "exoclick.com",
        "trafficjunky.net",
        "juicyads.com",
        "adsterra.com",
        "hilltopads.net",
        "clickadu.com",
        "doubleclick.net",
        "googleadservices.com",
        "adf.ly"
    )

    private val adSubdomainPrefixes: List<String> = listOf(
        "ads.",
        "adserver.",
        "adservice.",
        "pagead.",
        "adtrack.",
        "adsystem.",
        "adclick.",
        "adpixel."
    )

    private val adPathTokens: List<String> = listOf(
        "/pagead/",
        "/adsense/",
        "/adserver/",
        "/adsystem/",
        "/doubleclick/",
        "/adsbygoogle.js",
        "/gpt.js",
        "/pubads_impl",
        "/prebid.js",
        "/popunder",
        "/ad_banner/",
        "/banner_ads/"
    )

    /**
     * Lightweight cosmetic CSS injection to collapse empty ad containers after network requests
     * have been blocked.
     */
    const val COSMETIC_FILTER_JS: String = """
        (function() {
            try {
                if (document.getElementById('mdj-adblock-style')) return;
                var style = document.createElement('style');
                style.id = 'mdj-adblock-style';
                style.textContent = [
                    'ins.adsbygoogle',
                    '[id^="google_ads_iframe"]',
                    '[id^="div-gpt-ad"]',
                    '[data-ad-slot]',
                    '[data-google-query-id]',
                    '.adsbygoogle',
                    '.taboola-widget',
                    '.outbrain-widget',
                    '#taboola-below-article-thumbnails',
                    '.OUTBRAIN',
                    '.ad-slot',
                    '.ad-banner',
                    '.sponsored-ad'
                ].join(',') + '{display:none !important; height:0 !important; visibility:hidden !important;}';
                (document.head || document.documentElement).appendChild(style);
            } catch (e) {}
        })();
    """

    fun normalizeHost(host: String?): String {
        return host?.trim()
            ?.lowercase(Locale.US)
            ?.removePrefix("www.")
            ?.trimEnd('.')
            .orEmpty()
    }

    fun isSiteWhitelisted(pageUrl: String?, whitelistedHosts: Set<String>): Boolean {
        if (pageUrl.isNullOrBlank() || whitelistedHosts.isEmpty()) return false
        val host = extractNormalizedHost(pageUrl) ?: return false
        return matchesDomainOrParent(host, whitelistedHosts)
    }

    fun shouldBlockRequest(
        requestUrl: String?,
        pageUrl: String?,
        isMainFrame: Boolean,
        enabled: Boolean,
        whitelistedHosts: Set<String>
    ): Boolean {
        if (!enabled || requestUrl.isNullOrBlank()) return false
        if (isSiteWhitelisted(pageUrl, whitelistedHosts)) return false

        val uri = try {
            Uri.parse(requestUrl)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "http" && scheme != "https") return false

        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
        if (host.isEmpty()) return false

        if (isMainFrame) {
            // Only block top-level navigations if they target known aggressive popup/redirect ad networks
            return matchesDomainOrParent(host, popupAdDomains)
        }

        if (matchesDomainOrParent(host, blockedDomains)) {
            return true
        }

        // Sub-resource ad-serving host prefix check (e.g., ads.example.com)
        if (adSubdomainPrefixes.any { prefix -> host.startsWith(prefix) }) {
            return true
        }

        val path = uri.encodedPath?.lowercase(Locale.US).orEmpty()
        if (path.isNotEmpty() && adPathTokens.any { token -> path.contains(token) }) {
            return true
        }

        return false
    }

    fun shouldBlockPopupNavigation(
        targetUrl: String?,
        currentPageUrl: String?,
        enabled: Boolean,
        whitelistedHosts: Set<String>
    ): Boolean {
        if (!enabled || targetUrl.isNullOrBlank()) return false
        if (isSiteWhitelisted(currentPageUrl, whitelistedHosts)) return false
        val host = extractNormalizedHost(targetUrl) ?: return false
        return matchesDomainOrParent(host, popupAdDomains)
    }

    fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    private fun extractNormalizedHost(url: String): String? {
        return try {
            val host = Uri.parse(url).host
            normalizeHost(host).takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun matchesDomainOrParent(host: String, domainSet: Set<String>): Boolean {
        var candidate = host.lowercase(Locale.US).trimEnd('.')
        while (candidate.isNotEmpty()) {
            if (domainSet.contains(candidate)) return true
            val dotIdx = candidate.indexOf('.')
            if (dotIdx == -1 || dotIdx == candidate.lastIndex) break
            candidate = candidate.substring(dotIdx + 1)
        }
        return false
    }
}
