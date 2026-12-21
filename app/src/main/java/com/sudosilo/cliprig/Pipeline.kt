package com.sudosilo.cliprig

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@UnstableApi
object Pipeline {
    data class Status(val running: Boolean, val text: String, val progress: Float)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = ArrayDeque<suspend () -> Unit>()
    private var busy = false

    @Volatile var status = Status(false, "", 0f)
        private set
    var listener: ((Status) -> Unit)? = null
    var onClipAdded: (() -> Unit)? = null

    private var appCtx: Context? = null
    private val queuedSessions = mutableSetOf<String>()

    private fun post(s: Status) {
        status = s
        appCtx?.let { WorkService.update(it, s.text, s.progress) }
        scope.launch(Dispatchers.Main) { listener?.invoke(s) }
    }

    private fun enqueue(ctx: Context, job: suspend () -> Unit) {
        synchronized(queue) { queue.addLast(job) }
        drain(ctx.applicationContext)
    }

    private fun drain(ctx: Context) {
        synchronized(queue) { if (busy) return; busy = true }
        appCtx = ctx
        WorkService.start(ctx)
        scope.launch {
            val pm = ctx.getSystemService(PowerManager::class.java)
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cliprig:pipeline")
            wl.acquire(60 * 60 * 1000L)
            try {
                while (true) {
                    val job = synchronized(queue) { queue.removeFirstOrNull() } ?: break
                    // BLUE PHONE EDIT: say what stopped a job, and keep it on the Library screen.
                    runCatching { job() }.onFailure {
                        Store.problem = "That job stopped because ${reason(it)}."
                        post(Status(true, Store.problem, 1f))
                    }
                }
            } finally {
                synchronized(queue) { busy = false }
                runCatching { wl.release() }
                WorkService.stop(ctx)
                post(Status(false, "", 0f))
            }
        }
    }

    private fun reason(e: Throwable): String {
        val free = runCatching { Store.workDir.usableSpace }.getOrDefault(Long.MAX_VALUE)
        if (free < 300_000_000L || e.toString().contains("ENOSPC")) return "the phone is out of storage"
        val code = (e as? androidx.media3.transformer.ExportException)?.errorCode ?: return e.message ?: "of ${e.javaClass.simpleName}"
        return when (code) {
            in 2000..2999 -> "a file it needed would not open"
            in 3000..3999 -> "the phone could not read part of the recording"
            in 4000..4999 -> "the phone's video maker refused the job"
            in 5000..5999 -> "the look could not be drawn"
            in 6000..6999 -> "the sound could not be mixed"
            in 7000..7999 -> "the finished file could not be written"
            else -> "of video error $code"
        }
    }

    private fun opens(ctx: Context, u: Uri): Boolean =
        runCatching { ctx.contentResolver.openInputStream(u)?.use { it.read() >= 0 } ?: false }.getOrDefault(false)

    // BLUE PHONE EDIT: a missing song no longer kills the clip, and a one time hiccup gets a second go.
    private suspend fun renderSafe(ctx: Context, spec: EditSpec, out: File, text: String, from: Float, span: Float): Uri? {
        val s = if (spec.music != null && !opens(ctx, spec.music)) {
            Store.problem = "A song in your music list would not open, so a clip was made without it."
            spec.copy(music = null)
        } else spec
        val tick = { p: Float -> post(Status(true, text, from + span * p)) }
        try {
            ClipEditor.render(ctx, s, out, tick)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("cliprig", "render failed, trying once more", e)
            out.delete()
            kotlinx.coroutines.delay(800)
            ClipEditor.render(ctx, s, out, tick)
        }
        return s.music
    }

    private fun pickCaption(gameId: String, avoid: String = ""): String {
        val g = Store.game(gameId)
        val bank = (g?.captions?.takeIf { it.isNotEmpty() } ?: Store.defaultCaptions).filter { it != avoid }
        return bank.randomOrNull() ?: avoid
    }

