package com.navutil.drivehub

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import java.util.Locale

object WebConfigHelper {

    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val AUTH_UA =
        "Mozilla/5.0 (Android 13; Mobile; rv:132.0) Gecko/132.0 Firefox/132.0"

    const val TV_UA =
        "Mozilla/5.0 (SMART-TV; LINUX; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) 85.0.4183.93/6.0 TV Safari/537.36"

    val mapShortcuts = listOf(
        "Google Maps (ตำแหน่งปัจจุบัน)" to "https://www.google.com/maps",
        "นำทางจากตำแหน่งปัจจุบัน" to "https://www.google.com/maps/dir/",
        "สถานีชาร์จ EV ใกล้ฉัน" to "https://www.google.com/maps/search/EV+charging+station",
        "เปิดแอป Google Maps (นำทางเสียง)" to "APP:com.google.android.apps.maps"
    )

    fun defaultMapUrl(lat: Double?, lng: Double?): String {
        if (lat == null || lng == null) return "https://www.google.com/maps"
        val la = String.format(Locale.US, "%.6f", lat)
        val lo = String.format(Locale.US, "%.6f", lng)
        return "https://www.google.com/maps/@$la,$lo,16z"
    }

    fun mapShortcutsFor(lat: Double?, lng: Double?): List<Pair<String, String>> {
        if (lat == null || lng == null) return mapShortcuts
        val la = String.format(Locale.US, "%.6f", lat)
        val lo = String.format(Locale.US, "%.6f", lng)
        return listOf(
            "Google Maps (ตำแหน่งปัจจุบัน)" to "https://www.google.com/maps/@$la,$lo,16z",
            "นำทางจากตำแหน่งปัจจุบัน" to "https://www.google.com/maps/dir/$la,$lo/",
            "สถานีชาร์จ EV ใกล้ฉัน" to "https://www.google.com/maps/search/EV+charging+station/@$la,$lo,13z",
            "เปิดแอป Google Maps (นำทางเสียง)" to "APP:com.google.android.apps.maps"
        )
    }

    val tvChannels = listOf(
        "Mono29 สด" to "https://mono29.com/livetv",
        "TrueID TV" to "https://tv.trueid.net/th-th/live",
        "ช่อง 3 HD" to "https://ch3plus.com/live",
        "ช่อง 7 HD" to "https://www.ch7.com/live.html",
        "One 31" to "https://www.one31.net/live",
        "Workpoint" to "https://www.workpointtv.com/live-stream-page/",
        "Thai PBS" to "https://www.thaipbs.or.th/live",
        "Thairath TV" to "https://www.thairath.co.th/tv/live",
        "PPTV HD 36" to "https://www.pptvhd36.com/live",
        "Amarin 34" to "https://www.amarintv.com/live",
        "ช่อง 8" to "https://www.thaich8.com/live"
    )

    val youtubeShortcuts = listOf(
        "YouTube TV (ล็อกอิน QR)" to "https://www.youtube.com/tv",
        "YouTube เว็บ (หลังล็อกอิน QR)" to "https://m.youtube.com",
        "YouTube Desktop" to "https://www.youtube.com",
        "YouTube Music" to "https://music.youtube.com",
        "เปิดแอป SmartTube" to "APP:smarttube"
    )

    val monoShortcuts = listOf(
        "Mono29 สด" to "https://mono29.com/livetv",
        "Monomax (เว็บ)" to "https://www.monomax.me",
        "เปิดแอป Monomax" to "APP:monomax"
    )

    val netflixShortcuts = listOf(
        "Netflix (เว็บ)" to "https://www.netflix.com/th/login",
        "เปิดแอป Netflix" to "APP:netflix",
        "เปิด GPack (สำหรับ Netflix)" to "APP:gpack"
    )

    val gameShortcuts = listOf(
        "Poki Games" to "https://poki.com",
        "CrazyGames" to "https://www.crazygames.com",
        "Xbox Cloud" to "https://www.xbox.com/play",
        "GeForce NOW" to "https://play.geforcenow.com",
        "RetroGames" to "https://www.retrogames.cc"
    )

