package com.navutil.drivehub

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.abs

class OverlayWebService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var rootContainer: LinearLayout
    private lateinit var webView: WebView
    private lateinit var bubbleBtn: Button
    private lateinit var overlayParams: WindowManager.LayoutParams
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var isFullSize = true
    private var isMinimized = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createOverlayPlayer()
        createBubbleButton()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra("URL")
        if (!url.isNullOrBlank()) {
            webView.loadUrl(url)
        }
        if (isMinimized) expandFromBubble()
        return START_STICKY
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
            .setContentTitle("DriveHub Overlay ทำงานอยู่")
            .setContentText("โหมดจอซ้อนสำหรับทีวี YouTube Mono และเกม")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(101, notification)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createOverlayPlayer() {
        val themedCtx = ContextThemeWrapper(this, R.style.Theme_DriveHub)
        rootContainer = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F1115"))
        }

        val topBar = LinearLayout(themedCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#181C24"))
            setPadding(10, 6, 10, 6)
        }

        fun makeBarBtn(label: String, bgHex: String, onClick: () -> Unit): Button {
            return Button(themedCtx).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(bgHex))
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    84
                ).apply { setMargins(0, 0, 8, 0) }
                layoutParams = lp
                setOnClickListener { onClick() }
            }
        }

        topBar.addView(makeBarBtn("ย่อเป็นปุ่ม", "#1E88E5") { minimizeToBubble() })
        topBar.addView(makeBarBtn("ย่อ/ขยายจอ", "#455A64") { toggleSize() })
        topBar.addView(makeBarBtn("TV", "#2E7D32") { webView.loadUrl("https://mono29.com/livetv") })
        topBar.addView(makeBarBtn("YT", "#C62828") { webView.loadUrl("https://m.youtube.com") })
        topBar.addView(makeBarBtn("Mono", "#EF6C00") { webView.loadUrl("https://www.monomax.me") })
        topBar.addView(makeBarBtn("Game", "#6A1B9A") { webView.loadUrl("https://poki.com") })
        topBar.addView(makeBarBtn("แอปทั้งหมด", "#00838F") {
            val i = Intent(this@OverlayWebService, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
            minimizeToBubble()
        })
        topBar.addView(makeBarBtn("ปิด", "#B71C1C") { stopSelf() })

        webView = WebView(themedCtx).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        }
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.grant(request.resources)
            }
        }

        rootContainer.addView(topBar)
        rootContainer.addView(webView)

        val metrics = resources.displayMetrics
        overlayParams = WindowManager.LayoutParams(
            (metrics.widthPixels * 0.92).toInt(),
            (metrics.heightPixels * 0.85).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        windowManager.addView(rootContainer, overlayParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBubbleButton() {
        val themedCtx = ContextThemeWrapper(this, R.style.Theme_DriveHub)
        bubbleBtn = Button(themedCtx).apply {
            text = "HUB"
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#E53935"))
            visibility = View.GONE
        }

        bubbleParams = WindowManager.LayoutParams(
            130,
            130,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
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
                    windowManager.updateViewLayout(bubbleBtn, bubbleParams)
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
        val metrics = resources.displayMetrics
        isFullSize = !isFullSize
        if (isFullSize) {
            overlayParams.width = (metrics.widthPixels * 0.95).toInt()
            overlayParams.height = (metrics.heightPixels * 0.88).toInt()
            overlayParams.gravity = Gravity.CENTER
            overlayParams.x = 0
            overlayParams.y = 0
        } else {
            overlayParams.width = (metrics.widthPixels * 0.52).toInt()
            overlayParams.height = (metrics.heightPixels * 0.55).toInt()
            overlayParams.gravity = Gravity.TOP or Gravity.END
            overlayParams.x = 20
            overlayParams.y = 80
        }
        windowManager.updateViewLayout(rootContainer, overlayParams)
    }

    private fun minimizeToBubble() {
        isMinimized = true
        rootContainer.visibility = View.GONE
        bubbleBtn.visibility = View.VISIBLE
    }

    private fun expandFromBubble() {
        isMinimized = false
        bubbleBtn.visibility = View.GONE
        rootContainer.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        super.onDestroy()
        webView.destroy()
        try { windowManager.removeView(rootContainer) } catch (_: Exception) {}
        try { windowManager.removeView(bubbleBtn) } catch (_: Exception) {}
    }
}