    private fun pickMusic(ctx: Context): Uri? {
        when (Store.musicMode) {
            "Off" -> return null
            "Queue" -> {
                val q = Store.musicQueue
                if (q.isNotEmpty()) {
                    val i = Store.queueIndex % q.size
                    Store.queueIndex = i + 1
                    return Uri.parse(q[i])
                }
            }
        }
        return ClipEditor.musicTracks(ctx).randomOrNull()
    }

    fun newMusic(ctx: Context, clip: ClipRecord) = rerender(ctx, clip, clip.theme, false, true)

    fun fromSession(ctx: Context, session: Session) {
        synchronized(queuedSessions) { queuedSessions.add(session.id) }
        enqueue(ctx) {
            Store.markSessionTry(session.id)
            val uri = Uri.fromFile(File(session.videoPath))
            makeClips(ctx, uri, session.gameId, session.gameName, session.url, session, session.clipLenSec)
            if (session.url == "camera") Store.markInboxDone(uri.toString())
            Store.markSessionDone(session.id)
        }
    }

    // BLUE PHONE EDIT: recordings whose clips never got cut, because the app was closed or
    // killed, get picked up again the next time the app opens.
    fun resumePending(ctx: Context) {
        if (RecordService.instance != null) return
        scope.launch(Dispatchers.IO) {
            val todo = Store.pendingSessions().filter { s -> synchronized(queuedSessions) { s.id !in queuedSessions } }
            if (todo.isEmpty()) return@launch
            post(Status(true, "Picking up ${todo.size} unfinished recording${if (todo.size == 1) "" else "s"}", 0f))
            withContext(Dispatchers.Main) { todo.forEach { fromSession(ctx.applicationContext, it) } }
        }
    }

    fun fromUri(ctx: Context, uri: Uri, gameId: String, copyFirst: Boolean) = enqueue(ctx) {
        var src = uri
        if (copyFirst) {
            post(Status(true, "Copying the recording", 0f))
            val f = File(Store.rawDir, "2026-11-25-blue-cliprig-v1-shared-${UUID.randomUUID().toString().take(8)}.mp4")
            ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
            src = Uri.fromFile(f)
        }
        val g = Store.game(gameId)
        makeClips(ctx, src, gameId, g?.name ?: "", g?.url ?: "", null, Store.clipLenSec)
        Store.markInboxDone(uri.toString())
    }

    // BLUE PHONE EDIT: cut the same recording again with whatever is picked on the Record screen now.
    fun recut(ctx: Context, clip: ClipRecord) = enqueue(ctx) {
        val src = Uri.parse(clip.source)
        val path = src.path ?: ""
        if (src.scheme == "file" && !File(path).exists()) { post(Status(true, "The raw recording for that clip was cleaned up", 1f)); return@enqueue }
        val g = Store.game(clip.gameId)
        makeClips(ctx, src, clip.gameId, g?.name ?: clip.gameName, g?.url ?: "", Store.sessionForVideo(path), Store.clipLenSec)
    }

    fun regenerate(ctx: Context, clip: ClipRecord) = rerender(ctx, clip, clip.theme, true)

    fun restyle(ctx: Context, clip: ClipRecord) = rerender(ctx, clip, ThemeBook.pick(Store.theme).id, false)

