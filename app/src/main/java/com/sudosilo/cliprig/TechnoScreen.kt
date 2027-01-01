package com.sudosilo.cliprig

// PURPLE PHONE EDIT: Techno, the stuffed bear mascot who introduces the apps. The puppet, his moves
// and the video saver are one page, docs/techno. The app carries its own copy, so it opens offline,
// and the same files run in a browser from ClipRig's GitHub Pages site.
// Finished videos land in Movies/Techno, where Videos on this phone can cut them.

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class TechnoScreen(private val act: AppCompatActivity, private val pickFile: (Intent) -> Unit) {

    companion object {
        const val PAGE = "https://appassets.androidplatform.net/techno/index.html"
        private const val HOST = "appassets.androidplatform.net"
        private const val ELEVEN = "https://api.elevenlabs.io/v1"
    }

    private lateinit var web: WebView
    private var loaded = false

    // Techno has one voice, set in docs/techno/techno-voice.js. Any other voice is refused here.
    private val voicePath: String by lazy {
        val js = runCatching { act.assets.open("techno/techno-voice.js").bufferedReader().use { it.readText() } }.getOrDefault("")
        val id = Regex("id: \"([A-Za-z0-9]+)\"").find(js)?.groupValues?.get(1).orEmpty()
        if (id.isEmpty()) "" else "/text-to-speech/$id/with-timestamps?output_format=mp3_44100_128"
    }
    private var waiting: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun build(): View {
        web = WebView(act).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            setBackgroundColor(Color.WHITE)
            addJavascriptInterface(Bridge(), "CliprigTechno")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.host != HOST) return null
                    val path = request.url.path.orEmpty().trimStart('/')
                    if (!path.startsWith("techno/") || path.contains("..")) return null
                    val mime = if (path.endsWith(".js")) "application/javascript" else "text/html"
                    return runCatching { WebResourceResponse(mime, "utf-8", act.assets.open(path)) }.getOrNull()
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.url.host == HOST && request.url.path.orEmpty().contains("/techno")) return false
                    runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(view: WebView, done: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
                    waiting?.onReceiveValue(null)
                    waiting = done
                    val types = params.acceptTypes.flatMap { it.split(",") }.map { it.trim() }.filter { it.contains("/") }
                    val pick = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(if (types.size == 1) types[0] else "*/*")
                    if (types.size > 1) pick.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
                    if (runCatching { pickFile(pick) }.isFailure) { waiting = null; done.onReceiveValue(null) }
                    return true
                }
            }
        }
        return web
    }

    fun refresh() {
        if (!loaded) { loaded = true; web.loadUrl(PAGE) }
    }

    // Leaving the screen stops a running show.
    fun stop() {
        if (loaded) web.evaluateJavascript("window.technoPage && technoPage.stopShow()", null)
    }

    fun picked(uri: Uri?) {
        val w = waiting ?: return
        waiting = null
        w.onReceiveValue(if (uri == null) null else arrayOf(uri))
    }

    private class Open(val uri: Uri, val out: OutputStream)

    inner class Bridge {
        private val files = ConcurrentHashMap<String, Open>()

        // Files come over in pieces so a long video does not fill the memory.
        @JavascriptInterface
        fun begin(name: String, mime: String): String = runCatching {
            val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "-").ifBlank { "cliprig-techno-v1-" + System.currentTimeMillis() }
            val video = mime.startsWith("video/")
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safe)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS) + "/Techno")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val home = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = act.contentResolver.insert(home, v) ?: error("no uri")
            val out = act.contentResolver.openOutputStream(uri) ?: error("no stream")
            val id = UUID.randomUUID().toString()
            files[id] = Open(uri, out)
            id
        }.getOrDefault("")

        @JavascriptInterface
        fun add(id: String, b64: String): Boolean {
            val f = files[id] ?: return false
            val ok = runCatching { f.out.write(Base64.decode(b64, Base64.DEFAULT)) }.isSuccess
            if (!ok) {
                files.remove(id)
                runCatching { f.out.close() }
                runCatching { act.contentResolver.delete(f.uri, null, null) }
            }
            return ok
        }

        @JavascriptInterface
        fun end(id: String): Boolean {
            val f = files.remove(id) ?: return false
            return runCatching {
                f.out.close()
                act.contentResolver.update(f.uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }.isSuccess
        }

        @JavascriptInterface
        fun hasKey(): Boolean = Store.elevenKey.isNotBlank()

        // ElevenLabs calls use the key saved in Radio promo. The key itself is never handed to the page.
        @JavascriptInterface
        fun eleven(id: Int, path: String, body: String, pageKey: String) {
            thread {
                var code = 0
                var text = ""
                val key = Store.elevenKey.ifBlank { pageKey }
                when {
                    voicePath.isEmpty() || path != voicePath -> text = "That is not Techno's voice, so it was not recorded."
                    key.isBlank() -> text = "Paste your ElevenLabs key in the Voice tab."
                    else -> runCatching {
                        val c = URL(ELEVEN + path).openConnection() as HttpURLConnection
                        c.setRequestProperty("xi-api-key", key)
                        c.connectTimeout = 15000; c.readTimeout = 120000
                        if (body.isNotEmpty()) {
                            c.requestMethod = "POST"; c.doOutput = true
                            c.setRequestProperty("Content-Type", "application/json")
                            c.outputStream.use { it.write(body.toByteArray()) }
                        }
                        val got = c.responseCode
                        text = (if (got == 200) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                        code = got
                    }.onFailure { code = 0; text = "Could not reach ElevenLabs." }
                }
                val js = "technoAnswer($id,$code,${JSONObject.quote(text)})"
                act.runOnUiThread { web.evaluateJavascript(js, null) }
            }
        }
    }
}
