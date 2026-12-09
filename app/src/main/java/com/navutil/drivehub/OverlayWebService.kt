package com.navutil.drivehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlin.math.abs

class OverlayWebService : Service() {

    private lateinit var prefs: DrivePrefs
    private lateinit var windowManager: WindowManager
    private lateinit var rootFrame: FrameLayout
    private lateinit var normalLayout: LinearLayout
    private lateinit var headerContainer: LinearLayout
    private lateinit var dragStrip: LinearLayout
    private lateinit var topBarScroll: HorizontalScrollView
    private lateinit var subBarScroll: HorizontalScrollView
    private lateinit var subBarContainer: LinearLayout

    private lateinit var splitContainer: LinearLayout
    private lateinit var pane1Box: LinearLayout
    private lateinit var pane1QuickScroll: HorizontalScrollView
    private lateinit var webView1: WebView
    private lateinit var splitHandle: FrameLayout
    private lateinit var pane2Box: LinearLayout
    private lateinit var webView2: WebView

    private lateinit var resizeGrip: TextView
    private lateinit var splitToggleBtn: TextView
    private lateinit var muteBtn: TextView
    private lateinit var remoteToggleBtn: TextView

    private lateinit var remoteOverlayPanel: LinearLayout

    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var fsFloatingPill: LinearLayout
    private lateinit var fsMuteBtn: TextView
    private lateinit var bubbleBtn: TextView

    private lateinit var overlayParams: WindowManager.LayoutParams
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var savedX = 0
    private var savedY = 0
    private var savedW = 0
    private var savedH = 0

    private var isFullSize = true
    private var isOverlayFullscreen = false
    private var isSplitMode = false
    private var isMinimized = false
    private var isMuted = false
    private var isRemoteVisible = false
    private var activeWebIsSecondary = false
    private var splitLeftRatio = 0.5f

    private var currentLat: Double? = null
    private var currentLng: Double? = null
    private var currentAcc: Float = 15f
    private var currentSpeedMs: Float = 0f
    private var currentHeading: Float = 0f