    private fun rerender(ctx: Context, clip: ClipRecord, themeId: String, newCaption: Boolean, swapMusic: Boolean = false) = enqueue(ctx) {
        post(Status(true, when {
            swapMusic -> "Swapping in the next song"
            newCaption -> "Making a new caption version"
            else -> "Restyling with ${ThemeBook.byId(themeId).label}"
        }, 0.2f))
        val music: Uri? = when {
            swapMusic -> pickMusic(ctx)
            clip.mode == "demo" -> null
            clip.music.isNotBlank() -> Uri.parse(clip.music)
            Store.musicMode == "Off" -> null
            else -> pickMusic(ctx)
        }
        val src = Uri.parse(clip.source)
        if (src.scheme == "file" && !File(src.path ?: "").exists()) {
            post(Status(true, "The raw recording for that clip was cleaned up", 1f))
            return@enqueue
        }
        val g = Store.game(clip.gameId)
        val caption = if (newCaption) pickCaption(clip.gameId, clip.caption) else clip.caption
        val demo = clip.mode == "demo" && music == null
        // A new song means new beat lengths, so an ad montage gets its cuts resized to match.
        val ranges = if (swapMusic && clip.rapid && music != null && Store.beatCuts) {
            val len = Beat.fit(Store.cutSec * 1000L, Beat.find(ctx, music, Store.musicStartSec * 1000L))
            val end = Analyzer.durationMs(ctx, src)
            clip.segs().map { val to = minOf(end, it.from + len); Seg(maxOf(0L, to - len), to, it.speed) }
        } else clip.segs()
        val theme = ThemeBook.byId(themeId)
        val out = File(Store.workDir, "2026-11-25-blue-cliprig-v1-work-${clip.id}.mp4")
        val name = g?.name ?: clip.gameName
        val used = renderSafe(
            ctx, EditSpec(src, ranges, clip.rapid, caption, hypes(theme, ranges.size, g), name,
                cardText(name, clip.store, promo(g, g?.url ?: ""), g?.endText ?: ""), music, themeId, Store.introOn,
                tagline(g), if (demo) callouts(g) else popups(g), accentFor(name), demo), out, status.text, 0.2f, 0.75f
        )
        val newUri = ClipEditor.publish(ctx, out, clip.gameName) ?: return@enqueue
        runCatching { ctx.contentResolver.delete(Uri.parse(clip.uri), null, null) }
        Store.replaceClip(clip.copy(uri = newUri.toString(), caption = caption, theme = themeId, music = used?.toString() ?: "",
            segments = ClipRecord.encode(ranges), mode = if (demo) "demo" else ""))
        withContext(Dispatchers.Main) { onClipAdded?.invoke() }
        post(Status(true, "Done", 1f))
    }

    private fun fastSeg(dur: Long, outMs: Long): Seg {
        val start = minOf(1500L, dur / 20)
        val len = dur - start
        val speed = (len.toFloat() / outMs).coerceIn(1.5f, 16f)
        return Seg(start, minOf(dur, start + (outMs * speed).toLong()), speed)
    }

    // BLUE PHONE EDIT: each cut gets its own line. Theme shouts, the game's pop up lines and
    // captions all go in the bank so a long montage keeps saying new things.
    private fun hypes(theme: Theme, n: Int, g: GameProfile? = null): List<String> {
        // A shout has to be short enough to read in half a second. Longer lines stay as pop ups.
        val extra = ((g?.popups ?: emptyList()) + (g?.captions ?: emptyList())).filter { it.length <= 26 }
        val own = Store.punchlines
        val ordered = Store.shoutMode == "In order" && own.isNotEmpty()
        val bank = if (ordered) own
            else ((if (own.isNotEmpty()) own else theme.hype) + extra).filter { it.isNotBlank() }.distinct().shuffled().ifEmpty { listOf("Watch this") }
        // BLUE PHONE EDIT: Shouts per ad picks how many cuts get a shout, spread evenly through the ad.
        val want = Store.shoutCount
        if (want <= 0 || want >= n) return (0 until n).map { bank[it % bank.size] }
        val slots = (0 until want).map { ((it + 0.5) * n / want).toInt().coerceIn(0, n - 1) }.toSet()
        var k = 0
        return (0 until n).map { if (it in slots) bank[(k++) % bank.size] else "" }
    }

