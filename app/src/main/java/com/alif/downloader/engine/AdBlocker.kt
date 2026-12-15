package com.alif.downloader.engine

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * AdGuard-style network & cosmetic ad blocker for in-app YouTube WebView.
 * Native ExoPlayer streams resolved via YouTubeFeedClient / yt-dlp are already 100% ad-free.
 */
object AdBlocker {

    private val blockedDomains = setOf(
        "doubleclick.net",
        "ad.doubleclick.net",
        "static.doubleclick.net",
        "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "googlesyndication.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "ads.youtube.com",
        "s0.2mdn.net",
        "imasdk.googleapis.com",
        "googletagmanager.com",
        "google-analytics.com",
        "analytics.google.com",
        "app-measurement.com",
        "fundingchoicesmessages.google.com",
        "outbrain.com",
        "taboola.com",
        "criteo.com",
        "adnxs.com",
        "moatads.com",
        "scorecardresearch.com",
        "quantserve.com",
        "rubiconproject.com",
        "amazon-adsystem.com",
        "adcolony.com",
        "applovin.com",
        "unityads.unity3d.com"
    )

    private val blockedSubstrings = listOf(
        "youtube.com/api/stats/ads",
        "youtube.com/pagead/",
        "youtube.com/ptracking",
        "youtube.com/get_midroll_info",
        "youtube.com/youtubei/v1/player/ad_break",
        "youtube.com/pcs/activeview",
        "/pagead/interaction",
        "/pagead/conversion",
        "&adformat=",
        "&oad="
    )

    fun isAdUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val lower = rawUrl.lowercase()
        if (blockedSubstrings.any { lower.contains(it) }) return true

        val host = try {
            Uri.parse(lower).host
        } catch (_: Exception) {
            null
        } ?: return false

        return blockedDomains.any { domain ->
            host == domain || host.endsWith(".$domain")
        }
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    val youtubeAdSkipJs: String = """
        (function() {
            if (window.__alifAdGuardInstalled) return;
            window.__alifAdGuardInstalled = true;

            const styleId = 'alif-adguard-style';
            if (!document.getElementById(styleId)) {
                const style = document.createElement('style');
                style.id = styleId;
                style.textContent = `
                    ytd-ad-slot-renderer,
                    ytm-promoted-sparkles-web-renderer,
                    ytm-promoted-sparkles-text-search-renderer,
                    ytm-companion-slot-renderer,
                    ytd-banner-promo-renderer,
                    ytd-statement-banner-renderer,
                    #player-ads,
                    .ytp-ad-module,
                    .ytp-ad-overlay-container,
                    .ytp-ad-image-overlay,
                    .ad-container,
                    .ad-div,
                    [layout*="display-ad"],
                    ytm-mealbar-promo-renderer,
                    ytm-app-install-banner,
                    ytm-promo-renderer,
                    .open-app-button,
                    a[href*="intent://"],
                    ytm-upsell-dialog-renderer,
                    ytm-mobile-topbar-renderer,
                    .mobile-topbar-header {
                        display: none !important;
                        visibility: hidden !important;
                        height: 0 !important;
                    }
                    ytm-watch, #app, .page-container {
                        padding-top: 0 !important;
                        margin-top: 0 !important;
                    }
                    #player-container-id,
                    ytm-player,
                    .player-container,
                    .html5-video-player,
                    .html5-video-container,
                    video.html5-main-video {
                        width: 100vw !important;
                        max-width: 100vw !important;
                        left: 0 !important;
                        right: 0 !important;
                        margin-left: 0 !important;
                        margin-right: 0 !important;
                    }
                `;
                (document.head || document.documentElement).appendChild(style);
            }

            function skipYouTubeAds() {
                const skipSelectors = [
                    '.ytp-skip-ad-button',
                    '.ytp-ad-skip-button',
                    '.ytp-ad-skip-button-modern',
                    '.ytp-ad-overlay-close-button',
                    'button.ytp-ad-skip-button-modern'
                ];
                for (const sel of skipSelectors) {
                    const btn = document.querySelector(sel);
                    if (btn) btn.click();
                }

                const adShowing = document.querySelector('.ad-showing, .ad-interrupting');
                if (adShowing) {
                    const video = document.querySelector('video');
                    if (video && isFinite(video.duration) && video.duration > 0) {
                        video.muted = true;
                        video.currentTime = Math.max(0, video.duration - 0.1);
                    }
                }
            }

            setInterval(skipYouTubeAds, 450);
            const observer = new MutationObserver(skipYouTubeAds);
            if (document.body) {
                observer.observe(document.body, { childList: true, subtree: true });
            }
            skipYouTubeAds();
        })();
    """.trimIndent()
}
