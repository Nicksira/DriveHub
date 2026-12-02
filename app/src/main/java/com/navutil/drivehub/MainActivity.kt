package com.navutil.drivehub

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var appsRecyclerView: RecyclerView
    private lateinit var subBarContainer: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var fullscreenContainer: FrameLayout

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val desktopUA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val tvChannels = listOf(
        "Mono29 สด" to "https://mono29.com/livetv",
        "TrueID TV" to "https://tv.trueid.net/th-th/live",
        "ช่อง 3" to "https://ch3plus.com/live",
        "ช่อง 7" to "https://www.ch7.com/live.html",
        "One31" to "https://www.one31.net/live",
        "Workpoint" to "https://www.workpointtv.com/live-stream-page/",
        "ThaiPBS" to "https://www.thaipbs.or.th/live",
        "Thairath" to "https://www.thairath.co.th/tv/live"
    )

    private val youtubeShortcuts = listOf(
        "YouTube ปกติ" to "https://m.youtube.com",
        "YouTube Desktop" to "https://www.youtube.com",
        "YouTube TV" to "https://www.youtube.com/tv",
        "YouTube Music" to "https://music.youtube.com"
    )

    private val monoShortcuts = listOf(
        "Monomax" to "https://www.monomax.me",
        "Mono29 สด" to "https://mono29.com/livetv",
        "เปิดแอป Mono (ถ้าติดตั้งไว้)" to "APP:mono"
    )

    private val gameShortcuts = listOf(
        "Poki Games" to "https://poki.com",
        "CrazyGames" to "https://www.crazygames.com",
        "Xbox Cloud" to "https://www.xbox.com/play",
        "GeForce NOW" to "https://play.geforcenow.com",
        "RetroGames" to "https://www.retrogames.cc"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        appsRecyclerView = findViewById(R.id.appsRecyclerView)
        subBarContainer = findViewById(R.id.subBarContainer)
        urlInput = findViewById(R.id.urlInput)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)

        setupWebView()
        setupControls()
        setupBackHandler()

        showWebTab(tvChannels)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = desktopUA
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    urlInput.setText(url)
                    return false
                }
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                url?.let { urlInput.setText(it) }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                runOnUiThread { request?.grant(request.resources) }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                fullscreenContainer.visibility = View.VISIBLE
            }

            override fun onHideCustomView() {
                hideCustomView()
            }
        }
    }

    private fun hideCustomView() {
        fullscreenContainer.removeAllViews()
        fullscreenContainer.visibility = View.GONE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
    }

    private fun setupControls() {
        findViewById<Button>(R.id.btnTabTv).setOnClickListener { showWebTab(tvChannels) }
        findViewById<Button>(R.id.btnTabYt).setOnClickListener { showWebTab(youtubeShortcuts) }
        findViewById<Button>(R.id.btnTabMono).setOnClickListener { showWebTab(monoShortcuts) }
        findViewById<Button>(R.id.btnTabGame).setOnClickListener { showWebTab(gameShortcuts) }
        findViewById<Button>(R.id.btnTabApps).setOnClickListener { showAllAppsTab() }
        findViewById<Button>(R.id.btnReload).setOnClickListener { webView.reload() }

        findViewById<Button>(R.id.btnGo).setOnClickListener { loadUrlFromBar() }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                loadUrlFromBar()
                true
            } else false
        }

        findViewById<Button>(R.id.btnOverlayMode).setOnClickListener {
            launchOverlayMode(webView.url ?: "https://m.youtube.com")
        }
    }

    private fun loadUrlFromBar() {
        var url = urlInput.text.toString().trim()
        if (url.isEmpty()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }
        appsRecyclerView.visibility = View.GONE
        webView.visibility = View.VISIBLE
        webView.loadUrl(url)
    }

    private fun showWebTab(shortcuts: List<Pair<String, String>>) {
        appsRecyclerView.visibility = View.GONE
        webView.visibility = View.VISIBLE
        subBarContainer.removeAllViews()

        shortcuts.forEach { (label, target) ->
            val btn = Button(this).apply {
                text = label
                textSize = 13f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#263238"))
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 10, 0) }
                layoutParams = lp
                setOnClickListener {
                    if (target.startsWith("APP:")) {
                        openMatchingInstalledApp(target.removePrefix("APP:"))
                    } else {
                        webView.loadUrl(target)
                    }
                }
            }
            subBarContainer.addView(btn)
        }

        val firstUrl = shortcuts.firstOrNull { !it.second.startsWith("APP:") }?.second
        if (firstUrl != null) {
            webView.loadUrl(firstUrl)
        }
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
            launchPackage(match.activityInfo.packageName, freeform = false)
        } else {
            Toast.makeText(this, "ไม่พบแอป '$keyword' ในเครื่อง เปิดผ่านเว็บแทน", Toast.LENGTH_SHORT).show()
            webView.loadUrl("https://www.monomax.me")
        }
    }

    private fun showAllAppsTab() {
        webView.visibility = View.GONE
        appsRecyclerView.visibility = View.VISIBLE
        subBarContainer.removeAllViews()

        val hint = TextView(this).apply {
            text = "แตะ 1 ครั้ง = เปิดแอปปกติ  |  กดค้าง = เปิดแบบหน้าต่างลอย (Freeform)"
            setTextColor(Color.parseColor("#B0BEC5"))
            textSize = 14f
        }
        subBarContainer.addView(hint)

        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = pm.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                AppItem(
                    label = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName,
                    icon = it.loadIcon(pm)
                )
            }
            .sortedBy { it.label.lowercase() }

        val spanCount = if (resources.displayMetrics.widthPixels > 1200) 6 else 4
        appsRecyclerView.layoutManager = GridLayoutManager(this, spanCount)
        appsRecyclerView.adapter = AppGridAdapter(
            items = installed,
            onClick = { launchPackage(it.packageName, freeform = false) },
            onLongClick = { launchPackage(it.packageName, freeform = true) }
        )
    }

    private fun launchPackage(pkg: String, freeform: Boolean) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (freeform) {
            try {
                val options = ActivityOptions.makeBasic()
                val method = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode",
                    Int::class.javaPrimitiveType
                )
                method.invoke(options, 5)
                options.setLaunchBounds(Rect(80, 80, 1200, 760))
                startActivity(launchIntent, options.toBundle())
                return
            } catch (_: Exception) {
                Toast.makeText(this, "เฟิร์มแวร์ไม่รองรับ Freeform กำลังเปิดแบบปกติ", Toast.LENGTH_SHORT).show()
            }
        }
        startActivity(launchIntent)
    }

    private fun launchOverlayMode(url: String) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "กรุณาอนุญาตสิทธิ์ 'แสดงทับแอปอื่น' (Display over other apps)", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val serviceIntent = Intent(this, OverlayWebService::class.java).apply {
            putExtra("URL", url)
        }
        startForegroundService(serviceIntent)
        moveTaskToBack(true)
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    customView != null -> hideCustomView()
                    webView.visibility == View.VISIBLE && webView.canGoBack() -> webView.goBack()
                    else -> moveTaskToBack(true)
                }
            }
        })
    }

    data class AppItem(val label: String, val packageName: String, val icon: Drawable)

    class AppGridAdapter(
        private val items: List<AppItem>,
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
                layoutParams = LinearLayout.LayoutParams(108, 108)
            }
            val txt = TextView(ctx).apply {
                setTextColor(Color.WHITE)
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