    // Cuts for an ad montage: the best moments first, then evenly spaced moments to fill.
    private fun montageCuts(dur: Long, audio: FloatArray, visual: FloatArray, session: Session?, cutMs: Long): List<Seg> {
        val count = maxOf(2, kotlin.math.round(Store.adSec * 1000f / cutMs).toInt())
        val picked = if (dur > cutMs + 1000) Analyzer.pick(dur, audio, visual, session, cutMs, count).map { Seg(it.startMs, it.endMs) } else emptyList()
        val out = picked.toMutableList()
        val need = count - out.size
        if (need > 0) {
            val room = maxOf(1L, dur - cutMs)
            val fill = mutableListOf<Seg>()
            var k = 0
            var tries = 0
            while (fill.size < need && tries < need * 6) {
                val s = (room * (k + 0.5) / (need * 2)).toLong().coerceIn(0L, room)
                val seg = Seg(s, minOf(dur, s + cutMs))
                val clash = dur > cutMs * count && (out + fill).any { it.from < seg.to && seg.from < it.to }
                if (!clash) fill.add(seg)
                k++; tries++
                if (k >= need * 2) k = 0
            }
            while (fill.size < need) {
                val s = (room * fill.size / maxOf(1, need)).coerceIn(0L, room)
                fill.add(Seg(s, minOf(dur, s + cutMs)))
            }
            out.addAll(fill)
        }
        // BLUE PHONE EDIT: open on a strong moment. People decide in the first second.
        val cuts = out.sortedBy { it.from }.take(count).toMutableList()
        val strong = Analyzer.pick(dur, audio, visual, session, cutMs, 1).firstOrNull()?.startMs
        val hook = cuts.indexOfFirst { it.from == strong }
        if (hook > 0) cuts.add(0, cuts.removeAt(hook))
        return cuts
    }

    private fun promo(g: GameProfile?, playUrl: String): String =
        g?.promoUrl?.ifBlank { null } ?: Store.defaultPromo.ifBlank { null }
            ?: if (isLocal(playUrl)) (g?.url ?: "") else playUrl

