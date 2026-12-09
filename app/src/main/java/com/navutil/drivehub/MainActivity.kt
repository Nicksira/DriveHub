package com.navutil.drivehub

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: DrivePrefs
    private lateinit var rootFrame: FrameLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var menuBar: LinearLayout
    private lateinit var menuAppTitle: TextView
    private lateinit var menuBtnMute: TextView
    private lateinit var menuSpeed: TextView
    private lateinit var menuBattery: TextView
    private lateinit var menuClock: TextView

    private lateinit var windowContainer: FrameLayout
    private lateinit var windowCardOuter: FrameLayout
    private lateinit var windowCard: LinearLayout
    private lateinit var windowTitleBar: LinearLayout
    private lateinit var windowTitleText: TextView
    private lateinit var urlBarInline: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var sidebarScroll: ScrollView
    private lateinit var sidebarList: LinearLayout
    private lateinit var windowResizeGrip: TextView

    private lateinit var btnTitleMute: TextView
    private lateinit var btnTitleRemote: TextView
    private lateinit var btnTitleSplit: TextView

    private lateinit var splitRootLayout: LinearLayout
    private lateinit var pane1Container: LinearLayout
    private lateinit var pane1QuickBarScroll: HorizontalScrollView
    private lateinit var pane1QuickBar: LinearLayout
    private lateinit var splitDivider: FrameLayout
    private lateinit var pane2Container: LinearLayout
    private lateinit var pane2QuickBar: LinearLayout

    private lateinit var webView: WebView
    private lateinit var webView2: WebView
    private lateinit var appsRecyclerView: RecyclerView
    private lateinit var settingsScroll: ScrollView
    private lateinit var settingsContainer: LinearLayout

    private lateinit var dockWrapper: FrameLayout
    private lateinit var dockGlassBg: View
    private lateinit var dockItemsRow: LinearLayout

    private lateinit var remoteDpadPanel: LinearLayout
    private lateinit var remoteDragHandle: TextView

    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var fullscreenFloatingControls: LinearLayout
    private lateinit var btnFsDragHandle: TextView
    private lateinit var btnFsMute: TextView

    private lateinit var spotlightOverlay: FrameLayout
    private lateinit var spotlightCard: LinearLayout
    private lateinit var spotlightInput: EditText
    private lateinit var spotlightResults: LinearLayout

    private lateinit var controlCenterOverlay: FrameLayout
    private lateinit var controlCenterCard: LinearLayout

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var currentAppId = "tv"
    private var isDarkMode = false
    private var isTrueFullscreen = false
    private var isSplitMode = false
    private var isWindowOpen = true
    private var isMuted = false
    private var isRemoteVisible = false
    private var activeWebIsSecondary = false
    private var pausedForOverlay = false
    private var dockIconDp = 46
    private var splitWeightLeft = 0.5f

    private var savedWinLeft = 0
    private var savedWinTop = 0
    private var savedWinWidth = ViewGroup.LayoutParams.MATCH_PARENT
    private var savedWinHeight = ViewGroup.LayoutParams.MATCH_PARENT
    private var hasCustomWinBounds = false

    private var currentLat: Double? = null
    private var currentLng: Double? = null
    private var currentAcc: Float = 15f
    private var currentSpeedMs: Float = 0f
    private var currentHeading: Float = 0f

    private var latestReleaseInfo: ReleaseInfo? = null
    private var updateStatusText: String = "ยังไม่ได้ตรวจสอบ (เวอร์ชันปัจจุบัน v${BuildConfig.VERSION_NAME})"

    private var locationManager: LocationManager? = null
    private var isGpsListening = false
    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocationUpdate(location)
        }

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val dockItemViews = mutableMapOf<String, LinearLayout>()
    private val dockDotViews = mutableMapOf<String, View>()

    private val uiHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateStatusClockAndBattery()
            val shouldBeDark = prefs.isCurrentlyDark()
            if (shouldBeDark != isDarkMode) {
                isDarkMode = shouldBeDark
                applyTheme()
                setupDock()
                if (currentAppId == "settings") buildSettingsPanel()
            }
            uiHandler.postDelayed(this, 15000)
        }
    }

    private val wallpaperPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { saveAndApplyCustomWallpaper(it) }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            startGpsTracking()
            if (currentAppId == "maps") {
                WebConfigHelper.loadSmartUrl(webView, WebConfigHelper.defaultMapUrl(currentLat, currentLng))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = DrivePrefs(this)
        isDarkMode = prefs.isCurrentlyDark()
        dockIconDp = prefs.dockSizeDp
        splitWeightLeft = prefs.splitWeightLeft

        currentLat = prefs.lastLat
        currentLng = prefs.lastLng
        currentAcc = prefs.lastAccuracy
        currentHeading = prefs.lastHeading

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        bindViews()
        setupWebViewInstance(webView, isPrimary = true)
        setupWebViewInstance(webView2, isPrimary = false)
        setupMenuAndWindowControls()
        setupWindowDragAndResize()
        setupSplitScreenControls()
        setupRemoteDpad()
        setupFullscreenExitDrag()
        setupDock()
        setupSpotlight()
        setupBackHandler()

        applyTheme()
        applySavedWallpaper()
        ensureLocationPermission()
        restoreSavedWorkspace()
        uiHandler.post(clockRunnable)
        quietlyCheckUpdates()
    }

    override fun onResume() {
        super.onResume()
        if (pausedForOverlay) {
            pausedForOverlay = false
            webView.onResume()
            if (webView.url.isNullOrBlank() || webView.url == "about:blank") {
                val u1 = prefs.lastUrl1
                if (u1.startsWith("http")) WebConfigHelper.loadSmartUrl(webView, u1)
            }
            if (isSplitMode) {
                webView2.onResume()
                if (webView2.url.isNullOrBlank() || webView2.url == "about:blank") {
                    val u2 = prefs.lastUrl2
                    if (u2.startsWith("http")) WebConfigHelper.loadSmartUrl(webView2, u2)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(clockRunnable)
        stopGpsTracking()
    }

    private fun handleLocationUpdate(location: Location) {
        currentLat = location.latitude
        currentLng = location.longitude
        currentAcc = if (location.hasAccuracy()) location.accuracy else 15f
        currentSpeedMs = if (location.hasSpeed()) location.speed else 0f
        currentHeading = if (location.hasBearing()) location.bearing else currentHeading

        prefs.saveLastLocation(location.latitude, location.longitude, currentAcc, currentHeading)

        val kmh = (currentSpeedMs * 3.6f).roundToInt().coerceAtLeast(0)
        menuSpeed.text = "$kmh km/h"

        WebConfigHelper.pushGpsUpdate(
            webView,
            location.latitude,
            location.longitude,
            currentAcc,
            currentSpeedMs,
            currentHeading
        )
        if (isSplitMode) {
            WebConfigHelper.pushGpsUpdate(
                webView2,
                location.latitude,
                location.longitude,
                currentAcc,
                currentSpeedMs,
                currentHeading
            )
        }
    }

    private fun ensureLocationPermission() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        } else {
            startGpsTracking()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsTracking() {
        if (isGpsListening) return
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) return

        try {
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            locationManager = lm

            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var bestLoc: Location? = null
            providers.forEach { p ->
                try {
                    val loc = lm.getLastKnownLocation(p)
                    if (loc != null && (bestLoc == null || loc.time > bestLoc!!.time)) {
                        bestLoc = loc
                    }
                } catch (_: Exception) { }
            }
            bestLoc?.let { handleLocationUpdate(it) }

            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 1f, gpsListener)
                isGpsListening = true
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 5f, gpsListener)
                isGpsListening = true
            }
            if (lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 3000L, 2f, gpsListener)
                isGpsListening = true
            }
        } catch (_: Exception) { }
    }

    private fun stopGpsTracking() {
        if (!isGpsListening) return
        try {
            locationManager?.removeUpdates(gpsListener)
        } catch (_: Exception) { }
        isGpsListening = false
    }

    private fun restoreSavedWorkspace() {
        val lastApp = prefs.lastAppId
        val savedUrl1 = prefs.lastUrl1
        val savedUrl2 = prefs.lastUrl2
        val wasSplit = prefs.isSplitMode

        openApp(lastApp, overrideUrl = savedUrl1.ifBlank { null })

        if (prefs.hasCustomWinBounds) {
            rootFrame.post {
                val maxW = rootFrame.width.coerceAtLeast(dp(400))
                val maxH = (rootFrame.height - dp(40)).coerceAtLeast(dp(260))
                val w = prefs.winWidth.coerceIn(dp(360), maxW)
                val h = prefs.winHeight.coerceIn(dp(240), maxH)
                val l = prefs.winLeft.coerceIn(0, (maxW - dp(120)).coerceAtLeast(0))
                val t = prefs.winTop.coerceIn(dp(34), (maxH - dp(100)).coerceAtLeast(dp(34)))
                val lp = FrameLayout.LayoutParams(w, h).apply {
                    leftMargin = l
                    topMargin = t
                }
                windowContainer.layoutParams = lp
                hasCustomWinBounds = true
            }
        }

        if (wasSplit && lastApp !in listOf("apps", "settings")) {
            toggleSplitMode(true, overrideRightUrl = savedUrl2.ifBlank { null })
        }
    }

    private fun quietlyCheckUpdates() {
        UpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME) { result ->
            result.onSuccess { info ->
                latestReleaseInfo = info
                updateStatusText = if (info.hasUpdate) {
                    "พบเวอร์ชันใหม่ v${info.remoteVersion} (${info.title})"
                } else {
                    "เป็นเวอร์ชันล่าสุดแล้ว (v${BuildConfig.VERSION_NAME})"
                }
                if (info.hasUpdate) {
                    Toast.makeText(
                        this,
                        "มี DriveHub เวอร์ชันใหม่ v${info.remoteVersion} เปิดตั้งค่าเพื่อดาวน์โหลด",
                        Toast.LENGTH_LONG
                    ).show()
                }
                if (currentAppId == "settings") buildSettingsPanel()
            }
        }
    }

    private fun bindViews() {
        rootFrame = findViewById(R.id.rootFrame)
        wallpaperView = findViewById(R.id.wallpaperView)
        menuBar = findViewById(R.id.menuBar)
        menuAppTitle = findViewById(R.id.menuAppTitle)
        menuBtnMute = findViewById(R.id.menuBtnMute)
        menuSpeed = findViewById(R.id.menuSpeed)
        menuBattery = findViewById(R.id.menuBattery)
        menuClock = findViewById(R.id.menuClock)

        windowContainer = findViewById(R.id.windowContainer)
        windowCardOuter = findViewById(R.id.windowCardOuter)
        windowCard = findViewById(R.id.windowCard)
        windowTitleBar = findViewById(R.id.windowTitleBar)
        windowTitleText = findViewById(R.id.windowTitleText)
        urlBarInline = findViewById(R.id.urlBarInline)
        urlInput = findViewById(R.id.urlInput)
        sidebarScroll = findViewById(R.id.sidebarScroll)
        sidebarList = findViewById(R.id.sidebarList)
        windowResizeGrip = findViewById(R.id.windowResizeGrip)

        btnTitleMute = findViewById(R.id.btnTitleMute)
        btnTitleRemote = findViewById(R.id.btnTitleRemote)
        btnTitleSplit = findViewById(R.id.btnTitleSplit)

        splitRootLayout = findViewById(R.id.splitRootLayout)
        pane1Container = findViewById(R.id.pane1Container)
        pane1QuickBarScroll = findViewById(R.id.pane1QuickBarScroll)
        pane1QuickBar = findViewById(R.id.pane1QuickBar)
        splitDivider = findViewById(R.id.splitDivider)
        pane2Container = findViewById(R.id.pane2Container)
        pane2QuickBar = findViewById(R.id.pane2QuickBar)

        webView = findViewById(R.id.webView)
        webView2 = findViewById(R.id.webView2)
        appsRecyclerView = findViewById(R.id.appsRecyclerView)
        settingsScroll = findViewById(R.id.settingsScroll)
        settingsContainer = findViewById(R.id.settingsContainer)

        dockWrapper = findViewById(R.id.dockWrapper)
        dockGlassBg = findViewById(R.id.dockGlassBg)
        dockItemsRow = findViewById(R.id.dockItemsRow)

        remoteDpadPanel = findViewById(R.id.remoteDpadPanel)
        remoteDragHandle = findViewById(R.id.remoteDragHandle)

        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        fullscreenFloatingControls = findViewById(R.id.fullscreenFloatingControls)
        btnFsDragHandle = findViewById(R.id.btnFsDragHandle)
        btnFsMute = findViewById(R.id.btnFsMute)

        spotlightOverlay = findViewById(R.id.spotlightOverlay)
        spotlightCard = findViewById(R.id.spotlightCard)
        spotlightInput = findViewById(R.id.spotlightInput)
        spotlightResults = findViewById(R.id.spotlightResults)

        controlCenterOverlay = findViewById(R.id.controlCenterOverlay)
        controlCenterCard = findViewById(R.id.controlCenterCard)

        wallpaperView.setOnLongClickListener {
            openApp("settings")
            true
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun setupWebViewInstance(targetWebView: WebView, isPrimary: Boolean) {
        WebConfigHelper.configureWebView(targetWebView)

        targetWebView.setOnTouchListener { _, _ ->
            activeWebIsSecondary = !isPrimary
            false
        }

        targetWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (WebConfigHelper.isMapsExternalLaunch(url)) {
                    try {
                        val intent = if (url.startsWith("intent:", true)) {
                            Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                        } else {
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        }
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "หากต้องการนำทางด้วยเสียง กรุณาลงแอป Google Maps เพิ่มในเครื่อง",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return true
                }
                if (WebConfigHelper.isBlockedStoreRedirect(url)) {
                    Toast.makeText(this@MainActivity, "บล็อกการเด้งไปสโตร์ (ใช้งานโหมดเว็บ)", Toast.LENGTH_SHORT).show()
                    return true
                }
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    if (isPrimary) urlInput.setText(url)
                    val targetUa = WebConfigHelper.targetUaFor(url)
                    if (view != null && view.settings.userAgentString != targetUa) {
                        WebConfigHelper.loadSmartUrl(view, url)
                        return true
                    }
                    return false
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                WebConfigHelper.injectDesktopSpoofIfNeeded(view, url)
                WebConfigHelper.injectGpsBridge(
                    view,
                    currentLat ?: prefs.lastLat,
                    currentLng ?: prefs.lastLng,
                    currentAcc,
                    currentSpeedMs,
                    currentHeading
                )
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                runOnUiThread {
                    val crashed = view ?: return@runOnUiThread
                    val parent = crashed.parent as? ViewGroup ?: return@runOnUiThread
                    val idx = parent.indexOfChild(crashed)
                    val lp = crashed.layoutParams
                    val lastUrl = if (isPrimary) prefs.lastUrl1 else prefs.lastUrl2
                    parent.removeView(crashed)
                    try { crashed.destroy() } catch (_: Exception) {}
                    val fresh = WebView(this@MainActivity).apply { layoutParams = lp }
                    parent.addView(fresh, idx)
                    if (isPrimary) webView = fresh else webView2 = fresh
                    setupWebViewInstance(fresh, isPrimary)
                    setupSplitScreenControls()
                    if (lastUrl.startsWith("http")) WebConfigHelper.loadSmartUrl(fresh, lastUrl)
                    Toast.makeText(this@MainActivity, "กู้คืนหน้าเว็บอัตโนมัติ (RAM เต็ม)", Toast.LENGTH_SHORT).show()
                }
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && url.startsWith("http")) {
                    if (isPrimary) {
                        urlInput.setText(url)
                        prefs.lastUrl1 = url
                    } else {
                        prefs.lastUrl2 = url
                    }
                }
                WebConfigHelper.injectDesktopSpoofIfNeeded(view, url)
                WebConfigHelper.injectGpsBridge(
                    view,
                    currentLat ?: prefs.lastLat,
                    currentLng ?: prefs.lastLng,
                    currentAcc,
                    currentSpeedMs,
                    currentHeading
                )
                WebConfigHelper.applyMuteState(view, isMuted)
                CookieManager.getInstance().flush()
            }
        }

        targetWebView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.let { runOnUiThread { it.grant(it.resources) } }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, true, true)
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.removeAllViews()
                if (view != null) {
                    fullscreenContainer.addView(
                        view,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
                fullscreenContainer.visibility = View.VISIBLE
                menuBar.visibility = View.GONE
                dockWrapper.visibility = View.GONE
                showPersistentFullscreenControls(true)
                applySystemImmersive(true)
            }

            override fun onHideCustomView() {
                hideCustomView()
            }
        }
    }

    private fun activeWebView(): WebView = if (isSplitMode && activeWebIsSecondary) webView2 else webView

    private fun toggleMute() {
        isMuted = !isMuted
        WebConfigHelper.applyMuteState(webView, isMuted)
        WebConfigHelper.applyMuteState(webView2, isMuted)
        val icon = if (isMuted) "🔇" else "🔊"
        btnTitleMute.text = icon
        btnFsMute.text = icon
        menuBtnMute.text = if (isMuted) "🔇 ปิดเสียง" else "🔊 เสียง"
        Toast.makeText(this, if (isMuted) "ปิดเสียงเว็บแล้ว" else "เปิดเสียงเว็บแล้ว", Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupRemoteDpad() {
        remoteDpadPanel.background = GradientDrawable().apply {
            setColor(Color.parseColor("#E61C1C1E"))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#55FFFFFF"))
        }

        val btnBg = roundedRect("#3A3A3C", 10)
        listOf(
            R.id.btnRemoteUp to KeyEvent.KEYCODE_DPAD_UP,
            R.id.btnRemoteDown to KeyEvent.KEYCODE_DPAD_DOWN,
            R.id.btnRemoteLeft to KeyEvent.KEYCODE_DPAD_LEFT,
            R.id.btnRemoteRight to KeyEvent.KEYCODE_DPAD_RIGHT,
            R.id.btnRemoteBack to KeyEvent.KEYCODE_ESCAPE,
            R.id.btnRemotePlay to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        ).forEach { (id, keyCode) ->
            findViewById<TextView>(id).apply {
                background = btnBg.constantState?.newDrawable()?.mutate()
                setOnClickListener {
                    WebConfigHelper.sendRemoteKey(activeWebView(), keyCode)
                }
            }
        }

        findViewById<TextView>(R.id.btnRemoteOk).apply {
            background = roundedRect("#007AFF", 12)
            setOnClickListener {
                WebConfigHelper.sendRemoteKey(activeWebView(), KeyEvent.KEYCODE_ENTER)
            }
        }

        findViewById<View>(R.id.btnRemoteClose).setOnClickListener { toggleRemotePanel(false) }

        var dX = 0f
        var dY = 0f
        remoteDragHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dX = remoteDpadPanel.x - event.rawX
                    dY = remoteDpadPanel.y - event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxX = (rootFrame.width - remoteDpadPanel.width).toFloat().coerceAtLeast(0f)
                    val maxY = (rootFrame.height - remoteDpadPanel.height).toFloat().coerceAtLeast(0f)
                    remoteDpadPanel.x = (event.rawX + dX).coerceIn(0f, maxX)
                    remoteDpadPanel.y = (event.rawY + dY).coerceIn(0f, maxY)
                    true
                }
                else -> false
            }
        }
    }

    private fun toggleRemotePanel(show: Boolean) {
        isRemoteVisible = show
        remoteDpadPanel.visibility = if (show) View.VISIBLE else View.GONE
        if (show) remoteDpadPanel.bringToFront()
        btnTitleRemote.background = roundedRect(
            if (show) "#FF9500" else if (isDarkMode) "#3A3A3C" else "#E5E5EA",
            8
        )
        btnTitleRemote.setTextColor(
            if (show) Color.WHITE else if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F")
        )
    }

    private fun hideCustomView() {
        val cb = customViewCallback
        customView = null
        customViewCallback = null
        fullscreenContainer.removeAllViews()
        fullscreenContainer.visibility = View.GONE
        cb?.onCustomViewHidden()
        if (!isTrueFullscreen) {
            menuBar.visibility = View.VISIBLE
            dockWrapper.visibility = View.VISIBLE
            showPersistentFullscreenControls(false)
            applySystemImmersive(false)
        }
    }

    private fun showPersistentFullscreenControls(show: Boolean) {
        if (show) {
            fullscreenFloatingControls.visibility = View.VISIBLE
            fullscreenFloatingControls.alpha = 0.88f
            fullscreenFloatingControls.bringToFront()
        } else {
            fullscreenFloatingControls.visibility = View.GONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFullscreenExitDrag() {
        var dX = 0f
        var dY = 0f
        btnFsDragHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dX = fullscreenFloatingControls.x - event.rawX
                    dY = fullscreenFloatingControls.y - event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val newX = (event.rawX + dX).coerceIn(0f, (rootFrame.width - fullscreenFloatingControls.width).toFloat().coerceAtLeast(0f))
                    val newY = (event.rawY + dY).coerceIn(0f, (rootFrame.height - fullscreenFloatingControls.height).toFloat().coerceAtLeast(0f))
                    fullscreenFloatingControls.x = newX
                    fullscreenFloatingControls.y = newY
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupWindowDragAndResize() {
        var startRawX = 0f
        var startRawY = 0f
        var startLeft = 0
        var startTop = 0
        var dragging = false

        windowTitleText.setOnTouchListener { _, event ->
            if (isTrueFullscreen) return@setOnTouchListener false
            val lp = windowContainer.layoutParams as FrameLayout.LayoutParams
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (!hasCustomWinBounds) {
                        lp.width = windowContainer.width
                        lp.height = windowContainer.height
                        lp.leftMargin = windowContainer.left
                        lp.topMargin = windowContainer.top
                        lp.rightMargin = 0
                        lp.bottomMargin = 0
                        windowContainer.layoutParams = lp
                        hasCustomWinBounds = true
                    }
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startLeft = lp.leftMargin
                    startTop = lp.topMargin
                    dragging = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging) return@setOnTouchListener false
                    val dx = (event.rawX - startRawX).toInt()
                    val dy = (event.rawY - startRawY).toInt()
                    lp.leftMargin = (startLeft + dx).coerceIn(-lp.width / 2, rootFrame.width - dp(120))
                    lp.topMargin = (startTop + dy).coerceIn(dp(34), rootFrame.height - dp(100))
                    windowContainer.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        prefs.saveWindowBounds(lp.leftMargin, lp.topMargin, lp.width, lp.height)
                    }
                    true
                }
                else -> false
            }
        }

        var resizeStartX = 0f
        var resizeStartY = 0f
        var resizeStartW = 0
        var resizeStartH = 0
        windowResizeGrip.setOnTouchListener { _, event ->
            if (isTrueFullscreen) return@setOnTouchListener false
            val lp = windowContainer.layoutParams as FrameLayout.LayoutParams
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (!hasCustomWinBounds) {
                        lp.width = windowContainer.width
                        lp.height = windowContainer.height
                        lp.leftMargin = windowContainer.left
                        lp.topMargin = windowContainer.top
                        lp.rightMargin = 0
                        lp.bottomMargin = 0
                        windowContainer.layoutParams = lp
                        hasCustomWinBounds = true
                    }
                    resizeStartX = event.rawX
                    resizeStartY = event.rawY
                    resizeStartW = lp.width
                    resizeStartH = lp.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - resizeStartX).toInt()
                    val dy = (event.rawY - resizeStartY).toInt()
                    lp.width = (resizeStartW + dx).coerceIn(dp(360), rootFrame.width)
                    lp.height = (resizeStartH + dy).coerceIn(dp(240), rootFrame.height - dp(40))
                    windowContainer.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.saveWindowBounds(lp.leftMargin, lp.topMargin, lp.width, lp.height)
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSplitScreenControls() {
        buildQuickBar(pane1QuickBar, webView, labelPrefix = "จอซ้าย")
        buildQuickBar(pane2QuickBar, webView2, labelPrefix = "จอขวา")

        splitDivider.setOnTouchListener { _, event ->
            if (!isSplitMode) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val loc = IntArray(2)
                    splitRootLayout.getLocationOnScreen(loc)
                    val totalW = splitRootLayout.width.toFloat().coerceAtLeast(1f)
                    val relX = (event.rawX - loc[0]).coerceIn(totalW * 0.2f, totalW * 0.8f)
                    splitWeightLeft = relX / totalW
                    applySplitWeights()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.splitWeightLeft = splitWeightLeft
                    true
                }
                else -> false
            }
        }
    }

    private fun buildQuickBar(container: LinearLayout, targetWeb: WebView, labelPrefix: String) {
        container.removeAllViews()
        container.addView(TextView(this).apply {
            text = "$labelPrefix:"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#A1A1A6"))
            setPadding(dp(6), dp(4), dp(8), dp(4))
        })

        val quickItems = mutableListOf(
            "Maps" to "MAPS_DYNAMIC",
            "TV" to "https://mono29.com/livetv",
            "YT QR" to "https://www.youtube.com/tv",
            "YT" to "https://m.youtube.com",
            "Mono" to "https://www.monomax.me",
            "Game" to "https://poki.com"
        )
        prefs.getBookmarks().forEach { bm ->
            quickItems.add("★ ${bm.name}" to bm.url)
        }

        quickItems.forEach { (title, url) ->
            container.addView(TextView(this).apply {
                text = title
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = roundedRect("#3A3A3C", 6)
                setPadding(dp(9), dp(4), dp(9), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5) }
                setOnClickListener {
                    if (url == "MAPS_DYNAMIC") {
                        ensureLocationPermission()
                        WebConfigHelper.loadSmartUrl(
                            targetWeb,
                            WebConfigHelper.defaultMapUrl(currentLat ?: prefs.lastLat, currentLng ?: prefs.lastLng)
                        )
                    } else {
                        WebConfigHelper.loadSmartUrl(targetWeb, url)
                    }
                }
            })
        }

        container.addView(TextView(this).apply {
            text = "◀"
            textSize = 11f
            setTextColor(Color.WHITE)
            background = roundedRect("#48484A", 6)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(5) }
            setOnClickListener { if (targetWeb.canGoBack()) targetWeb.goBack() }
        })
    }

    private fun toggleSplitMode(enable: Boolean, overrideRightUrl: String? = null) {
        isSplitMode = enable
        prefs.isSplitMode = enable
        if (enable) {
            if (!isWindowOpen) openApp(currentAppId)
            webView.visibility = View.VISIBLE
            appsRecyclerView.visibility = View.GONE
            settingsScroll.visibility = View.GONE
            sidebarScroll.visibility = View.GONE
            pane1QuickBarScroll.visibility = View.VISIBLE
            splitDivider.visibility = View.VISIBLE
            pane2Container.visibility = View.VISIBLE
            try { webView2.onResume() } catch (_: Exception) {}
            applySplitWeights()

            if (!overrideRightUrl.isNullOrBlank()) {
                WebConfigHelper.loadSmartUrl(webView2, overrideRightUrl)
            } else if (webView2.url.isNullOrBlank()) {
                val defaultRight = if (currentAppId == "maps") {
                    "https://www.youtube.com/tv"
                } else {
                    ensureLocationPermission()
                    WebConfigHelper.defaultMapUrl(currentLat ?: prefs.lastLat, currentLng ?: prefs.lastLng)
                }
                WebConfigHelper.loadSmartUrl(webView2, defaultRight)
            }
            btnTitleSplit.apply {
                text = "ปิด 2 จอ"
                background = roundedRect("#34C759", 8)
                setTextColor(Color.WHITE)
            }
        } else {
            pane1QuickBarScroll.visibility = View.GONE
            splitDivider.visibility = View.GONE
            pane2Container.visibility = View.GONE
            try { webView2.onPause(); webView2.loadUrl("about:blank") } catch (_: Exception) {}
            (pane1Container.layoutParams as LinearLayout.LayoutParams).weight = 1f
            pane1Container.requestLayout()
            if (!isTrueFullscreen && currentAppId in listOf("maps", "tv", "yt", "mono", "netflix", "game", "safari")) {
                sidebarScroll.visibility = View.VISIBLE
            }
            btnTitleSplit.apply {
                text = "แบ่ง 2 จอ"
                setTextColor(if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F"))
                background = roundedRect(if (isDarkMode) "#3A3A3C" else "#E5E5EA", 8)
            }
        }
    }

    private fun applySplitWeights() {
        val leftW = splitWeightLeft.coerceIn(0.20f, 0.80f)
        val rightW = 1f - leftW
        (pane1Container.layoutParams as LinearLayout.LayoutParams).weight = leftW
        (pane2Container.layoutParams as LinearLayout.LayoutParams).weight = rightW
        pane1Container.requestLayout()
        pane2Container.requestLayout()
    }

    private fun setupMenuAndWindowControls() {
        findViewById<View>(R.id.btnTrafficRed).apply {
            background = circleDrawable("#FF5F56")
            setOnClickListener { hideWindowToDesktop() }
        }
        findViewById<View>(R.id.btnTrafficYellow).apply {
            background = circleDrawable("#FFBD2E")
            setOnClickListener { resetWindowBounds() }
        }
        findViewById<View>(R.id.btnTrafficGreen).apply {
            background = circleDrawable("#27C93F")
            setOnClickListener { setTrueFullscreen(!isTrueFullscreen) }
        }

        findViewById<View>(R.id.menuBtnView).setOnClickListener { setTrueFullscreen(!isTrueFullscreen) }
        findViewById<View>(R.id.menuBtnSplit).setOnClickListener { toggleSplitMode(!isSplitMode) }
        findViewById<View>(R.id.menuBtnRemote).setOnClickListener { toggleRemotePanel(!isRemoteVisible) }
        menuBtnMute.setOnClickListener { toggleMute() }
        findViewById<View>(R.id.menuBtnWallpaper).setOnClickListener { wallpaperPicker.launch("image/*") }
        findViewById<View>(R.id.menuBtnPip).setOnClickListener {
            launchOverlayMode(webView.url ?: "https://www.youtube.com/tv", currentAppId, isSplitMode)
        }
        findViewById<View>(R.id.menuBtnSearch).setOnClickListener { openSpotlight() }
        findViewById<View>(R.id.menuBtnControl).setOnClickListener { openControlCenter() }

        findViewById<View>(R.id.btnTitleBack).setOnClickListener {
            val target = activeWebView()
            if (target.canGoBack()) target.goBack()
        }
        findViewById<View>(R.id.btnTitleReload).setOnClickListener {
            webView.reload()
            if (isSplitMode) webView2.reload()
        }
        findViewById<View>(R.id.btnTitleClearCache).setOnClickListener {
            WebConfigHelper.clearCacheKeepingCookies(activeWebView())
            Toast.makeText(this, "ล้างแคชและรีโหลดเว็บแล้ว (คงบัญชีล็อกอินเดิมไว้)", Toast.LENGTH_SHORT).show()
        }
        btnTitleMute.setOnClickListener { toggleMute() }
        btnTitleRemote.setOnClickListener { toggleRemotePanel(!isRemoteVisible) }
        btnTitleSplit.setOnClickListener { toggleSplitMode(!isSplitMode) }
        findViewById<View>(R.id.btnTitleFullscreen).setOnClickListener { setTrueFullscreen(true) }
        findViewById<View>(R.id.btnTitlePip).setOnClickListener {
            launchOverlayMode(webView.url ?: "https://www.youtube.com/tv", currentAppId, isSplitMode)
        }

        findViewById<View>(R.id.btnGo).setOnClickListener { loadUrlFromBar() }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                loadUrlFromBar()
                true
            } else false
        }

        findViewById<View>(R.id.btnExitFullscreen).setOnClickListener {
            if (customView != null) hideCustomView()
            if (isTrueFullscreen) setTrueFullscreen(false)
        }
        btnFsMute.setOnClickListener { toggleMute() }
        findViewById<View>(R.id.btnFsRemote).setOnClickListener { toggleRemotePanel(!isRemoteVisible) }
        findViewById<View>(R.id.btnFsPip).setOnClickListener {
            if (customView != null) hideCustomView()
            if (isTrueFullscreen) setTrueFullscreen(false)
            launchOverlayMode(webView.url ?: "https://www.youtube.com/tv", currentAppId, isSplitMode)
        }

        spotlightOverlay.setOnClickListener { spotlightOverlay.visibility = View.GONE }
        spotlightCard.setOnClickListener { }
        controlCenterOverlay.setOnClickListener { controlCenterOverlay.visibility = View.GONE }
        controlCenterCard.setOnClickListener { }
    }

    private fun resetWindowBounds() {
        hasCustomWinBounds = false
        prefs.clearWindowBounds()
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ).apply {
            setMargins(dp(16), dp(42), dp(16), dp(92))
        }
        windowContainer.layoutParams = lp
    }

    private fun setupDock() {
        dockItemsRow.removeAllViews()
        dockItemViews.clear()
        dockDotViews.clear()

        data class DockSpec(val id: String, val iconRes: Int?, val drawable: Drawable?, val pkg: String?)

        val baseItems = mutableListOf(
            DockSpec("desktop", R.drawable.ic_dock_finder, null, null),
            DockSpec("apps", R.drawable.ic_dock_launchpad, null, null),
            DockSpec("safari", R.drawable.ic_dock_safari, null, null),
            DockSpec("maps", R.drawable.ic_dock_maps, null, null),
            DockSpec("tv", R.drawable.ic_dock_tv, null, null),
            DockSpec("yt", R.drawable.ic_dock_youtube, null, null),
            DockSpec("mono", R.drawable.ic_dock_mono, null, null),
            DockSpec("netflix", R.drawable.ic_dock_netflix, null, null),
            DockSpec("game", R.drawable.ic_dock_game, null, null),
            DockSpec("settings", R.drawable.ic_dock_settings, null, null)
        )

        val pinned = prefs.getPinnedApps()
        val pinnedSpecs = pinned.mapNotNull { app ->
            try {
                val icon = packageManager.getApplicationIcon(app.packageName)
                DockSpec("pin:${app.packageName}", null, icon, app.packageName)
            } catch (_: Exception) {
                null
            }
        }

        val allItems = baseItems + pinnedSpecs + listOf(DockSpec("pip", R.drawable.ic_dock_pip, null, null))

        val screenWidthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
        val totalCount = allItems.size
        val maxFitDp = ((screenWidthDp - 80) / totalCount).coerceIn(30, dockIconDp)
        val effectiveIconDp = minOf(dockIconDp, maxFitDp)

        allItems.forEachIndexed { index, spec ->
            if (index == baseItems.size && pinnedSpecs.isNotEmpty()) {
                addDockDivider()
            }
            if (index == allItems.lastIndex) {
                addDockDivider()
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(3), 0, dp(3), 0) }
            }

            val iconView = ImageView(this).apply {
                val sizePx = dp(effectiveIconDp)
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                if (spec.iconRes != null) setImageResource(spec.iconRes)
                else if (spec.drawable != null) setImageDrawable(spec.drawable)
                scaleType = ImageView.ScaleType.FIT_CENTER
                elevation = dp(4).toFloat()
            }

            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(5), dp(5)).apply {
                    topMargin = dp(4)
                }
                background = circleDrawable(if (isDarkMode) "#FFFFFF" else "#1D1D1F")
                visibility = View.INVISIBLE
            }

            col.addView(iconView)
            col.addView(dot)

            col.setOnClickListener {
                animateDockPop(spec.id)
                when {
                    spec.pkg != null -> launchPackage(spec.pkg)
                    spec.id == "desktop" -> hideWindowToDesktop()
                    spec.id == "pip" -> launchOverlayMode(webView.url ?: "https://www.youtube.com/tv", currentAppId, isSplitMode)
                    else -> openApp(spec.id)
                }
            }

            dockItemViews[spec.id] = col
            dockDotViews[spec.id] = dot
            dockItemsRow.addView(col)
        }
        highlightActiveDockItem()
    }

    private fun addDockDivider() {
        val divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(36)).apply {
                setMargins(dp(5), 0, dp(5), dp(12))
            }
            setBackgroundColor(if (isDarkMode) Color.parseColor("#44FFFFFF") else Color.parseColor("#33000000"))
        }
        dockItemsRow.addView(divider)
    }

    private fun animateDockPop(selectedId: String) {
        dockItemViews.forEach { (id, view) ->
            val icon = view.getChildAt(0)
            if (id == selectedId) {
                icon.animate()
                    .scaleX(1.30f)
                    .scaleY(1.30f)
                    .translationY(-dp(20).toFloat())
                    .setDuration(220)
                    .setInterpolator(OvershootInterpolator(1.6f))
                    .start()
            } else {
                icon.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .translationY(0f)
                    .setDuration(180)
                    .start()
            }
        }
    }

    private fun highlightActiveDockItem() {
        dockDotViews.forEach { (id, dot) ->
            dot.visibility = if (isWindowOpen && id == currentAppId) View.VISIBLE else View.INVISIBLE
        }
        if (isWindowOpen) animateDockPop(currentAppId) else animateDockPop("desktop")
    }

    private fun hideWindowToDesktop() {
        if (customView != null) hideCustomView()
        if (isTrueFullscreen) setTrueFullscreen(false)
        isWindowOpen = false
        windowContainer.visibility = View.GONE
        menuAppTitle.text = "Finder"
        highlightActiveDockItem()
    }

    private fun openApp(appId: String, overrideUrl: String? = null) {
        currentAppId = appId
        prefs.lastAppId = appId
        isWindowOpen = true
        windowContainer.visibility = View.VISIBLE

        webView.visibility = View.GONE
        appsRecyclerView.visibility = View.GONE
        settingsScroll.visibility = View.GONE
        sidebarScroll.visibility = View.GONE
        urlBarInline.visibility = View.GONE
        windowTitleText.visibility = View.VISIBLE

        if (appId == "apps" || appId == "settings") {
            if (isSplitMode) toggleSplitMode(false)
        }

        when (appId) {
            "maps" -> {
                ensureLocationPermission()
                setTitles("Google Maps")
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                val mapItems = WebConfigHelper.mapShortcutsFor(
                    currentLat ?: prefs.lastLat,
                    currentLng ?: prefs.lastLng
                )
                populateSidebar("Google Maps", mapItems, overrideUrl)
            }
            "tv" -> {
                setTitles("ทีวีสด (Live TV)")
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                populateSidebar("ช่องทีวีดิจิทัลไทย", WebConfigHelper.tvChannels, overrideUrl)
            }
            "yt" -> {
                setTitles("YouTube (QR Login)")
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                populateSidebar("YouTube", WebConfigHelper.youtubeShortcuts, overrideUrl)
            }
            "mono" -> {
                setTitles("Mono / Monomax")
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                populateSidebar("Mono / Monomax", WebConfigHelper.monoShortcuts, overrideUrl)
            }
            "netflix" -> {
                setTitles("Netflix")
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                populateSidebar("Netflix", WebConfigHelper.netflixShortcuts, overrideUrl)
            }
            "game" -> {
                setTitles("เกม (Cloud & Web)")
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                populateSidebar("เกมยอดนิยม", WebConfigHelper.gameShortcuts, overrideUrl)
            }
            "safari" -> {
                setTitles("Safari & เว็บโปรด")
                windowTitleText.visibility = View.GONE
                urlBarInline.visibility = View.VISIBLE
                webView.visibility = View.VISIBLE
                if (!isSplitMode) sidebarScroll.visibility = View.VISIBLE
                val bmItems = mutableListOf("Google" to "https://www.google.com")
                prefs.getBookmarks().forEach { bm -> bmItems.add("★ ${bm.name}" to bm.url) }
                populateSidebar("เว็บโปรด (Bookmarks)", bmItems, overrideUrl ?: webView.url)
            }
            "apps" -> {
                setTitles("Launchpad • แตะเปิด / กดค้างปักหมุดลง Dock")
                appsRecyclerView.visibility = View.VISIBLE
                loadInstalledAppsGrid()
            }
            "settings" -> {
                setTitles("System Settings")
                settingsScroll.visibility = View.VISIBLE
                buildSettingsPanel()
            }
        }
        highlightActiveDockItem()
    }

    private fun setTitles(title: String) {
        menuAppTitle.text = title
        windowTitleText.text = title
    }

    private fun populateSidebar(header: String, items: List<Pair<String, String>>, overrideUrl: String? = null) {
        sidebarList.removeAllViews()

        val headerTv = TextView(this).apply {
            text = header
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (isDarkMode) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73"))
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }
        sidebarList.addView(headerTv)

        val allItems = items.toMutableList()
        if (currentAppId != "safari") {
            val bms = prefs.getBookmarks()
            if (bms.isNotEmpty()) {
                bms.forEach { bm -> allItems.add("★ ${bm.name}" to bm.url) }
            }
        }

        val rowViews = mutableListOf<TextView>()
        allItems.forEachIndexed { idx, (label, target) ->
            val tv = TextView(this).apply {
                text = label
                textSize = 13f
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
            }
            tv.setOnClickListener {
                rowViews.forEach { styleSidebarRow(it, false) }
                styleSidebarRow(tv, true)
                if (target.startsWith("APP:")) {
                    openMatchingInstalledApp(target.removePrefix("APP:"))
                } else {
                    WebConfigHelper.loadSmartUrl(webView, target)
                }
            }
            styleSidebarRow(tv, idx == 0 && overrideUrl.isNullOrBlank())
            rowViews.add(tv)
            sidebarList.addView(tv)
        }

        val targetUrl = overrideUrl?.takeIf { it.startsWith("http") }
            ?: allItems.firstOrNull { !it.second.startsWith("APP:") }?.second
        if (targetUrl != null) WebConfigHelper.loadSmartUrl(webView, targetUrl)
    }

    private fun styleSidebarRow(tv: TextView, active: Boolean) {
        if (active) {
            tv.setTextColor(Color.WHITE)
            tv.typeface = Typeface.DEFAULT_BOLD
            tv.background = roundedRect("#007AFF", 8)
        } else {
            tv.setTextColor(if (isDarkMode) Color.parseColor("#EBEBF5") else Color.parseColor("#1D1D1F"))
            tv.typeface = Typeface.DEFAULT
            tv.background = null
        }
    }

    private fun setTrueFullscreen(enable: Boolean) {
        isTrueFullscreen = enable
        applySystemImmersive(enable)

        if (enable) {
            if (!isWindowOpen) openApp(currentAppId)
            val curLp = windowContainer.layoutParams as FrameLayout.LayoutParams
            savedWinLeft = curLp.leftMargin
            savedWinTop = curLp.topMargin
            savedWinWidth = curLp.width
            savedWinHeight = curLp.height

            menuBar.visibility = View.GONE
            dockWrapper.visibility = View.GONE
            windowTitleBar.visibility = View.GONE
            sidebarScroll.visibility = View.GONE
            windowResizeGrip.visibility = View.GONE

            windowContainer.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            windowCard.background = GradientDrawable().apply { setColor(Color.BLACK) }
            showPersistentFullscreenControls(true)
        } else {
            menuBar.visibility = View.VISIBLE
            dockWrapper.visibility = View.VISIBLE
            windowTitleBar.visibility = View.VISIBLE
            windowResizeGrip.visibility = View.VISIBLE
            if (!isSplitMode && currentAppId in listOf("maps", "tv", "yt", "mono", "netflix", "game", "safari")) {
                sidebarScroll.visibility = View.VISIBLE
            }
            if (hasCustomWinBounds) {
                windowContainer.layoutParams = FrameLayout.LayoutParams(savedWinWidth, savedWinHeight).apply {
                    leftMargin = savedWinLeft
                    topMargin = savedWinTop
                }
            } else {
                resetWindowBounds()
            }
            showPersistentFullscreenControls(false)
            applyTheme()
        }
    }

    private fun applySystemImmersive(immersive: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (immersive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun buildSettingsPanel() {
        settingsContainer.removeAllViews()
        val textColor = if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F")
        val subColor = if (isDarkMode) Color.parseColor("#A1A1A6") else Color.parseColor("#6E6E73")
        val fieldBg = if (isDarkMode) "#2C2C2E" else "#E5E5EA"

        fun sectionTitle(txt: String) {
            settingsContainer.addView(TextView(this).apply {
                text = txt
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(textColor)
                setPadding(0, dp(14), 0, dp(6))
            })
        }

        fun subText(txt: String) {
            settingsContainer.addView(TextView(this).apply {
                text = txt
                textSize = 12f
                setTextColor(subColor)
                setPadding(0, 0, 0, dp(8))
            })
        }

        fun actionPill(label: String, bgHex: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = roundedRect(bgHex, 10)
                setPadding(dp(14), dp(9), dp(14), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, dp(8), dp(8)) }
                setOnClickListener { onClick() }
            }
        }

        sectionTitle("อัปเดตซอฟต์แวร์ (In-App Update)")
        subText(updateStatusText)
        val updRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        updRow.addView(actionPill("เช็กอัปเดตจาก GitHub", "#007AFF") {
            updateStatusText = "กำลังตรวจสอบเวอร์ชันล่าสุด..."
            buildSettingsPanel()
            UpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME) { res ->
                res.onSuccess { info ->
                    latestReleaseInfo = info
                    updateStatusText = if (info.hasUpdate) {
                        "พบเวอร์ชันใหม่ v${info.remoteVersion} — ${info.title}"
                    } else {
                        "ใช้งานเวอร์ชันล่าสุดแล้ว (v${BuildConfig.VERSION_NAME})"
                    }
                    buildSettingsPanel()
                }.onFailure { err ->
                    updateStatusText = "ตรวจสอบไม่สำเร็จ: ${err.message}"
                    buildSettingsPanel()
                }
            }
        })
        val dlUrl = latestReleaseInfo?.downloadUrl
            ?: "https://github.com/Nicksira/DriveHub/releases/latest/download/DriveHub-Sealion7.apk"
        updRow.addView(actionPill("ดาวน์โหลด .apk ล่าสุด", "#34C759") {
            UpdateChecker.startApkDownload(this, dlUrl)
        })
        settingsContainer.addView(updRow)

        sectionTitle("สถานะ GPS สำหรับ Google Maps")
        val lat = currentLat ?: prefs.lastLat
        val lng = currentLng ?: prefs.lastLng
        val gpsText = if (lat != null && lng != null) {
            String.format(Locale.US, "พิกัดล่าสุดที่บันทึกไว้: %.5f, %.5f (พร้อมใช้งาน)", lat, lng)
        } else {
            "ยังไม่ได้รับสัญญาณ GPS (กรุณาอนุญาตสิทธิ์ตำแหน่งหรือเปิด GPS ในรถ)"
        }
        subText(gpsText)
        val gpsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        gpsRow.addView(actionPill("ขอสิทธิ์ & อัปเดต GPS ทันที", "#34A853") {
            ensureLocationPermission()
            Toast.makeText(this, "กำลังดึงพิกัด GPS ล่าสุด...", Toast.LENGTH_SHORT).show()
            buildSettingsPanel()
        })
        settingsContainer.addView(gpsRow)

        sectionTitle("โหมดกลางวัน / กลางคืน (Auto Dark Mode)")
        subText("โหมดอัตโนมัติจะสลับเป็น Dark Mode ช่วง 18:00–06:00 น. ปัจจุบัน: ${prefs.themeMode.uppercase()}")
        val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "auto" to "อัตโนมัติ (18:00-06:00)",
            "light" to "สว่าง (Light)",
            "dark" to "มืด (Dark)"
        ).forEach { (modeKey, label) ->
            val bg = if (prefs.themeMode == modeKey) "#007AFF" else "#636366"
            themeRow.addView(actionPill(label, bg) {
                prefs.themeMode = modeKey
                isDarkMode = prefs.isCurrentlyDark()
                applyTheme()
                setupDock()
                buildSettingsPanel()
            })
        }
        settingsContainer.addView(themeRow)

        sectionTitle("เพิ่มเว็บโปรด (Custom Bookmarks)")
        subText("เว็บที่เพิ่มจะแสดงในแถบด้านข้าง, โหมดแบ่ง 2 จอ และ Spotlight Search ทันที")
        val bmNameInput = EditText(this).apply {
            hint = "ชื่อเว็บ เช่น AIS Play, TrueID"
            setTextColor(textColor)
            setHintTextColor(subColor)
            background = roundedRect(fieldBg, 8)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val bmUrlInput = EditText(this).apply {
            hint = "URL เช่น https://aisplay.ais.co.th"
            setTextColor(textColor)
            setHintTextColor(subColor)
            background = roundedRect(fieldBg, 8)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f).apply {
                marginEnd = dp(8)
            }
        }
        val bmAddRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        bmAddRow.addView(bmNameInput)
        bmAddRow.addView(bmUrlInput)
        bmAddRow.addView(actionPill("+ เพิ่ม", "#34C759") {
            val n = bmNameInput.text.toString().trim()
            val u = bmUrlInput.text.toString().trim()
            if (n.isEmpty() || u.isEmpty()) {
                Toast.makeText(this, "กรุณาใส่ชื่อและ URL ให้ครบ", Toast.LENGTH_SHORT).show()
            } else {
                prefs.addBookmark(n, u)
                setupSplitScreenControls()
                buildSettingsPanel()
                Toast.makeText(this, "เพิ่มเว็บโปรด '$n' แล้ว", Toast.LENGTH_SHORT).show()
            }
        })
        settingsContainer.addView(bmAddRow)

        prefs.getBookmarks().forEachIndexed { idx, bm ->
            val itemRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = roundedRect(fieldBg, 8)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            itemRow.addView(TextView(this).apply {
                text = "★ ${bm.name}  •  ${bm.url}"
                textSize = 12f
                setTextColor(textColor)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            itemRow.addView(TextView(this).apply {
                text = "ลบ"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = roundedRect("#FF3B30", 6)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    prefs.removeBookmark(idx)
                    setupSplitScreenControls()
                    buildSettingsPanel()
                }
            })
            settingsContainer.addView(itemRow)
        }

        sectionTitle("แอปที่ปักหมุดบนแถบ Dock (Custom Dock)")
        subText("เข้า Launchpad แล้ว 'กดค้าง' ที่ไอคอนแอปใดก็ได้ (เช่น GPack, SmartTube, Spotify) เพื่อปักหมุดลง Dock สูงสุด 5 แอป")
        val pinnedList = prefs.getPinnedApps()
        if (pinnedList.isEmpty()) {
            subText("ยังไม่มีแอปที่ปักหมุดเพิ่มเติม")
        } else {
            val pinRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pinnedList.forEach { app ->
                pinRow.addView(actionPill("${app.label} ✕", "#5856D6") {
                    prefs.togglePinnedApp(app.label, app.packageName)
                    setupDock()
                    buildSettingsPanel()
                })
            }
            settingsContainer.addView(pinRow)
        }

        sectionTitle("ภาพพื้นหลังและขนาด Dock")
        val wpBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        wpBtnRow.addView(actionPill("เลือกรูปจากเครื่อง", "#007AFF") {
            wallpaperPicker.launch("image/*")
        })
        wpBtnRow.addView(actionPill("สลับเต็มจอ / พอดีภาพ", "#5856D6") {
            prefs.wpFitCenter = !prefs.wpFitCenter
            applySavedWallpaper()
        })
        wpBtnRow.addView(actionPill("Dock ปกติ (46dp)", "#636366") {
            dockIconDp = 46
            prefs.dockSizeDp = 46
            setupDock()
        })
        wpBtnRow.addView(actionPill("Dock ใหญ่ (56dp)", "#636366") {
            dockIconDp = 56
            prefs.dockSizeDp = 56
            setupDock()
        })
        settingsContainer.addView(wpBtnRow)

        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "silver" to "Silver",
            "midnight" to "Midnight",
            "sonoma" to "Sonoma",
            "ventura" to "Ventura",
            "sequoia" to "Sequoia"
        ).forEach { (key, name) ->
            presetRow.addView(actionPill(name, if (isDarkMode) "#3A3A3C" else "#48484A") {
                prefs.wallpaperMode = key
                applySavedWallpaper()
            })
        }
        settingsContainer.addView(presetRow)
    }

    private fun saveAndApplyCustomWallpaper(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                val outFile = File(filesDir, "custom_wallpaper.jpg")
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
                prefs.wallpaperMode = "custom"
                applySavedWallpaper()
                Toast.makeText(this, "เปลี่ยนรูปพื้นหลังเรียบร้อยแล้ว", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "ไม่สามารถโหลดรูปภาพได้: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applySavedWallpaper() {
        wallpaperView.scaleType =
            if (prefs.wpFitCenter) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        wallpaperView.setBackgroundColor(Color.parseColor("#0F1115"))

        val mode = prefs.wallpaperMode
        if (mode == "custom") {
            val file = File(filesDir, "custom_wallpaper.jpg")
            if (file.exists()) {
                val bmp = decodeSampledBitmap(file.absolutePath, 1920, 1080)
                if (bmp != null) {
                    wallpaperView.setImageBitmap(bmp)
                    return
                }
            }
        }
        wallpaperView.setImageBitmap(generateMacWallpaperBitmap(mode))
    }

    private fun decodeSampledBitmap(path: String, reqW: Int, reqH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > reqW * 2 || opts.outHeight / sample > reqH * 2) {
            sample *= 2
        }
        val loadOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, loadOpts)
    }

    private fun generateMacWallpaperBitmap(preset: String): Bitmap {
        val w = 1280
        val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        val colors = when (preset) {
            "midnight" -> intArrayOf(Color.parseColor("#0B1020"), Color.parseColor("#1B2A4A"), Color.parseColor("#0E172A"))
            "sonoma" -> intArrayOf(Color.parseColor("#1D4E89"), Color.parseColor("#2A9D8F"), Color.parseColor("#E9C46A"))
            "ventura" -> intArrayOf(Color.parseColor("#1A2980"), Color.parseColor("#E85D04"), Color.parseColor("#FAA307"))
            "sequoia" -> intArrayOf(Color.parseColor("#132A13"), Color.parseColor("#31572C"), Color.parseColor("#4F772D"))
            else -> intArrayOf(Color.parseColor("#EEF2F7"), Color.parseColor("#C7D4E4"), Color.parseColor("#DCE4EE"))
        }

        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)

        val wave1 = Path().apply {
            moveTo(0f, h * 0.42f)
            cubicTo(w * 0.28f, h * 0.65f, w * 0.52f, h * 0.12f, w.toFloat(), h * 0.30f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        p.shader = LinearGradient(
            0f, h * 0.2f, w.toFloat(), h.toFloat(),
            if (preset == "silver") intArrayOf(Color.parseColor("#99FFFFFF"), Color.parseColor("#558FA8C8"))
            else intArrayOf(Color.parseColor("#44FFFFFF"), Color.parseColor("#33000000")),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawPath(wave1, p)

        val wave2 = Path().apply {
            moveTo(w * 0.38f, h.toFloat())
            cubicTo(w * 0.48f, h * 0.42f, w * 0.72f, h * 0.25f, w.toFloat(), h * 0.48f)
            lineTo(w.toFloat(), h.toFloat())
            close()
        }
        p.shader = LinearGradient(
            w * 0.4f, h * 0.3f, w.toFloat(), h.toFloat(),
            if (preset == "silver") intArrayOf(Color.parseColor("#88A9BDD6"), Color.parseColor("#CCEBF1F8"))
            else intArrayOf(Color.parseColor("#33FFFFFF"), Color.parseColor("#55000000")),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawPath(wave2, p)
        return bmp
    }

    private fun applyTheme() {
        val menuText = if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F")
        menuBar.setBackgroundColor(if (isDarkMode) Color.parseColor("#C81C1C1E") else Color.parseColor("#CCF5F7FA"))
        for (i in 0 until menuBar.childCount) {
            val child = menuBar.getChildAt(i)
            if (child is TextView) child.setTextColor(menuText)
        }
        menuSpeed.background = roundedRect(if (isDarkMode) "#33007AFF" else "#22007AFF", 6)

        if (!isTrueFullscreen) {
            windowCard.background = GradientDrawable().apply {
                setColor(if (isDarkMode) Color.parseColor("#F01C1C1E") else Color.parseColor("#F5FFFFFF"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), if (isDarkMode) Color.parseColor("#33FFFFFF") else Color.parseColor("#22000000"))
            }
        }

        windowTitleBar.setBackgroundColor(if (isDarkMode) Color.parseColor("#262629") else Color.parseColor("#F2F3F5"))
        windowTitleText.setTextColor(menuText)
        urlInput.setTextColor(menuText)
        urlInput.setHintTextColor(if (isDarkMode) Color.parseColor("#8E8E93") else Color.parseColor("#86868B"))
        urlBarInline.background = roundedRect(if (isDarkMode) "#3A3A3C" else "#E5E5EA", 8)
        findViewById<TextView>(R.id.btnGo).setTextColor(Color.parseColor("#007AFF"))

        val pillBg = if (isDarkMode) "#3A3A3C" else "#E5E5EA"
        listOf(
            R.id.btnTitleBack,
            R.id.btnTitleReload,
            R.id.btnTitleClearCache,
            R.id.btnTitleMute,
            R.id.btnTitleFullscreen
        ).forEach { id ->
            findViewById<TextView>(id).apply {
                setTextColor(menuText)
                background = roundedRect(pillBg, 8)
            }
        }
        btnTitleRemote.apply {
            setTextColor(if (isRemoteVisible) Color.WHITE else menuText)
            background = roundedRect(if (isRemoteVisible) "#FF9500" else pillBg, 8)
        }
        btnTitleSplit.apply {
            setTextColor(if (isSplitMode) Color.WHITE else menuText)
            background = roundedRect(if (isSplitMode) "#34C759" else pillBg, 8)
        }
        findViewById<TextView>(R.id.btnTitlePip).background = roundedRect("#007AFF", 8)

        sidebarScroll.setBackgroundColor(if (isDarkMode) Color.parseColor("#E6222225") else Color.parseColor("#EEF3F4F6"))

        dockGlassBg.background = GradientDrawable().apply {
            setColor(if (isDarkMode) Color.parseColor("#B8242428") else Color.parseColor("#CCF4F7FB"))
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), if (isDarkMode) Color.parseColor("#38FFFFFF") else Color.parseColor("#99FFFFFF"))
        }

        fullscreenFloatingControls.background = GradientDrawable().apply {
            setColor(Color.parseColor("#D81C1C1E"))
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), Color.parseColor("#66FFFFFF"))
        }
        findViewById<TextView>(R.id.btnExitFullscreen).background = roundedRect("#E53935", 14)

        spotlightCard.background = roundedRect(if (isDarkMode) "#F21E1E22" else "#F5FFFFFF", 16)
        spotlightInput.setTextColor(menuText)
        controlCenterCard.background = roundedRect(if (isDarkMode) "#F21E1E22" else "#F5FFFFFF", 16)
    }

    private fun setupSpotlight() {
        spotlightInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderSpotlightResults(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        spotlightInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                val query = spotlightInput.text.toString().trim()
                if (query.isNotEmpty()) {
                    spotlightOverlay.visibility = View.GONE
                    openApp("safari")
                    urlInput.setText(query)
                    loadUrlFromBar()
                }
                true
            } else false
        }
    }

    private fun openSpotlight() {
        spotlightInput.setText("")
        renderSpotlightResults("")
        spotlightOverlay.visibility = View.VISIBLE
        spotlightInput.requestFocus()
    }

    private fun renderSpotlightResults(query: String) {
        spotlightResults.removeAllViews()
        val customBm = prefs.getBookmarks().map { "★ ${it.name}" to it.url }
        val all = (customBm +
            WebConfigHelper.mapShortcutsFor(currentLat ?: prefs.lastLat, currentLng ?: prefs.lastLng) +
            WebConfigHelper.tvChannels +
            WebConfigHelper.youtubeShortcuts +
            WebConfigHelper.monoShortcuts +
            WebConfigHelper.netflixShortcuts +
            WebConfigHelper.gameShortcuts)
            .filter { !it.second.startsWith("APP:") }
            .filter { query.isBlank() || it.first.contains(query, true) || it.second.contains(query, true) }
            .take(8)

        val textColor = if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F")
        all.forEach { (name, url) ->
            val row = TextView(this).apply {
                text = "$name   •   $url"
                textSize = 13f
                setTextColor(textColor)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener {
                    spotlightOverlay.visibility = View.GONE
                    openApp("safari", overrideUrl = url)
                }
            }
            spotlightResults.addView(row)
        }
    }

    private fun openControlCenter() {
        controlCenterCard.removeAllViews()
        val textColor = if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F")

        fun ccItem(label: String, onClick: () -> Unit) {
            controlCenterCard.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                background = roundedRect(if (isDarkMode) "#2C2C2E" else "#F2F2F7", 10)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener {
                    controlCenterOverlay.visibility = View.GONE
                    onClick()
                }
            })
        }

        ccItem(if (isMuted) "🔊 เปิดเสียงเว็บ" else "🔇 ปิดเสียงเว็บด่วน (Quick Mute)") { toggleMute() }
        ccItem(if (isRemoteVisible) "ซ่อนรีโมต D-Pad" else "🎮 เปิดรีโมต D-Pad (สำหรับ YouTube TV)") {
            toggleRemotePanel(!isRemoteVisible)
        }
        ccItem("🧹 ล้างแคชเว็บ (แก้ทีวีสดค้าง)") {
            WebConfigHelper.clearCacheKeepingCookies(activeWebView())
        }
        ccItem(if (isSplitMode) "ปิดโหมดแบ่ง 2 จอ" else "เปิดแบ่ง 2 จอ (Maps + YouTube)") {
            toggleSplitMode(!isSplitMode)
        }
        ccItem("สลับธีม: ${prefs.themeMode.uppercase()} (Auto/Light/Dark)") {
            prefs.themeMode = when (prefs.themeMode) {
                "auto" -> "dark"
                "dark" -> "light"
                else -> "auto"
            }
            isDarkMode = prefs.isCurrentlyDark()
            applyTheme()
            setupDock()
        }
        ccItem("รีเซ็ตตำแหน่งหน้าต่างให้อยู่ตรงกลาง") { resetWindowBounds() }
        ccItem("ตั้งค่า & เช็กอัปเดต (v${BuildConfig.VERSION_NAME})") { openApp("settings") }

        controlCenterOverlay.visibility = View.VISIBLE
    }

    private fun loadUrlFromBar() {
        var url = urlInput.text.toString().trim()
        if (url.isEmpty()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = if (url.contains(".")) "https://$url" else "https://www.google.com/search?q=$url"
        }
        WebConfigHelper.loadSmartUrl(webView, url)
    }

    private fun openMatchingInstalledApp(keyword: String) {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
        val match = apps.firstOrNull {
            it.activityInfo.packageName.contains(keyword, ignoreCase = true) ||
                it.loadLabel(pm).toString().contains(keyword, ignoreCase = true)
        }
        if (match != null) {
            launchPackage(match.activityInfo.packageName)
        } else {
            Toast.makeText(this, "ยังไม่พบแอป '$keyword' ในรถ เปิดผ่านเว็บแทน", Toast.LENGTH_LONG).show()
            when {
                keyword.contains("maps", true) -> WebConfigHelper.loadSmartUrl(
                    webView,
                    WebConfigHelper.defaultMapUrl(currentLat ?: prefs.lastLat, currentLng ?: prefs.lastLng)
                )
                keyword.contains("smarttube", true) -> WebConfigHelper.loadSmartUrl(webView, "https://www.youtube.com/tv")
                keyword.contains("netflix", true) -> WebConfigHelper.loadSmartUrl(webView, "https://www.netflix.com/th/login")
                else -> WebConfigHelper.loadSmartUrl(webView, "https://www.monomax.me")
            }
        }
    }

    private fun loadInstalledAppsGrid() {
        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = pm.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                val pkg = it.activityInfo.packageName
                val rawLabel = it.loadLabel(pm).toString()
                val pinned = prefs.isAppPinned(pkg)
                AppItem(
                    label = if (pinned) "📌 $rawLabel" else rawLabel,
                    rawLabel = rawLabel,
                    packageName = pkg,
                    icon = it.loadIcon(pm)
                )
            }
            .sortedBy { it.rawLabel.lowercase() }

        val spanCount = if (resources.displayMetrics.widthPixels > 1200) 6 else 4
        appsRecyclerView.layoutManager = GridLayoutManager(this, spanCount)
        appsRecyclerView.adapter = AppGridAdapter(
            items = installed,
            textColor = if (isDarkMode) Color.WHITE else Color.parseColor("#1D1D1F"),
            onClick = { launchPackage(it.packageName) },
            onLongClick = { item ->
                val pinnedNow = prefs.togglePinnedApp(item.rawLabel, item.packageName)
                setupDock()
                loadInstalledAppsGrid()
                Toast.makeText(
                    this,
                    if (pinnedNow) "ปักหมุด ${item.rawLabel} ลง Dock แล้ว" else "ถอนหมุด ${item.rawLabel} ออกจาก Dock แล้ว",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    private fun launchPackage(pkg: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
    }

    private fun launchOverlayMode(url: String, tab: String, splitOn: Boolean) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "กรุณาอนุญาตสิทธิ์ 'หน้าต่างลอย' ของ DriveHub ในตั้งค่ารถก่อน", Toast.LENGTH_LONG).show()
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) { }
            return
        }
        val serviceIntent = Intent(this, OverlayWebService::class.java).apply {
            putExtra("URL", url)
            putExtra("TAB", tab)
            putExtra("SPLIT", splitOn)
        }
        pausedForOverlay = true
        try {
            webView.onPause()
            webView.loadUrl("about:blank")
            webView2.onPause()
            webView2.loadUrl("about:blank")
        } catch (_: Exception) {}
        startForegroundService(serviceIntent)
        moveTaskToBack(true)
    }

    private fun updateStatusClockAndBattery() {
        val fmt = SimpleDateFormat("EEE MMM d  HH:mm", Locale.ENGLISH)
        menuClock.text = fmt.format(Date())
        try {
            val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            menuBattery.text = if (pct in 1..100) "$pct%" else "EV"
        } catch (_: Exception) {
            menuBattery.text = "EV"
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    customView != null -> hideCustomView()
                    spotlightOverlay.visibility == View.VISIBLE -> spotlightOverlay.visibility = View.GONE
                    controlCenterOverlay.visibility == View.VISIBLE -> controlCenterOverlay.visibility = View.GONE
                    isRemoteVisible -> toggleRemotePanel(false)
                    isTrueFullscreen -> setTrueFullscreen(false)
                    webView.visibility == View.VISIBLE && webView.canGoBack() -> webView.goBack()
                    else -> moveTaskToBack(true)
                }
            }
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun circleDrawable(hex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(hex))
    }

    private fun roundedRect(hex: String, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(Color.parseColor(hex))
        cornerRadius = dp(radiusDp).toFloat()
    }

    data class AppItem(val label: String, val rawLabel: String, val packageName: String, val icon: Drawable)

    class AppGridAdapter(
        private val items: List<AppItem>,
        private val textColor: Int,
        private val onClick: (AppItem) -> Unit,
        private val onLongClick: (AppItem) -> Unit
    ) : RecyclerView.Adapter<AppGridAdapter.VH>() {

        class VH(val root: LinearLayout, val icon: ImageView, val title: TextView) :
            RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(12, 18, 12, 18)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val img = ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(112, 112)
            }
            val txt = TextView(ctx).apply {
                setTextColor(textColor)
                textSize = 13f
                gravity = Gravity.CENTER
                maxLines = 2
                setPadding(0, 8, 0, 0)
            }
            box.addView(img)
            box.addView(txt)
            return VH(box, img, txt)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.icon.setImageDrawable(item.icon)
            holder.title.text = item.label
            holder.root.setOnClickListener { onClick(item) }
            holder.root.setOnLongClickListener {
                onLongClick(item)
                true
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