    val DESKTOP_SPOOF_JS = """
        (function() {
            try {
                Object.defineProperty(navigator, 'platform', { get: function() { return 'Win32'; }, configurable: true });
                Object.defineProperty(navigator, 'vendor', { get: function() { return 'Google Inc.'; }, configurable: true });
                Object.defineProperty(navigator, 'webdriver', { get: function() { return false; }, configurable: true });
                if (location.hostname.indexOf('netflix.com') !== -1 || location.hostname.indexOf('monomax.me') !== -1) {
                    Object.defineProperty(navigator, 'maxTouchPoints', { get: function() { return 0; }, configurable: true });
                }
                Object.defineProperty(navigator, 'userAgentData', {
                    get: function() {
                        return {
                            brands: [
                                { brand: 'Google Chrome', version: '131' },
                                { brand: 'Chromium', version: '131' },
                                { brand: 'Not_A Brand', version: '24' }
                            ],
                            mobile: false,
                            platform: 'Windows',
                            getHighEntropyValues: function() {
                                return Promise.resolve({
                                    architecture: 'x86',
                                    bitness: '64',
                                    mobile: false,
                                    model: '',
                                    platform: 'Windows',
                                    platformVersion: '15.0.0',
                                    uaFullVersion: '131.0.6778.108'
                                });
                            }
                        };
                    },
                    configurable: true
                });
            } catch (e) {}
        })();
    """.trimIndent()

