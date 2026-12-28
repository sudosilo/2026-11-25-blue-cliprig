package com.sudosilo.cliprig

// PURPLE PHONE EDIT: 67 Idea Generator, moved in from its own site. Sixty second pitch takes
// per project, transcripts, voice versions and exports. The page lives on ClipRig's GitHub Pages
// site and keeps its data in Supabase, so it works the same here and in a browser.

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class IdeaScreen(private val act: AppCompatActivity, private val askMic: () -> Unit) {

    companion object {
        const val URL = "https://sudosilo.github.io/2026-11-25-blue-cliprig/67/"
        private const val HOST = "sudosilo.github.io"
    }

    private lateinit var web: WebView
    private var loaded = false
    private var waiting: PermissionRequest? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun build(): View {
        web = WebView(act).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            setBackgroundColor(Color.WHITE)
            addJavascriptInterface(Saver(), "CliprigSave")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // Links that leave the 67 page open in the browser.
                    if (request.url.host == HOST && request.url.path.orEmpty().contains("/67")) return false
                    runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    val wantsMic = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    if (!wantsMic || request.origin.host != HOST) { request.deny(); return }
                    if (hasMic()) request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    else { waiting = request; askMic() }
                }
            }
        }
        return web
    }

    fun refresh() {
        if (!loaded) { loaded = true; web.loadUrl(URL) }
    }

    fun goBack(): Boolean {
        if (::web.isInitialized && web.canGoBack()) { web.goBack(); return true }
        return false
    }

    fun micResult(ok: Boolean) {
        val r = waiting ?: return
        waiting = null
        if (ok) r.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) else r.deny()
    }

    private fun hasMic() = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // The page hands exported takes here, and they land in Downloads under their own names.
    inner class Saver {
        @JavascriptInterface
        fun save(name: String, mime: String, b64: String) {
            val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "-").ifBlank { "67-take" }
            val ok = runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safe)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/67 Idea Generator")
                }
                val uri = act.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("no uri")
                act.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("no stream")
            }.isSuccess
            act.runOnUiThread {
                Toast.makeText(act, if (ok) "Saved $safe to Downloads" else "Could not save $safe", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
