@file:Suppress("PackageDirectoryMismatch")
package com.sudosilo.cliprig.desk

// BLUE PHONE EDIT: plays a game in a phone sized browser on a hidden screen and records it, with its
// sound, taps, stars and highlight events, into the same kind of session the phone app saves.

import com.sudosilo.cliprig.GameEvent
import com.sudosilo.cliprig.Session
import com.sudosilo.cliprig.Store
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private class Cdp(url: String, val onEvent: (String, JSONObject) -> Unit) : WebSocket.Listener {
    private val ids = AtomicInteger()
    private val waiting = ConcurrentHashMap<Int, CompletableFuture<JSONObject>>()
    private val sb = StringBuilder()
    private val ws = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI(url), this).get(10, TimeUnit.SECONDS)

    override fun onText(w: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
        sb.append(data)
        if (last) {
            val o = JSONObject(sb.toString()); sb.setLength(0)
            if (o.has("id")) waiting.remove(o.getInt("id"))?.complete(o)
            else onEvent(o.optString("method"), o.optJSONObject("params") ?: JSONObject())
        }
        w.request(1)
        return null
    }

    @Synchronized fun send(m: String, p: JSONObject): CompletableFuture<JSONObject> {
        val id = ids.incrementAndGet()
        val f = CompletableFuture<JSONObject>(); waiting[id] = f
        ws.sendText(JSONObject().put("id", id).put("method", m).put("params", p).toString(), true).get(10, TimeUnit.SECONDS)
        return f
    }

    fun call(m: String, vararg p: Pair<String, Any?>): JSONObject {
        val r = send(m, JSONObject(p.toMap())).get(30, TimeUnit.SECONDS)
        r.optJSONObject("error")?.let { error("$m: ${it.optString("message")}") }
        return r.optJSONObject("result") ?: JSONObject()
    }

    fun eval(js: String): JSONObject = call("Runtime.evaluate", "expression" to js, "awaitPromise" to true, "returnByValue" to true)
    fun close() { runCatching { ws.abort() } }
}

object Recorder {
    data class Plan(val url: String, val gameId: String, val name: String, val seconds: Int, val steps: File?, val bot: File?,
                    val warmMs: Long, val wide: Boolean, val scale: Int,
                    // BLUE PHONE EDIT: beats to play on, counted from the start of the recording, and when each one was really played.
                    val beats: LongArray? = null, val played: MutableList<Pair<Long, Int>> = ArrayList(),
                    // The piece of the song an app hears through its microphone, starting on the first beat.
                    val song: File? = null, val moves: List<String>? = null)

