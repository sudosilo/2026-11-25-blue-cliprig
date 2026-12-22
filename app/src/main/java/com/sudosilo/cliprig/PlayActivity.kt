package com.sudosilo.cliprig

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class PlayActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "url"
        var current: Activity? = null
    }

    private lateinit var web: WebView
    private lateinit var badge: TextView
    private var stopped = false
    // BLUE PHONE EDIT: clean recording. The buttons fade out so they never show up in a clip.
    private lateinit var pill: LinearLayout
    private lateinit var hint: TextView
    private lateinit var trouble: LinearLayout
    private var dots: TouchDots? = null
    private var face: FaceCam? = null
    private var onFace = false
    private var pillUp = true
    private val fadePill = Runnable { showPill(false) }
    private var fileReply: android.webkit.ValueCallback<Array<android.net.Uri>>? = null
    private val filePick = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()) { list ->
        fileReply?.onReceiveValue(list.toTypedArray()); fileReply = null
    }

    private fun showPill(up: Boolean) {
        pill.removeCallbacks(fadePill)
        if (!Store.hideButtons) return
        pillUp = up
        SessionLog.buttons(up)
        pill.visibility = if (up) View.VISIBLE else View.GONE
        hint.visibility = pill.visibility
        if (up) pill.postDelayed(fadePill, 3500)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val r = android.graphics.Rect()
        val onPill = ::pill.isInitialized && pill.visibility == View.VISIBLE && pill.getGlobalVisibleRect(r) && r.contains(ev.x.toInt(), ev.y.toInt())
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onFace = onPill || face?.covers(ev) == true
        if (!onFace) dots?.feed(ev)
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        if (Store.sideways) requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val root = FrameLayout(this)
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = false

            // BLUE PHONE EDIT: a dead link says so instead of recording an error page.
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame && !stopped) trouble.visibility = View.VISIBLE
            }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, r: android.webkit.WebResourceResponse) {
                if (request.isForMainFrame && !stopped) trouble.visibility = View.VISIBLE
            }

            // BLUE PHONE EDIT: built in pages like TV Wall load from inside the app, offline.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
                val u = request.url
                if (u.host != "appassets.androidplatform.net") return null
                val path = (u.path ?: "").trimStart('/').ifEmpty { "tvwall/index.html" }
                if (path.contains("..")) return null
                return runCatching {
                    val mime = when {
                        path.endsWith(".html") -> "text/html"; path.endsWith(".js") -> "application/javascript"
                        path.endsWith(".css") -> "text/css"; path.endsWith(".png") -> "image/png"
                        else -> "application/octet-stream"
                    }
                    android.webkit.WebResourceResponse(mime, "utf-8", assets.open(path))
                }.getOrNull()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            // BLUE PHONE EDIT: apps that listen can use the microphone, after you say yes.
            override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                val mic = android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE
                if (mic !in request.resources) { request.deny(); return }
                androidx.appcompat.app.AlertDialog.Builder(this@PlayActivity)
                    .setMessage("${request.origin.host ?: "This app"} wants to use the microphone.")
                    .setPositiveButton("Allow") { _, _ -> request.grant(arrayOf(mic)) }
                    .setNegativeButton("No") { _, _ -> request.deny() }
                    .setOnCancelListener { request.deny() }.show()
            }
            // Apps that take a photo or a sound file can open the picker.
            override fun onShowFileChooser(v: WebView, cb: android.webkit.ValueCallback<Array<android.net.Uri>>, p: FileChooserParams): Boolean {
                fileReply?.onReceiveValue(null)
                fileReply = cb
                val type = p.acceptTypes.firstOrNull { it.contains('/') } ?: "*/*"
                return runCatching { filePick.launch(type); true }.getOrElse { fileReply = null; false }
            }
        }
        web.addJavascriptInterface(Bridge(), "cliprig")
        web.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) SessionLog.tap()
            false
        }
        root.addView(web, FrameLayout.LayoutParams(-1, -1))

        val dp = resources.displayMetrics.density
        root.addView(Heartbeat(this), FrameLayout.LayoutParams(2, 2))
        if (Store.touchDots) dots = TouchDots(this).also { root.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        if (Store.faceCam && androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            face = FaceCam(this).also { it.attach(root) }
        }
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 28 * dp
                setColor(0xCC0F1A33.toInt())
                setStroke((2 * dp).toInt(), 0xFF1E6BFF.toInt())
            }
            setPadding((6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt())
            alpha = 0.85f
        }
        fun circle(label: String, color: Int): TextView = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        }
        hint = TextView(this).apply {
            text = "Press back to bring these buttons back"
            setTextColor(Color.WHITE); textSize = 14f
            background = GradientDrawable().apply { cornerRadius = 14 * dp; setColor(0xCC0F1A33.toInt()) }
            setPadding((12 * dp).toInt(), (7 * dp).toInt(), (12 * dp).toInt(), (7 * dp).toInt())
            visibility = View.GONE
        }
        val markBtn = circle("★", 0xFF1E6BFF.toInt())
        val stopBtn = circle("■", 0xFFE53935.toInt())
        badge = TextView(this).apply {
            text = "0"
            setTextColor(0xFFBFD4FF.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            minWidth = (26 * dp).toInt()
        }
        val size = (44 * dp).toInt()
        pill.addView(markBtn, LinearLayout.LayoutParams(size, size))
        pill.addView(badge, LinearLayout.LayoutParams(-2, -2))
        pill.addView(stopBtn, LinearLayout.LayoutParams(size, size))
        val plp = FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = (40 * dp).toInt(); rightMargin = (12 * dp).toInt()
        }
        root.addView(pill, plp)
        root.addView(hint, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.END; topMargin = (104 * dp).toInt(); rightMargin = (12 * dp).toInt()
        })
        trouble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(PAPER); isClickable = true
            setPadding((28 * dp).toInt(), 0, (28 * dp).toInt(), 0)
            addView(label("That link did not open", 22f, INK, true))
            addView(label("Check the internet or the test link, then try again.", 15f, MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
            addView(blueButton("Try again") { visibility = View.GONE; web.reload() }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(20) })
            addView(blueButton("Stop, keep nothing", false) { SessionLog.throwAway = true; finishRun() }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(10) })
            visibility = View.GONE
        }
        root.addView(trouble, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        showPill(true)

        makeDraggable(pill, markBtn) { SessionLog.mark(); showPill(true) }
        makeDraggable(pill, stopBtn) { finishRun() }
        makeDraggable(pill, badge) {}

        SessionLog.listener = { runOnUiThread { badge.text = SessionLog.highlightCount().toString() } }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // BLUE PHONE EDIT: first back brings the buttons back, second back stops.
                if (Store.hideButtons && !pillUp) showPill(true) else finishRun()
            }
        })

        web.loadUrl(intent.getStringExtra(EXTRA_URL) ?: "about:blank")
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeDraggable(pill: View, handle: View, onTap: () -> Unit) {
        var downX = 0f; var downY = 0f; var startX = 0f; var startY = 0f; var moved = false
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = pill.translationX; startY = pill.translationY; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (moved || dx * dx + dy * dy > 400) {
                        moved = true
                        pill.translationX = startX + dx; pill.translationY = startY + dy
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap()
            }
            true
        }
    }

    private fun finishRun() {
        if (stopped) return
        stopped = true
        web.onPause()
        web.loadUrl("about:blank")
        RecordService.instance?.stopRecording() ?: finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                SessionLog.mark()
                web.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        SessionLog.listener = null
        if (current === this) current = null
        runCatching { web.destroy() }
        super.onDestroy()
    }

    inner class Bridge {
        @JavascriptInterface fun mark(type: String?) { SessionLog.event(type ?: "event") }
        @JavascriptInterface fun mark() { SessionLog.event("event") }
    }
}