    val GPS_BRIDGE_JS = """
        (function() {
            if (window.__dhGeoInstalled) return;
            window.__dhGeoInstalled = true;
            window.__dhGeo = window.__dhGeo || null;
            window.__dhGeoWatchers = {};
            window.__dhGeoPending = [];
            window.__dhGeoSeq = 1;

            function makePos(g) {
                return {
                    coords: {
                        latitude: g.lat,
                        longitude: g.lng,
                        accuracy: g.acc || 15,
                        altitude: null,
                        altitudeAccuracy: null,
                        heading: g.heading || null,
                        speed: g.speed || null
                    },
                    timestamp: g.ts || Date.now()
                };
            }

            window.__dhSetGeo = function(lat, lng, acc, speed, heading) {
                window.__dhGeo = {
                    lat: lat,
                    lng: lng,
                    acc: acc || 15,
                    speed: speed || 0,
                    heading: heading || 0,
                    ts: Date.now()
                };
                var pos = makePos(window.__dhGeo);
                if (window.__dhGeoPending.length > 0) {
                    var q = window.__dhGeoPending.slice();
                    window.__dhGeoPending = [];
                    q.forEach(function(cb) {
                        try { cb(pos); } catch (e) {}
                    });
                }
                Object.keys(window.__dhGeoWatchers).forEach(function(id) {
                    var cb = window.__dhGeoWatchers[id];
                    if (cb) {
                        try { cb(pos); } catch (e) {}
                    }
                });
            };

            var origGeo = navigator.geolocation;
            var customGeo = {
                getCurrentPosition: function(success, error, options) {
                    if (window.__dhGeo) {
                        setTimeout(function() {
                            try { success(makePos(window.__dhGeo)); } catch (e) {}
                        }, 10);
                        return;
                    }
                    window.__dhGeoPending.push(success);
                    if (origGeo && origGeo.getCurrentPosition) {
                        try {
                            origGeo.getCurrentPosition(function(p) {
                                window.__dhSetGeo(
                                    p.coords.latitude,
                                    p.coords.longitude,
                                    p.coords.accuracy,
                                    p.coords.speed,
                                    p.coords.heading
                                );
                            }, function() {}, options);
                        } catch (e) {}
                    }
                },
                watchPosition: function(success, error, options) {
                    var id = window.__dhGeoSeq++;
                    window.__dhGeoWatchers[id] = success;
                    if (window.__dhGeo) {
                        setTimeout(function() {
                            try { success(makePos(window.__dhGeo)); } catch (e) {}
                        }, 10);
                    }
                    return id;
                },
                clearWatch: function(id) {
                    delete window.__dhGeoWatchers[id];
                }
            };

            try {
                Object.defineProperty(navigator, 'geolocation', {
                    get: function() { return customGeo; },
                    configurable: true
                });
            } catch (e) {
                try {
                    if (origGeo) {
                        origGeo.getCurrentPosition = customGeo.getCurrentPosition;
                        origGeo.watchPosition = customGeo.watchPosition;
                        origGeo.clearWatch = customGeo.clearWatch;
                    }
                } catch (e2) {}
            }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: WebView) {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            domStorageEnabled = true
            databaseEnabled = true
            setGeolocationEnabled(true)
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = DESKTOP_UA
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }
    }

    fun targetUaFor(url: String): String = when {
        url.contains("accounts.google.com", ignoreCase = true) -> AUTH_UA
        url.contains("youtube.com/tv", ignoreCase = true) -> TV_UA
        else -> DESKTOP_UA
    }

    fun isMapsExternalLaunch(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("google.navigation:") ||
            lower.startsWith("geo:") ||
            (lower.startsWith("intent:") && lower.contains("maps"))
    }

    fun isBlockedStoreRedirect(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("intent:") ||
            lower.startsWith("market:") ||
            lower.startsWith("nflx:") ||
            lower.startsWith("monomax:") ||
            lower.contains("play.google.com/store") ||
            lower.contains("apps.apple.com")
    }

    fun loadSmartUrl(webView: WebView, url: String) {
        if (isBlockedStoreRedirect(url)) return
        val targetUa = targetUaFor(url)
        webView.settings.userAgentString = targetUa
        val headers = mutableMapOf("X-Requested-With" to "")
        if (targetUa == DESKTOP_UA) {
            headers["Sec-CH-UA-Mobile"] = "?0"
            headers["Sec-CH-UA-Platform"] = "\"Windows\""
        }
        webView.loadUrl(url, headers)
    }

    fun injectDesktopSpoofIfNeeded(webView: WebView?, url: String?) {
        if (webView == null || url == null) return
        if (url.contains("accounts.google.com", ignoreCase = true)) return
        if (url.contains("youtube.com/tv", ignoreCase = true)) return
        webView.evaluateJavascript(DESKTOP_SPOOF_JS, null)
    }

    fun injectGpsBridge(
        webView: WebView?,
        lat: Double?,
        lng: Double?,
        acc: Float = 15f,
        speedMs: Float = 0f,
        heading: Float = 0f
    ) {
        if (webView == null) return
        webView.evaluateJavascript(GPS_BRIDGE_JS, null)
        if (lat != null && lng != null) {
            pushGpsUpdate(webView, lat, lng, acc, speedMs, heading)
        }
    }

    fun pushGpsUpdate(
        webView: WebView?,
        lat: Double,
        lng: Double,
        acc: Float = 15f,
        speedMs: Float = 0f,
        heading: Float = 0f
    ) {
        if (webView == null) return
        val curUrl = webView.url ?: ""
        if (!curUrl.contains("google.com/maps", ignoreCase = true)) return
        val js = String.format(
            Locale.US,
            "if(window.__dhSetGeo){window.__dhSetGeo(%.6f,%.6f,%.1f,%.2f,%.1f);}",
            lat,
            lng,
            acc.coerceAtLeast(5f),
            speedMs.coerceAtLeast(0f),
            heading
        )
        webView.evaluateJavascript(js, null)
    }

    fun applyMuteState(webView: WebView?, muted: Boolean) {
        if (webView == null) return
        val js = if (muted) {
            "(function(){window.__dhMuted=true;function s(){document.querySelectorAll('video,audio').forEach(function(e){e.muted=true;});}s();if(!window.__dhMuteTimer){window.__dhMuteTimer=setInterval(s,1500);}})();"
        } else {
            "(function(){window.__dhMuted=false;if(window.__dhMuteTimer){clearInterval(window.__dhMuteTimer);window.__dhMuteTimer=null;}document.querySelectorAll('video,audio').forEach(function(e){e.muted=false;});})();"
        }
        webView.evaluateJavascript(js, null)
    }

    fun clearCacheKeepingCookies(webView: WebView?) {
        if (webView == null) return
        webView.clearCache(true)
        webView.reload()
    }

    fun sendRemoteKey(webView: WebView?, keyCode: Int) {
        if (webView == null) return
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true
        webView.requestFocus()
        webView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        webView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
}