    private const val HOOK = """
(() => {
  if (window.__cr) return; const cr = window.__cr = { outs: [], els: new Set() };
  const say = o => { try { __cliprig(JSON.stringify(o)); } catch (e) {} };
  window.cliprig = { mark: t => say({ k: 'event', at: Date.now(), type: String(t || 'event') }) };
  const AC = window.AudioContext || window.webkitAudioContext;
  const conn = AudioNode.prototype.connect;
  const tap = ctx => { if (!ctx.__crOut) { ctx.__crOut = ctx.createMediaStreamDestination(); cr.outs.push(ctx.__crOut.stream); cr.join && cr.join(ctx.__crOut.stream); } return ctx.__crOut; };
  AudioNode.prototype.connect = function (to, ...a) {
    const r = conn.call(this, to, ...a);
    if (to && to === this.context.destination && this.context instanceof AC && this.context !== cr.ctx) { try { conn.call(this, tap(this.context), ...(a.length ? [a[0]] : [])); } catch (e) {} }
    return r;
  };
  const play = HTMLMediaElement.prototype.play;
  HTMLMediaElement.prototype.play = function () {
    if (!cr.els.has(this)) { cr.els.add(this); try { const s = this.captureStream(); const add = () => { if (s.getAudioTracks().length) { cr.outs.push(s); cr.join && cr.join(s); } }; s.getAudioTracks().length ? add() : s.addEventListener('addtrack', add, { once: true }); } catch (e) {} }
    return play.call(this);
  };
  if (window.__crSong) {
    const mic = {}; let tape; // stands in for the microphone
    const get = () => { if (!mic.ctx) { mic.ctx = new AC(); mic.out = mic.ctx.createMediaStreamDestination(); const q = mic.ctx.createConstantSource(); q.offset.value = 0; conn.call(q, mic.out); q.start();
      tape = mic.ctx.decodeAudioData(Uint8Array.from(atob(window.__crSong), c => c.charCodeAt(0)).buffer).then(b => mic.buf = b); } return mic; };
    const md = navigator.mediaDevices || (() => { const o = {}; Object.defineProperty(navigator, 'mediaDevices', { value: o }); return o; })();
    const old = md.getUserMedia && md.getUserMedia.bind(md);
    md.getUserMedia = async c => { if (!c || !c.audio || c.video) { if (old) return old(c); throw new DOMException('none', 'NotFoundError'); } const m = get(); await m.ctx.resume(); return m.out.stream.clone(); };
    cr.song = async at => { const m = get(); await m.ctx.resume(); await tape; const go = () => { if (m.src) return; m.src = m.ctx.createBufferSource(); m.src.buffer = m.buf; conn.call(m.src, m.out); const d = (at - Date.now()) / 1000; m.src.start(m.ctx.currentTime + Math.max(0, d), Math.max(0, -d)); }; go(); return 1; };
  }
  cr.start = async () => {
    const c = cr.ctx = new AC(); await c.resume();
    const out = c.createMediaStreamDestination();
    const quiet = c.createConstantSource(); quiet.offset.value = 0; conn.call(quiet, out); quiet.start();
    const seen = new Set();
    cr.join = s => { if (seen.has(s)) return; seen.add(s); try { conn.call(c.createMediaStreamSource(s), out); } catch (e) {} };
    cr.outs.forEach(cr.join);
    const m = cr.rec = new MediaRecorder(out.stream, { mimeType: 'audio/webm;codecs=opus', audioBitsPerSecond: 192000 });
    let line = Promise.resolve();
    m.ondataavailable = e => { line = line.then(async () => { const b = new Uint8Array(await e.data.arrayBuffer()); let t = ''; for (let i = 0; i < b.length; i += 32768) t += String.fromCharCode.apply(null, b.subarray(i, i + 32768)); say({ k: 'sound', data: btoa(t) }); }); };
    cr.stop = () => new Promise(r => { m.onstop = () => { line = line.then(() => { say({ k: 'end' }); r(1); }); }; m.stop(); });
    const go = new Promise(r => m.onstart = () => r(Date.now())); m.start(1000); return go;
  };
  if (window === window.top && DOTS) addEventListener('DOMContentLoaded', () => {
    const c = document.createElement('div'); c.style.cssText = 'position:fixed;inset:0;pointer-events:none;z-index:2147483647'; document.documentElement.appendChild(c);
    const live = {};
    const dot = (x, y) => { const d = document.createElement('div'); d.style.cssText = `position:absolute;left:${'$'}{x - 19}px;top:${'$'}{y - 19}px;width:33px;height:33px;border-radius:50%;background:rgba(255,255,255,.47);border:2.5px solid rgba(30,107,255,.9)`; c.appendChild(d); return d; };
    const ring = (x, y) => { const d = document.createElement('div'); d.style.cssText = `position:absolute;left:${'$'}{x - 52}px;top:${'$'}{y - 52}px;width:100px;height:100px;border-radius:50%;border:2px solid rgb(30,107,255)`; c.appendChild(d); d.animate([{ transform: 'scale(.35)', opacity: .82 }, { transform: 'scale(1)', opacity: 0 }], 420).onfinish = () => d.remove(); };
    addEventListener('pointerdown', e => { say({ k: 'tap', at: Date.now() }); live[e.pointerId] = dot(e.clientX, e.clientY); ring(e.clientX, e.clientY); }, true);
    addEventListener('pointermove', e => { const d = live[e.pointerId]; if (d) { d.style.left = e.clientX - 19 + 'px'; d.style.top = e.clientY - 19 + 'px'; } }, true);
    for (const t of ['pointerup', 'pointercancel']) addEventListener(t, e => { const d = live[e.pointerId]; if (d) { d.remove(); delete live[e.pointerId]; } }, true);
  });
})();"""