    // BLUE PHONE EDIT: a copy played from this phone never shows its local address on a clip.
    fun isLocal(u: String): Boolean {
        val h = u.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':').lowercase()
        return h == "localhost" || h == "127.0.0.1"
    }

    private fun tagline(g: GameProfile?): String = g?.tagline?.ifBlank { null } ?: Store.defaultTagline

    // BLUE PHONE EDIT: demo call outs stay in the order they were written, so they tell a story.
    private fun callouts(g: GameProfile?): List<String> =
        g?.popups?.takeIf { it.isNotEmpty() } ?: Store.defaultPopups

    private fun popups(g: GameProfile?): List<String> =
        (g?.popups?.takeIf { it.isNotEmpty() } ?: Store.defaultPopups).shuffled()

    // BLUE PHONE EDIT: ad kit games close on a store card that names every other store.
    private fun accentFor(name: String): Int = AdKit.forName(name)?.accent() ?: R_BLUE

    private fun cardText(name: String, store: String, url: String, custom: String): String {
        val kit = AdKit.forName(name)
        if (kit != null && store.isNotBlank()) return AdKit.endText(kit, store)
        if (custom.isNotBlank()) return custom
        if (kit != null && Store.kitCards) return AdKit.endText(kit, Store.kitLead)
        return endText(url, "")
    }

    // One copy of a clip per store, each leading with that store. The original clip stays.
    fun storeVersions(ctx: Context, clip: ClipRecord) = enqueue(ctx) {
        val kit = AdKit.forName(clip.gameName)
        if (kit == null) { post(Status(true, "That game is not in the ad kit", 1f)); return@enqueue }
        val src = Uri.parse(clip.source)
        if (src.scheme == "file" && !File(src.path ?: "").exists()) {
            post(Status(true, "The raw recording for that clip was cleaned up", 1f))
            return@enqueue
        }
        val leads = kit.stores()
        val g = Store.game(clip.gameId)
        val ranges = clip.segs()
        val themeId = ThemeBook.byId(Store.kitTheme).id
        val theme = ThemeBook.byId(themeId)
        val music: Uri? = if (clip.music.isNotBlank()) Uri.parse(clip.music) else if (Store.musicMode == "Off" || clip.mode == "demo") null else pickMusic(ctx)
        var made = 0
        leads.forEachIndexed { i, lead ->
            post(Status(true, "Making the $lead version, ${i + 1} of ${leads.size}", (i + 0.2f) / leads.size))
            val out = File(Store.workDir, "2026-11-25-blue-cliprig-v1-store-$i.mp4")
            val used = renderSafe(
                ctx, EditSpec(src, ranges, clip.rapid, clip.caption, hypes(theme, ranges.size, g), kit.name,
                    AdKit.endText(kit, lead), music, themeId, Store.introOn,
                    g?.tagline?.ifBlank { null } ?: kit.tagline,
                    (g?.popups?.takeIf { it.isNotEmpty() } ?: kit.popups).shuffled(), kit.accent()), out, status.text, i.toFloat() / leads.size, 0.95f / leads.size
            )
            val pub = ClipEditor.publish(ctx, out, kit.name + " " + lead)
            if (pub != null) {
                made++
                Store.addClip(
                    ClipRecord(
                        UUID.randomUUID().toString().take(12), pub.toString(), kit.name, clip.caption, clip.source,
                        clip.startMs, clip.endMs, clip.gameId, System.currentTimeMillis(), clip.segments, clip.rapid,
                        themeId, used?.toString() ?: "", lead, if (used == null) clip.mode else ""
                    )
                )
                withContext(Dispatchers.Main) { onClipAdded?.invoke() }
            }
        }
        post(Status(true, "Done, $made store versions in the Library", 1f))
    }

    private fun endText(url: String, custom: String): String {
        if (custom.isNotBlank()) return custom
        // BLUE PHONE EDIT: long links lose the file name at the end and break onto two lines, so they can be read.
        var clean = url.removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (clean.contains('/') && clean.endsWith(".html")) clean = clean.substringBeforeLast('/')
        if (clean.length > 32) clean = clean.replaceFirst("/", "/\n")
        return if (clean.isBlank()) "" else "play it at\n$clean"
    }

    private suspend fun makeClips(
        ctx: Context, uri: Uri, gameId: String, gameName: String, url: String,
        session: Session?, clipLenSec: Int
    ) {
        post(Status(true, "Reading the recording", 0.02f))
        val dur = Analyzer.durationMs(ctx, uri)
        if (dur <= 0) { post(Status(true, "That recording could not be read", 1f)); return }
        val bins = ((dur + Analyzer.BIN_MS - 1) / Analyzer.BIN_MS).toInt()
        post(Status(true, "Listening for loud moments", 0.05f))
        val audio = Analyzer.audioLevels(ctx, uri, bins)
        post(Status(true, "Watching for big moments", 0.15f))
        val visual = Analyzer.visualChange(ctx, uri, bins) { p ->
            post(Status(true, "Watching for big moments", 0.15f + p * 0.35f))
        }
        val g = Store.game(gameId)
        val title = (g?.name ?: gameName).ifBlank { "Game" }
        val style = Store.clipStyle
        val jobs = mutableListOf<Pair<List<Seg>, Boolean>>()
        // BLUE PHONE EDIT: an app demo is one smooth take with the app's own sound.
        val wantDemo = style == "Demo" || style == "Everything"
        if (wantDemo) {
            val w = Analyzer.bestStretch(dur, audio, visual, session, Store.demoSec * 1000L)
            jobs.add(listOf(Seg(w.startMs, w.endMs)) to false)
        }
        val sp = Store.speed
        val wantHighlights = style == "Highlights" || style == "Highlights and rapid fire" || style == "Everything"
        val wantRapid = style == "Rapid fire" || style == "Highlights and rapid fire" || style == "Everything"
        val wantFast = style == "Fast forward" || style == "Everything"
        var adMusic: Uri? = null
        if (wantHighlights) {
            val srcLen = (clipLenSec * 1000L * sp).toLong()
            // BLUE PHONE EDIT: every star you tap gets its own clip, on top of the clips per session setting.
            val want = maxOf(Store.clipCount, session?.marks?.size ?: 0)
            val picked = Analyzer.pick(dur, audio, visual, session, srcLen, want)
            picked.forEach { jobs.add(listOf(Seg(it.startMs, it.endMs, if (it.endMs - it.startMs < srcLen) 1f else sp)) to false) }
            if (picked.size < want && !wantFast) jobs.add(listOf(fastSeg(dur, clipLenSec * 1000L)) to false)
        }
        if (wantRapid) {
            // The song is picked first so the cuts can match its beat.
            adMusic = pickMusic(ctx)
            val beat = adMusic?.takeIf { Store.beatCuts }?.let { Beat.find(ctx, it, Store.musicStartSec * 1000L) }
            val cuts = montageCuts(dur, audio, visual, session, Beat.fit(Store.cutSec * 1000L, beat))
            if (cuts.isNotEmpty()) jobs.add(cuts to true)
        }
        if (wantFast) jobs.add(listOf(fastSeg(dur, clipLenSec * 1000L)) to false)
        var made = 0
        var lost = 0
        var why = ""
        // BLUE PHONE EDIT: clips of 5 seconds or less skip the intro and end card so the action fills them.
        val short = clipLenSec <= 5
        jobs.forEachIndexed { i, (ranges, rapid) ->
            val demo = wantDemo && i == 0
            val text = if (demo) "Making the app demo" else if (rapid) "Cutting the ad montage" else "Cutting clip ${i + 1} of ${jobs.size}"
            val from = 0.5f + 0.5f * i / jobs.size
            post(Status(true, text, from))
            val brief = short && !rapid && !demo
            val theme = ThemeBook.pick(if (demo && Store.demoTheme.isNotBlank()) Store.demoTheme else Store.theme)
            val caption = if (demo) tagline(g).ifBlank { pickCaption(gameId) } else pickCaption(gameId)
            val music = if (demo) null else if (rapid) adMusic else pickMusic(ctx)
            val out = File(Store.workDir, "2026-11-25-blue-cliprig-v1-work-$i.mp4")
            // BLUE PHONE EDIT: one clip that will not finish no longer takes the rest down with it.
            try {
                val used = renderSafe(
                    ctx, EditSpec(uri, ranges, rapid, caption, hypes(theme, ranges.size, g), title,
                        if (brief) "" else cardText(title, "", promo(g, if (url == "camera") "" else url), g?.endText ?: ""), music, theme.id, Store.introOn && !brief,
                        tagline(g), if (demo) callouts(g) else popups(g), accentFor(title), demo), out, text, from, 0.48f / jobs.size
                )
                val pub = ClipEditor.publish(ctx, out, title) ?: throw java.io.IOException("the gallery would not take the file")
                made++
                Store.addClip(
                    ClipRecord(
                        UUID.randomUUID().toString().take(12), pub.toString(), title,
                        caption, uri.toString(), ranges.first().from, ranges.last().to, gameId,
                        System.currentTimeMillis(), ClipRecord.encode(ranges), rapid, theme.id, used?.toString() ?: "",
                        "", if (demo) "demo" else ""
                    )
                )
                withContext(Dispatchers.Main) { onClipAdded?.invoke() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("cliprig", "clip $i did not finish", e)
                lost++; why = reason(e); out.delete()
            }
        }
        if (made == 0 && lost > 0) throw IllegalStateException("no clip finished. The reason was that $why")
        if (lost > 0) Store.problem = "$lost of ${jobs.size} clips did not finish because $why. Open a clip from this game and tap Cut again to make more."
        post(Status(true, "Done, $made clip${if (made == 1) "" else "s"} in the Library", 1f))
    }
}