    private var locationManager: LocationManager? = null
    private var isGpsListening = false
    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleOverlayLocation(location)
        }

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = DrivePrefs(this)
        splitLeftRatio = prefs.overlaySplitRatio
        currentLat = prefs.lastLat
        currentLng = prefs.lastLng
        currentAcc = prefs.lastAccuracy
        currentHeading = prefs.lastHeading

        startAsForeground()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createOverlayPlayer()
        createBubbleButton()
        startOverlayGps()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val tab = intent?.getStringExtra("TAB") ?: "tv"
        val url = intent?.getStringExtra("URL")
        val splitRequested = intent?.getBooleanExtra("SPLIT", prefs.overlaySplitMode) ?: prefs.overlaySplitMode

        populateSubBarForTab(tab, autoLoadFirst = url.isNullOrBlank())
        if (!url.isNullOrBlank()) {
            WebConfigHelper.loadSmartUrl(webView1, url)
        }
        toggleOverlaySplit(splitRequested)
        if (isMinimized) expandFromBubble()
        return START_STICKY
    }

    private fun handleOverlayLocation(location: Location) {
        currentLat = location.latitude
        currentLng = location.longitude
        currentAcc = if (location.hasAccuracy()) location.accuracy else 15f
        currentSpeedMs = if (location.hasSpeed()) location.speed else 0f
        currentHeading = if (location.hasBearing()) location.bearing else currentHeading
        prefs.saveLastLocation(location.latitude, location.longitude, currentAcc, currentHeading)

        WebConfigHelper.pushGpsUpdate(webView1, location.latitude, location.longitude, currentAcc, currentSpeedMs, currentHeading)
        if (isSplitMode) {
            WebConfigHelper.pushGpsUpdate(webView2, location.latitude, location.longitude, currentAcc, currentSpeedMs, currentHeading)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startOverlayGps() {
        if (isGpsListening) return
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) return

        try {
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            locationManager = lm
            listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).forEach { p ->
                try {
                    val loc = lm.getLastKnownLocation(p)
                    if (loc != null) handleOverlayLocation(loc)
                } catch (_: Exception) { }
            }
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 1f, gpsListener)
                isGpsListening = true
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 5f, gpsListener)
                isGpsListening = true
            }
        } catch (_: Exception) { }
    }

    private fun stopOverlayGps() {
        if (!isGpsListening) return
        try {
            locationManager?.removeUpdates(gpsListener)
        } catch (_: Exception) { }
        isGpsListening = false
    }

    private fun startAsForeground() {
        val channelId = "drivehub_overlay_channel"
        val channel = NotificationChannel(
            channelId,
            "DriveHub Overlay",
            NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)

        val notification: Notification = Notification.Builder(this, channelId)
            .setContentTitle("DriveHub macOS Overlay v5.1.1")
            .setContentText("จอซ้อนลากอิสระ • แบ่ง 2 จอ • รีโมต TV • Google Maps GPS")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(101, notification)
        }
    }

    private fun activeOverlayWeb(): WebView = if (isSplitMode && activeWebIsSecondary) webView2 else webView1

    private fun toggleOverlayMute() {
        isMuted = !isMuted
        WebConfigHelper.applyMuteState(webView1, isMuted)
        WebConfigHelper.applyMuteState(webView2, isMuted)
        val icon = if (isMuted) "🔇" else "🔊"
        muteBtn.text = icon
        fsMuteBtn.text = icon
        Toast.makeText(this, if (isMuted) "ปิดเสียงจอซ้อนแล้ว" else "เปิดเสียงจอซ้อนแล้ว", Toast.LENGTH_SHORT).show()
    }

    private fun toggleOverlayRemote(show: Boolean) {
        isRemoteVisible = show
        remoteOverlayPanel.visibility = if (show) View.VISIBLE else View.GONE
        if (show) remoteOverlayPanel.bringToFront()
        remoteToggleBtn.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (show) "#FF9500" else "#3A3A3C"))
            cornerRadius = dp(8).toFloat()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun createOverlayPlayer() {
        val themedCtx = ContextThemeWrapper(this, R.style.Theme_DriveHub)

        rootFrame = FrameLayout(themedCtx).apply {
            background = windowRoundedBg()
            clipToOutline = true
        }

        normalLayout = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        headerContainer = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#262629"))
        }

        dragStrip = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#2E2E33"))
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        fun makeTraffic(hex: String, onClick: () -> Unit): View {
            return View(themedCtx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                    marginEnd = dp(8)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(hex))
                }
                setOnClickListener { onClick() }
            }
        }

        fun makePill(label: String, bgHex: String = "#3A3A3C", onClick: () -> Unit): TextView {
            return TextView(themedCtx).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(9), dp(6), dp(9), dp(6))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadius = dp(8).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(5) }
                setOnClickListener { onClick() }
            }
        }

        dragStrip.addView(makeTraffic("#FF5F56") { stopSelf() })
        dragStrip.addView(makeTraffic("#FFBD2E") { minimizeToBubble() })
        dragStrip.addView(makeTraffic("#27C93F") { enterOverlayFullscreen(isVideoCustomView = false) })

        val dragLabel = TextView(themedCtx).apply {
            text = "⠿ ลากแถบนี้ย้ายหน้าต่าง"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#D1D1D6"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        dragStrip.addView(dragLabel)

        muteBtn = makePill("🔊") { toggleOverlayMute() }
        dragStrip.addView(muteBtn)

        remoteToggleBtn = makePill("รีโมต") { toggleOverlayRemote(!isRemoteVisible) }
        dragStrip.addView(remoteToggleBtn)

        splitToggleBtn = makePill("แบ่ง 2 จอ", "#5856D6") {
            toggleOverlaySplit(!isSplitMode)
        }
        dragStrip.addView(splitToggleBtn)

        dragStrip.addView(makePill("เต็มจอ", "#007AFF") {
            enterOverlayFullscreen(isVideoCustomView = false)
        })

        var dragStartX = 0
        var dragStartY = 0
        var touchDownX = 0f
        var touchDownY = 0f
        dragStrip.setOnTouchListener { _, e ->
            if (isOverlayFullscreen) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = overlayParams.x
                    dragStartY = overlayParams.y
                    touchDownX = e.rawX
                    touchDownY = e.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    overlayParams.gravity = Gravity.TOP or Gravity.START
                    overlayParams.x = dragStartX + (e.rawX - touchDownX).toInt()
                    overlayParams.y = dragStartY + (e.rawY - touchDownY).toInt()
                    safeUpdateLayout(rootFrame, overlayParams)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.saveOverlayBounds(overlayParams.x, overlayParams.y, overlayParams.width, overlayParams.height)
                    true
                }
                else -> false
            }
        }

        topBarScroll = HorizontalScrollView(themedCtx).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#222226"))
        }
        val topBar = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        topBar.addView(makePill("Maps", "#34A853") { populateSubBarForTab("maps", autoLoadFirst = true) })
        topBar.addView(makePill("TV") { populateSubBarForTab("tv", autoLoadFirst = true) })
        topBar.addView(makePill("YT QR", "#E53935") {
            populateSubBarForTab("yt", autoLoadFirst = false)
            WebConfigHelper.loadSmartUrl(webView1, "https://www.youtube.com/tv")
        })
        topBar.addView(makePill("YT เว็บ") {
            populateSubBarForTab("yt", autoLoadFirst = false)
            WebConfigHelper.loadSmartUrl(webView1, "https://m.youtube.com")
        })
        topBar.addView(makePill("Mono") { populateSubBarForTab("mono", autoLoadFirst = true) })
        topBar.addView(makePill("Netflix") { populateSubBarForTab("netflix", autoLoadFirst = true) })
        topBar.addView(makePill("Game") { populateSubBarForTab("game", autoLoadFirst = true) })
        topBar.addView(makePill("◀") {
            val w = activeOverlayWeb()
            if (w.canGoBack()) w.goBack()
        })
        topBar.addView(makePill("ล้างแคช") {
            WebConfigHelper.clearCacheKeepingCookies(activeOverlayWeb())
            Toast.makeText(this@OverlayWebService, "ล้างแคชและรีโหลดแล้ว", Toast.LENGTH_SHORT).show()
        })
        topBar.addView(makePill("ย่อ/ขยาย") { toggleSize() })
        topBar.addView(makePill("หน้าหลัก") {
            val i = Intent(this@OverlayWebService, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
            minimizeToBubble()
        })
        topBarScroll.addView(topBar)

        subBarScroll = HorizontalScrollView(themedCtx).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#18181B"))
        }
        subBarContainer = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        subBarScroll.addView(subBarContainer)

        headerContainer.addView(dragStrip)
        headerContainer.addView(topBarScroll)
        headerContainer.addView(subBarScroll)

        splitContainer = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        pane1Box = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        pane1QuickScroll = HorizontalScrollView(themedCtx).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#1C1C20"))
            visibility = View.GONE
        }
        val pane1QuickRow = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        pane1QuickScroll.addView(pane1QuickRow)

        webView1 = WebView(themedCtx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        configureOverlayWebView(webView1, isPrimary = true)
        populateMiniSplitBar(themedCtx, pane1QuickRow, webView1, "ซ้าย")
        pane1Box.addView(pane1QuickScroll)
        pane1Box.addView(webView1)

        splitHandle = FrameLayout(themedCtx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.parseColor("#2C2C2E"))
            visibility = View.GONE
        }
        splitHandle.addView(View(themedCtx).apply {
            layoutParams = FrameLayout.LayoutParams(dp(4), dp(48), Gravity.CENTER)
            setBackgroundColor(Color.parseColor("#AEAEB2"))
        })
        splitHandle.setOnTouchListener { _, event ->
            if (!isSplitMode) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val loc = IntArray(2)
                    splitContainer.getLocationOnScreen(loc)
                    val w = splitContainer.width.toFloat().coerceAtLeast(1f)
                    val relX = (event.rawX - loc[0]).coerceIn(w * 0.2f, w * 0.8f)
                    splitLeftRatio = relX / w
                    applyOverlaySplitWeights()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.overlaySplitRatio = splitLeftRatio
                    true
                }
                else -> false
            }
        }

        pane2Box = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            visibility = View.GONE
        }
        val pane2QuickScroll = HorizontalScrollView(themedCtx).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#1C1C20"))
        }
        val pane2QuickRow = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        pane2QuickScroll.addView(pane2QuickRow)

        webView2 = WebView(themedCtx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        configureOverlayWebView(webView2, isPrimary = false)
        populateMiniSplitBar(themedCtx, pane2QuickRow, webView2, "ขวา")
        pane2Box.addView(pane2QuickScroll)
        pane2Box.addView(webView2)

        splitContainer.addView(pane1Box)
        splitContainer.addView(splitHandle)
        splitContainer.addView(pane2Box)

        normalLayout.addView(headerContainer)
        normalLayout.addView(splitContainer)

        resizeGrip = TextView(themedCtx).apply {
            text = "⤡"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#AA007AFF"))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(4), dp(4))
            }
        }
        var rsX = 0f
        var rsY = 0f
        var rsW = 0
        var rsH = 0
        resizeGrip.setOnTouchListener { _, e ->
            if (isOverlayFullscreen) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    rsX = e.rawX
                    rsY = e.rawY
                    rsW = overlayParams.width
                    rsH = overlayParams.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val metrics = resources.displayMetrics
                    overlayParams.width = (rsW + (e.rawX - rsX).toInt()).coerceIn(dp(340), metrics.widthPixels)
                    overlayParams.height = (rsH + (e.rawY - rsY).toInt()).coerceIn(dp(240), metrics.heightPixels)
                    safeUpdateLayout(rootFrame, overlayParams)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.saveOverlayBounds(overlayParams.x, overlayParams.y, overlayParams.width, overlayParams.height)
                    true
                }
                else -> false
            }
        }

        remoteOverlayPanel = buildOverlayRemotePanel(themedCtx)

        fullscreenContainer = FrameLayout(themedCtx).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        fsFloatingPill = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            alpha = 0.88f
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DD1C1C1E"))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor("#77FFFFFF"))
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                bottomMargin = dp(18)
                marginEnd = dp(16)
            }
        }

        val fsDrag = TextView(themedCtx).apply {
            text = "⠿"
            textSize = 16f
            setTextColor(Color.parseColor("#CCFFFFFF"))
            setPadding(dp(6), dp(4), dp(8), dp(4))
        }
        var pillDx = 0f
        var pillDy = 0f
        fsDrag.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    pillDx = fsFloatingPill.x - event.rawX
                    pillDy = fsFloatingPill.y - event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxX = (rootFrame.width - fsFloatingPill.width).toFloat().coerceAtLeast(0f)
                    val maxY = (rootFrame.height - fsFloatingPill.height).toFloat().coerceAtLeast(0f)
                    fsFloatingPill.x = (event.rawX + pillDx).coerceIn(0f, maxX)
                    fsFloatingPill.y = (event.rawY + pillDy).coerceIn(0f, maxY)
                    true
                }
                else -> false
            }
        }

        val btnExitFs = TextView(themedCtx).apply {
            text = "✕ ย่อจอ"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E53935"))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { exitOverlayFullscreen() }
        }

        fsMuteBtn = TextView(themedCtx).apply {
            text = "🔊"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(5), dp(6), dp(5))
            setOnClickListener { toggleOverlayMute() }
        }

        val fsRemoteBtn = TextView(themedCtx).apply {
            text = "รีโมต"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FFD60A"))
            setPadding(dp(6), dp(5), dp(6), dp(5))
            setOnClickListener { toggleOverlayRemote(!isRemoteVisible) }
        }

        val btnMiniHub = TextView(themedCtx).apply {
            text = "HUB"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#90CAF9"))
            setPadding(dp(8), dp(5), dp(6), dp(5))
            setOnClickListener {
                exitOverlayFullscreen()
                minimizeToBubble()
            }
        }

        fsFloatingPill.addView(fsDrag)
        fsFloatingPill.addView(btnExitFs)
        fsFloatingPill.addView(fsMuteBtn)
        fsFloatingPill.addView(fsRemoteBtn)
        fsFloatingPill.addView(btnMiniHub)

        rootFrame.addView(normalLayout)
        rootFrame.addView(resizeGrip)
        rootFrame.addView(fullscreenContainer)
        rootFrame.addView(remoteOverlayPanel)
        rootFrame.addView(fsFloatingPill)

        val metrics = resources.displayMetrics
        val initW = if (prefs.overlayW > dp(320)) prefs.overlayW.coerceAtMost(metrics.widthPixels) else (metrics.widthPixels * 0.88).toInt()
        val initH = if (prefs.overlayH > dp(220)) prefs.overlayH.coerceAtMost(metrics.heightPixels) else (metrics.heightPixels * 0.82).toInt()
        val initX = if (prefs.overlayX >= 0) prefs.overlayX.coerceAtMost(metrics.widthPixels - dp(100)) else (metrics.widthPixels * 0.06).toInt()
        val initY = if (prefs.overlayY >= 0) prefs.overlayY.coerceAtMost(metrics.heightPixels - dp(100)) else (metrics.heightPixels * 0.08).toInt()

        overlayParams = WindowManager.LayoutParams(
            initW,
            initH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initX
            y = initY
        }

        windowManager.addView(rootFrame, overlayParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayRemotePanel(ctx: ContextThemeWrapper): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E81C1C1E"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            layoutParams = FrameLayout.LayoutParams(
                dp(188),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                marginEnd = dp(16)
                bottomMargin = dp(78)
            }
        }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val title = TextView(ctx).apply {
            text = "⠿ รีโมต YT"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val close = TextView(ctx).apply {
            text = "✕"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FF5F56"))
            setPadding(dp(6), 0, dp(2), 0)
            setOnClickListener { toggleOverlayRemote(false) }
        }
        topRow.addView(title)
        topRow.addView(close)
        panel.addView(topRow)

        var rDx = 0f
        var rDy = 0f
        title.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    rDx = panel.x - event.rawX
                    rDy = panel.y - event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxX = (rootFrame.width - panel.width).toFloat().coerceAtLeast(0f)
                    val maxY = (rootFrame.height - panel.height).toFloat().coerceAtLeast(0f)
                    panel.x = (event.rawX + rDx).coerceIn(0f, maxX)
                    panel.y = (event.rawY + rDy).coerceIn(0f, maxY)
                    true
                }
                else -> false
            }
        }

        fun keyBtn(label: String, wDp: Int, hDp: Int, bg: String, keyCode: Int, weight: Float = 0f): TextView {
            return TextView(ctx).apply {
                text = label
                textSize = if (label.length > 2) 11f else 18f
                typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bg))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = if (weight > 0f) {
                    LinearLayout.LayoutParams(0, dp(hDp), weight).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                } else {
                    LinearLayout.LayoutParams(dp(wDp), dp(hDp)).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                }
                setOnClickListener { WebConfigHelper.sendRemoteKey(activeOverlayWeb(), keyCode) }
            }
        }

        panel.addView(keyBtn("↑", 54, 40, "#3A3A3C", KeyEvent.KEYCODE_DPAD_UP))

        val midRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        midRow.addView(keyBtn("←", 0, 42, "#3A3A3C", KeyEvent.KEYCODE_DPAD_LEFT, 1f))
        midRow.addView(keyBtn("OK", 0, 42, "#007AFF", KeyEvent.KEYCODE_ENTER, 1f))
        midRow.addView(keyBtn("→", 0, 42, "#3A3A3C", KeyEvent.KEYCODE_DPAD_RIGHT, 1f))
        panel.addView(midRow)

        panel.addView(keyBtn("↓", 54, 40, "#3A3A3C", KeyEvent.KEYCODE_DPAD_DOWN))

        val bottomRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        bottomRow.addView(keyBtn("ย้อนกลับ", 0, 36, "#48484A", KeyEvent.KEYCODE_ESCAPE, 1f))
        bottomRow.addView(keyBtn("เล่น/พัก", 0, 36, "#48484A", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 1f))
        panel.addView(bottomRow)

        return panel
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun configureOverlayWebView(wv: WebView, isPrimary: Boolean) {
        WebConfigHelper.configureWebView(wv)
        wv.setOnTouchListener { _, _ ->
            activeWebIsSecondary = !isPrimary
            false
        }
        wv.webViewClient = object : WebViewClient() {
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
                        minimizeToBubble()
                    } catch (_: Exception) {
                        uiHandler.post {
                            Toast.makeText(
                                this@OverlayWebService,
                                "หากต้องการนำทางด้วยเสียง กรุณาลงแอป Google Maps เพิ่ม",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    return true
                }
                if (WebConfigHelper.isBlockedStoreRedirect(url)) {
                    uiHandler.post {
                        Toast.makeText(this@OverlayWebService, "บล็อกการเด้งไปสโตร์", Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
                if (url.startsWith("http://") || url.startsWith("https://")) {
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
                uiHandler.post {
                    val crashed = view ?: return@post
                    val parent = crashed.parent as? ViewGroup ?: return@post
                    val idx = parent.indexOfChild(crashed)
                    val lp = crashed.layoutParams
                    val lastUrl = if (isPrimary) prefs.lastUrl1 else prefs.lastUrl2
                    parent.removeView(crashed)
                    try { crashed.destroy() } catch (_: Exception) {}
                    val fresh = WebView(ContextThemeWrapper(this@OverlayWebService, R.style.Theme_DriveHub)).apply {
                        layoutParams = lp
                    }
                    parent.addView(fresh, idx)
                    if (isPrimary) webView1 = fresh else webView2 = fresh
                    configureOverlayWebView(fresh, isPrimary)
                    if (lastUrl.startsWith("http")) WebConfigHelper.loadSmartUrl(fresh, lastUrl)
                    Toast.makeText(this@OverlayWebService, "รีเฟรชตัวเล่นอัตโนมัติ (กันแอปหลุด)", Toast.LENGTH_SHORT).show()
                }
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && url.startsWith("http")) {
                    if (isPrimary) prefs.lastUrl1 = url else prefs.lastUrl2 = url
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

        wv.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                uiHandler.post { request?.grant(request.resources) }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, true, true)
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                uiHandler.post {
                    if (customView != null) {
                        callback?.onCustomViewHidden()
                        return@post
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
                    enterOverlayFullscreen(isVideoCustomView = true)
                }
            }

            override fun onHideCustomView() {
                uiHandler.post { exitOverlayFullscreen() }
            }
        }
    }

    private fun populateMiniSplitBar(
        ctx: ContextThemeWrapper,
        row: LinearLayout,
        targetWeb: WebView,
        label: String
    ) {
        row.removeAllViews()
        row.addView(TextView(ctx).apply {
            text = "$label:"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#AEAEB2"))
            setPadding(dp(4), dp(2), dp(6), dp(2))
        })
        val items = mutableListOf(
            "Maps" to "MAPS_DYNAMIC",
            "TV" to "https://mono29.com/livetv",
            "YT QR" to "https://www.youtube.com/tv",
            "YT" to "https://m.youtube.com",
            "Mono" to "https://www.monomax.me",
            "Game" to "https://poki.com"
        )
        prefs.getBookmarks().forEach { bm -> items.add("★ ${bm.name}" to bm.url) }

        items.forEach { (title, url) ->
            row.addView(TextView(ctx).apply {
                text = title
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#3A3A3C"))
                    cornerRadius = dp(6).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(4) }
                setOnClickListener {
                    if (url == "MAPS_DYNAMIC") {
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
        row.addView(TextView(ctx).apply {
            text = "◀"
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#48484A"))
                cornerRadius = dp(6).toFloat()
            }
            setOnClickListener { if (targetWeb.canGoBack()) targetWeb.goBack() }
        })
    }

    private fun toggleOverlaySplit(enable: Boolean) {
        isSplitMode = enable
        prefs.overlaySplitMode = enable
        if (enable) {
            pane1QuickScroll.visibility = View.VISIBLE
            splitHandle.visibility = View.VISIBLE
            pane2Box.visibility = View.VISIBLE
            try { webView2.onResume() } catch (_: Exception) {}
            applyOverlaySplitWeights()
            if (webView2.url.isNullOrBlank()) {
                val targetRight = prefs.lastUrl2.ifBlank {
                    WebConfigHelper.defaultMapUrl(currentLat ?: prefs.lastLat, currentLng ?: prefs.lastLng)
                }
                WebConfigHelper.loadSmartUrl(webView2, targetRight)
            }
            splitToggleBtn.text = "ปิด 2 จอ"
            splitToggleBtn.background = GradientDrawable().apply {
                setColor(Color.parseColor("#34C759"))
                cornerRadius = dp(8).toFloat()
            }
        } else {
            pane1QuickScroll.visibility = View.GONE
            splitHandle.visibility = View.GONE
            pane2Box.visibility = View.GONE
            try { webView2.onPause(); webView2.loadUrl("about:blank") } catch (_: Exception) {}
            (pane1Box.layoutParams as LinearLayout.LayoutParams).weight = 1f
            pane1Box.requestLayout()
            splitToggleBtn.text = "แบ่ง 2 จอ"
            splitToggleBtn.background = GradientDrawable().apply {
                setColor(Color.parseColor("#5856D6"))
                cornerRadius = dp(8).toFloat()
            }
        }
    }

    private fun applyOverlaySplitWeights() {
        val left = splitLeftRatio.coerceIn(0.20f, 0.80f)
        val right = 1f - left
        (pane1Box.layoutParams as LinearLayout.LayoutParams).weight = left
        (pane2Box.layoutParams as LinearLayout.LayoutParams).weight = right
        pane1Box.requestLayout()
        pane2Box.requestLayout()
    }

    private fun populateSubBarForTab(tab: String, autoLoadFirst: Boolean) {
        val themedCtx = ContextThemeWrapper(this, R.style.Theme_DriveHub)
        subBarContainer.removeAllViews()

        val baseItems = when (tab) {
            "maps" -> WebConfigHelper.mapShortcutsFor(currentLat ?: prefs.lastLat, currentLng ?: prefs.lastLng)
            "yt" -> WebConfigHelper.youtubeShortcuts
            "mono" -> WebConfigHelper.monoShortcuts
            "netflix" -> WebConfigHelper.netflixShortcuts
            "game" -> WebConfigHelper.gameShortcuts
            else -> WebConfigHelper.tvChannels
        }.toMutableList()

        prefs.getBookmarks().forEach { bm -> baseItems.add("★ ${bm.name}" to bm.url) }

        val btnList = mutableListOf<TextView>()
        baseItems.forEachIndexed { idx, (label, target) ->
            val btn = TextView(themedCtx).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            }

            fun styleBtn(active: Boolean) {
                btn.background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (active) "#007AFF" else "#2C2C2E"))
                    cornerRadius = dp(8).toFloat()
                }
            }

            styleBtn(idx == 0)
            btn.setOnClickListener {
                btnList.forEach { other ->
                    other.background = GradientDrawable().apply {
                        setColor(Color.parseColor("#2C2C2E"))
                        cornerRadius = dp(8).toFloat()
                    }
                }
                styleBtn(true)
                if (target.startsWith("APP:")) {
                    openNativeAppFromOverlay(target.removePrefix("APP:"))
                } else {
                    WebConfigHelper.loadSmartUrl(webView1, target)
                }
            }
            btnList.add(btn)
            subBarContainer.addView(btn)
        }

        subBarScroll.visibility = View.VISIBLE
        if (autoLoadFirst) {
            val firstUrl = baseItems.firstOrNull { !it.second.startsWith("APP:") }?.second
            if (firstUrl != null) WebConfigHelper.loadSmartUrl(webView1, firstUrl)
        }
    }

    private fun openNativeAppFromOverlay(keyword: String) {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
        val match = apps.firstOrNull {
            it.activityInfo.packageName.contains(keyword, ignoreCase = true) ||
                it.loadLabel(pm).toString().contains(keyword, ignoreCase = true)
        }
        if (match != null) {
            val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                if (keyword.contains("netflix", true) || keyword.contains("monomax", true) || keyword.contains("gpack", true)) {
                    stopSelf()
                } else {
                    minimizeToBubble()
                }
                return
            }
        }
        Toast.makeText(this, "ไม่พบแอป '$keyword' ในรถ", Toast.LENGTH_LONG).show()
    }

    private fun enterOverlayFullscreen(isVideoCustomView: Boolean) {
        if (!isOverlayFullscreen) {
            savedX = overlayParams.x
            savedY = overlayParams.y
            savedW = overlayParams.width
            savedH = overlayParams.height
            isOverlayFullscreen = true
        }

        if (isVideoCustomView) {
            normalLayout.visibility = View.GONE
            fullscreenContainer.visibility = View.VISIBLE
        } else {
            headerContainer.visibility = View.GONE
            normalLayout.visibility = View.VISIBLE
            fullscreenContainer.visibility = View.GONE
        }
        resizeGrip.visibility = View.GONE

        rootFrame.background = GradientDrawable().apply { setColor(Color.BLACK) }
        overlayParams.gravity = Gravity.TOP or Gravity.START
        overlayParams.x = 0
        overlayParams.y = 0
        overlayParams.width = WindowManager.LayoutParams.MATCH_PARENT
        overlayParams.height = WindowManager.LayoutParams.MATCH_PARENT
        overlayParams.flags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        safeUpdateLayout(rootFrame, overlayParams)

        fsFloatingPill.visibility = View.VISIBLE
        fsFloatingPill.bringToFront()
        if (isRemoteVisible) remoteOverlayPanel.bringToFront()
    }

    private fun exitOverlayFullscreen() {
        val cb = customViewCallback
        customView = null
        customViewCallback = null
        fullscreenContainer.removeAllViews()
        fullscreenContainer.visibility = View.GONE
        cb?.onCustomViewHidden()

        normalLayout.visibility = View.VISIBLE
        headerContainer.visibility = View.VISIBLE
        resizeGrip.visibility = View.VISIBLE
        fsFloatingPill.visibility = View.GONE

        if (isOverlayFullscreen) {
            isOverlayFullscreen = false
            rootFrame.background = windowRoundedBg()
            overlayParams.gravity = Gravity.TOP or Gravity.START
            overlayParams.x = savedX
            overlayParams.y = savedY
            overlayParams.width = savedW
            overlayParams.height = savedH
            overlayParams.flags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            safeUpdateLayout(rootFrame, overlayParams)
        }
    }

    private fun windowRoundedBg(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#F21C1C1E"))
        cornerRadius = dp(16).toFloat()
        setStroke(dp(1), Color.parseColor("#44FFFFFF"))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBubbleButton() {
        val themedCtx = ContextThemeWrapper(this, R.style.Theme_DriveHub)
        bubbleBtn = TextView(themedCtx).apply {
            text = " DriveHub"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DD1C1C1E"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            visibility = View.GONE
        }

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(140)
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        bubbleBtn.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = bubbleParams.x
                    initialY = bubbleParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    bubbleParams.x = initialX + dx
                    bubbleParams.y = initialY + dy
                    safeUpdateLayout(bubbleBtn, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) expandFromBubble()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(bubbleBtn, bubbleParams)
    }

    private fun toggleSize() {
        if (isOverlayFullscreen) exitOverlayFullscreen()
        val metrics = resources.displayMetrics
        isFullSize = !isFullSize
        overlayParams.gravity = Gravity.TOP or Gravity.START
        if (isFullSize) {
            overlayParams.width = (metrics.widthPixels * 0.90).toInt()
            overlayParams.height = (metrics.heightPixels * 0.84).toInt()
            overlayParams.x = (metrics.widthPixels * 0.05).toInt()
            overlayParams.y = (metrics.heightPixels * 0.08).toInt()
        } else {
            overlayParams.width = (metrics.widthPixels * 0.50).toInt()
            overlayParams.height = (metrics.heightPixels * 0.54).toInt()
            overlayParams.x = (metrics.widthPixels * 0.48).toInt()
            overlayParams.y = dp(48)
        }
        safeUpdateLayout(rootFrame, overlayParams)
        prefs.saveOverlayBounds(overlayParams.x, overlayParams.y, overlayParams.width, overlayParams.height)
    }

    private fun minimizeToBubble() {
        if (isOverlayFullscreen) exitOverlayFullscreen()
        isMinimized = true
        rootFrame.visibility = View.GONE
        bubbleBtn.visibility = View.VISIBLE
    }

    private fun expandFromBubble() {
        isMinimized = false
        bubbleBtn.visibility = View.GONE
        rootFrame.visibility = View.VISIBLE
    }

    private fun safeUpdateLayout(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            }
        } catch (_: Exception) { }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        stopOverlayGps()
        webView1.destroy()
        webView2.destroy()
        try { windowManager.removeView(rootFrame) } catch (_: Exception) {}
        try { windowManager.removeView(bubbleBtn) } catch (_: Exception) {}
    }
}