    private fun chrome(): String {
        System.getenv("CLIPRIG_CHROME")?.let { return it }
        val names = listOf("google-chrome", "google-chrome-stable", "chromium", "chromium-browser", "chrome")
        return System.getenv("PATH").split(":").firstNotNullOfOrNull { d -> names.map { File(d, it) }.firstOrNull { it.canExecute() } }?.path
            ?: error("Recording needs Chrome or Chromium, and neither one is installed")
    }

    fun record(p: Plan, assets: (String) -> ByteArray): Session {
        val id = UUID.randomUUID().toString().take(12)
        val dir = File(Store.workDir, "rec-$id").apply { mkdirs() }
        val wCss = if (p.wide) 780 else 360; val hCss = if (p.wide) 360 else 780
        val w = wCss * p.scale; val h = hCss * p.scale
        val procs = mutableListOf<Process>()
        var cdp: Cdp? = null
        try {
            // Hidden screen.
            val num = File(dir, "display")
            val x = ProcessBuilder("sh", "-c", "exec Xvfb -displayfd 3 -screen 0 ${w}x${h}x24 -nolisten tcp 3>'${num.path}'")
                .redirectErrorStream(true).redirectOutput(File(dir, "xvfb.log")).start().also { procs.add(it) }
            waitFor("the hidden screen", 10) { check(x.isAlive) { "Recording needs Xvfb, and it did not start" }; num.exists() && num.readText().isNotBlank() }
            val display = ":" + num.readText().trim()

            // Built in pages are copied out so the browser can open them with no internet.
            var url = p.url
            if (url.startsWith("https://appassets.androidplatform.net/")) {
                val f = File(dir, "page.html"); f.writeBytes(assets(url.removePrefix("https://appassets.androidplatform.net/"))); url = f.toURI().toString()
            } else if (File(url).exists()) url = File(url).absoluteFile.toURI().toString()

            val profile = File(dir, "profile")
            val args = mutableListOf(chrome(), "--remote-debugging-port=0", "--user-data-dir=${profile.path}", "--no-first-run", "--no-default-browser-check",
                "--kiosk", "--window-position=0,0", "--window-size=$wCss,$hCss", "--force-device-scale-factor=${p.scale}", "--hide-scrollbars", "--disable-infobars",
                "--autoplay-policy=no-user-gesture-required", "--disable-background-timer-throttling", "--disable-renderer-backgrounding",
                "--disable-features=Translate,CalculateNativeWinOcclusion", "--enable-unsafe-swiftshader", "--ignore-gpu-blocklist", "--test-type")
            if (System.getProperty("user.name") == "root") args.add("--no-sandbox")
            System.getenv("CLIPRIG_CHROME_ARGS")?.split(" ")?.filter { it.isNotBlank() }?.let { args.addAll(it) }
            args.add("about:blank")
            val br = ProcessBuilder(args).apply { environment()["DISPLAY"] = display; redirectErrorStream(true); redirectOutput(File(dir, "chrome.log")) }.start().also { procs.add(it) }
            val portFile = File(profile, "DevToolsActivePort")
            waitFor("the browser", 30) { check(br.isAlive) { "The browser closed: " + File(dir, "chrome.log").readText().takeLast(300) }; portFile.exists() && portFile.readLines().size >= 2 }
            val port = portFile.readLines()[0]
            var ws = ""
            waitFor("the browser page", 15) {
                val a = JSONArray(URI("http://127.0.0.1:$port/json").toURL().readText())
                ws = (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("type") == "page" }?.optString("webSocketDebuggerUrl") ?: ""
                ws.isNotBlank()
            }

            val taps = java.util.Collections.synchronizedList(ArrayList<Long>())
            val marks = java.util.Collections.synchronizedList(ArrayList<Long>())
            val events = java.util.Collections.synchronizedList(ArrayList<Pair<Long, String>>())
            val sound = File(dir, "sound.webm").outputStream()
            val soundEnd = CompletableFuture<Unit>()
            val loaded = CompletableFuture<Unit>()
            var failed = ""
            val c = Cdp(ws) { m, o ->
                when (m) {
                    "Runtime.bindingCalled" -> {
                        val q = JSONObject(o.optString("payload"))
                        when (q.optString("k")) {
                            "tap" -> taps.add(q.getLong("at"))
                            "event" -> events.add(q.getLong("at") to q.optString("type"))
                            "sound" -> sound.write(java.util.Base64.getDecoder().decode(q.getString("data")))
                            "end" -> soundEnd.complete(Unit)
                        }
                    }
                    "Page.loadEventFired" -> loaded.complete(Unit)
                    "Network.responseReceived" -> if (o.optString("type") == "Document") o.optJSONObject("response")?.let { if (it.optInt("status") >= 400 && failed.isEmpty() && !loaded.isDone) failed = "the page answered ${it.optInt("status")}" }
                }
            }
            cdp = c
            c.call("Page.enable"); c.call("Runtime.enable"); c.call("Network.enable")
            c.call("Runtime.addBinding", "name" to "__cliprig")
            c.call("Emulation.setDeviceMetricsOverride", "width" to wCss, "height" to hCss, "deviceScaleFactor" to p.scale, "mobile" to true)
            c.call("Emulation.setTouchEmulationEnabled", "enabled" to true, "maxTouchPoints" to 5)
            val ua = c.call("Browser.getVersion").optString("userAgent").replace(Regex("\\(X11[^)]*\\)"), "(Linux; Android 15; Mobile)").replace("Safari", "Mobile Safari")
            c.call("Emulation.setUserAgentOverride", "userAgent" to ua)
            if (p.song == null) c.call("Page.addScriptToEvaluateOnNewDocument", "source" to HOOK.replace("DOTS", "${Store.touchDots}"))
            p.song?.let { c.call("Page.addScriptToEvaluateOnNewDocument", "source" to "if(window===window.top)window.__crSong='${java.util.Base64.getEncoder().encodeToString(it.readBytes())}';" + HOOK.replace("DOTS", "${Store.touchDots}")) }
            c.call("Page.navigate", "url" to url).optString("errorText").let { if (it.isNotEmpty()) error("That link did not open: $it") }
            runCatching { loaded.get(45, TimeUnit.SECONDS) }
            if (failed.isNotEmpty()) error("That link did not open: $failed")
            Thread.sleep(p.warmMs)

            fun touch(type: String, x: Double, y: Double) = c.call("Input.dispatchTouchEvent", "type" to type,
                "touchPoints" to (if (type == "touchEnd") JSONArray() else JSONArray().put(JSONObject().put("x", x).put("y", y))))
            // Places can be written as part of the screen, zero to one, or as phone pixels.
            fun px(s: String) = s.toDouble().let { if (it <= 1.0) it * wCss else it }
            fun py(s: String) = s.toDouble().let { if (it <= 1.0) it * hCss else it }
            fun step(line: String) {
                val a = line.trim().split(Regex("\\s+"))
                when (a[0]) {
                    "tap" -> { touch("touchStart", px(a[1]), py(a[2])); Thread.sleep(70); touch("touchEnd", 0.0, 0.0) }
                    "hold" -> { touch("touchStart", px(a[1]), py(a[2])); Thread.sleep(a[3].toLong()); touch("touchEnd", 0.0, 0.0) }
                    "drag" -> {
                        val x0 = px(a[1]); val y0 = py(a[2]); val x1 = px(a[3]); val y1 = py(a[4]); val ms = a.getOrNull(5)?.toLong() ?: 400
                        touch("touchStart", x0, y0); val n = maxOf(2, (ms / 25).toInt())
                        for (i in 1..n) { Thread.sleep(ms / n); touch("touchMove", x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) }
                        touch("touchEnd", 0.0, 0.0)
                    }
                    "click" -> { // presses the first thing on the page with these words on it
                        val r = c.eval("(()=>{const w=${JSONObject.quote(line.trim().removePrefix("click").trim().lowercase())};const l=[...document.querySelectorAll('button,a,[role=button],[onclick],input,label,li,div,span')].filter(e=>(e.innerText||e.value||e.ariaLabel||'').trim().toLowerCase().includes(w)&&e.getClientRects().length).sort((p,q)=>(p.innerText||'').length-(q.innerText||'').length);if(!l[0])return null;l[0].scrollIntoView({block:'nearest'});const b=l[0].getBoundingClientRect();return [b.x+b.width/2,b.y+b.height/2]})()")
                        val v = r.optJSONObject("result")?.optJSONArray("value")
                        if (v == null) println("nothing on the page says: ${line.trim().removePrefix("click").trim()}") else step("tap ${maxOf(1.01, v.getDouble(0))} ${maxOf(1.01, v.getDouble(1))}")
                    }
                    "key" -> for (t in listOf("keyDown", "keyUp")) { c.call("Input.dispatchKeyEvent", "type" to t, "key" to a[1], "code" to a.getOrElse(2) { a[1] }, "windowsVirtualKeyCode" to (KEYS[a[1]] ?: a[1].uppercase()[0].code)); Thread.sleep(50) }
                    "wait" -> Thread.sleep(a[1].toLong())
                    "star" -> marks.add(System.currentTimeMillis())
                    "js" -> c.eval(line.trim().removePrefix("js").trim())
                    else -> error("I do not know the step: $line")
                }
            }
            val lines = (p.steps?.readLines() ?: p.moves)?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") } ?: emptyList()
            // Steps above a line that says record run first, to get past menus.
            val cut = lines.indexOf("record")
            if (cut > 0) lines.take(cut).forEach { step(it) }
            // BLUE PHONE EDIT: with no steps of its own, an app being played on the beat gets its start button pressed.
            else if (p.beats != null && lines.isEmpty()) for (find in listOf(START, START.replace("play|start|begin|go|new game|enter|demo|power on", "use mic|mic|microphone|listen"))) { c.eval(find).optJSONObject("result")?.optJSONArray("value")?.let { step("tap ${maxOf(1.01, it.getDouble(0))} ${maxOf(1.01, it.getDouble(1))}"); Thread.sleep(1200) } }

            // Sound and picture start together, and the clock they share lines them back up.
            val soundAt = c.eval("__cr.start()").getJSONObject("result").optDouble("value", 0.0).toLong()
            val screen = File(dir, "screen.mkv"); val recLog = File(dir, "screen.log")
            val rec = ProcessBuilder("ffmpeg", "-y", "-f", "x11grab", "-framerate", "30", "-video_size", "${w}x$h", "-draw_mouse", "0", "-i", display,
                "-c:v", "libx264", "-preset", "ultrafast", "-crf", "14", "-pix_fmt", "yuv420p", screen.path).redirectErrorStream(true).redirectOutput(recLog).start().also { procs.add(it) }
            var videoAt = 0L
            waitFor("the screen recorder", 10) {
                check(rec.isAlive) { "The screen recorder stopped: " + recLog.readText().takeLast(300) }
                Regex("start: (\\d+\\.\\d+)").find(recLog.readText())?.let { videoAt = (it.groupValues[1].toDouble() * 1000).toLong() }; videoAt > 0
            }
            val end = System.currentTimeMillis() + p.seconds * 1000L
            p.bot?.let { b -> c.send("Runtime.evaluate", JSONObject().put("expression", b.readText())) }
            if (p.beats != null) {
                if (p.song != null) c.eval("window.__cr.song&&__cr.song(${videoAt + p.beats[0]})")
                // BLUE PHONE EDIT: one step on every beat, going around again at the end of the list, or a tap somewhere safe.
                val loop = if (cut >= 0) lines.drop(cut + 1) else lines
                for ((k, b) in p.beats.withIndex()) {
                    val spot = if (loop.isNotEmpty()) null else c.eval(SPOT).optJSONObject("result")?.optJSONArray("value")
                    val late = System.currentTimeMillis() - videoAt - b
                    if (late > 60) continue
                    if (late < 0) Thread.sleep(-late)
                    if (System.currentTimeMillis() >= end) break
                    p.played.add(System.currentTimeMillis() - videoAt to k)
                    c.send("Runtime.evaluate", JSONObject().put("expression", "dispatchEvent(new CustomEvent('cliprig-beat',{detail:$k}))"))
                    if (loop.isNotEmpty()) step(loop[k % loop.size]) else if (spot != null) step("tap ${maxOf(1.01, spot.getDouble(0))} ${maxOf(1.01, spot.getDouble(1))}")
                }
            } else for (l in if (cut >= 0) lines.drop(cut + 1) else lines) { if (System.currentTimeMillis() >= end) break; step(l) }
            while (System.currentTimeMillis() < end) { check(br.isAlive) { "The browser closed while recording" }; Thread.sleep(100) }
            rec.outputStream.use { it.write('q'.code) }
            if (!rec.waitFor(20, TimeUnit.SECONDS)) error("The screen recorder would not stop")
            runCatching { c.eval("__cr.stop()"); soundEnd.get(10, TimeUnit.SECONDS) }
            sound.close()

            val out = File(Store.rawDir, "2026-11-25-blue-cliprig-v1-$id.mp4")
            val snd = File(dir, "sound.webm")
            if (soundAt > 0 && snd.length() > 0) {
                val lag = videoAt - soundAt // how long the sound ran before the picture
                val fix = if (lag >= 0) "atrim=start=${lag / 1000.0},asetpts=PTS-STARTPTS" else "adelay=${-lag}:all=1"
                Ff.run("-i", screen.path, "-i", snd.path, "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-af", "$fix,aresample=async=1,apad", "-c:a", "aac", "-b:a", "192k", "-shortest", out.path)
            } else Ff.run("-i", screen.path, "-c", "copy", out.path)
            val len = Ff.probe(out.path).durMs
            fun on(t: Long) = t - videoAt
            val s = Session(id, out.path, p.gameId, p.name, p.url, System.currentTimeMillis(), Store.clipLenSec,
                taps.toList().map(::on).filter { it in 0..len }, marks.toList().map(::on).filter { it in 0..len },
                events.toList().map { GameEvent(on(it.first), it.second) }.filter { it.ms in 0..len })
            Store.saveSession(s)
            return s
        } finally {
            cdp?.close()
            procs.reversed().forEach { q -> q.destroy(); if (!q.waitFor(3, TimeUnit.SECONDS)) q.destroyForcibly() }
            if (System.getenv("CLIPRIG_LOG") == null) dir.deleteRecursively()
        }
    }

    // The biggest thing on the page that reads like a start button.
    private const val START = "(()=>{const l=[...document.querySelectorAll('button,[role=button],[onclick],div,span')].filter(e=>{const t=(e.innerText||'').trim();const b=e.getBoundingClientRect();return t.length<28&&/^\\W*(tap to |click to |press )?(play|start|begin|go|new game|enter|demo|power on)\\b/i.test(t)&&b.width>0&&b.top>=0&&b.bottom<=innerHeight&&!e.closest('a[href]')}).sort((p,q)=>(q.tagName=='BUTTON')-(p.tagName=='BUTTON'));if(!l[0])return null;const b=l[0].getBoundingClientRect();return [b.x+b.width/2,b.y+b.height/2]})()"
    // A place to tap that is not a link, a text box, a menu or a way out of the app.
    private const val SPOT = "(()=>{for(let i=0;i<30;i++){const x=innerWidth*(.12+.76*Math.random()),y=innerHeight*(.2+.62*Math.random());const e=document.elementFromPoint(x,y);if(e&&!e.closest('a[href],input,textarea,select,nav,footer,iframe')&&!/menu|setting|close|quit|exit|reset|clear|share|full ?screen|stop|pause|play|dark|mic|buy|help/i.test((e.closest('button,[role=button]')||{}).innerText||''))return [x,y]}return null})()"

    private val KEYS = mapOf("ArrowLeft" to 37, "ArrowUp" to 38, "ArrowRight" to 39, "ArrowDown" to 40, "Enter" to 13, "Escape" to 27, "Space" to 32)

    private fun waitFor(what: String, sec: Int, ok: () -> Boolean) {
        val end = System.nanoTime() + sec * 1_000_000_000L
        while (System.nanoTime() < end) { if (ok()) return; Thread.sleep(50) }
        error("Waited too long for $what")
    }
}
