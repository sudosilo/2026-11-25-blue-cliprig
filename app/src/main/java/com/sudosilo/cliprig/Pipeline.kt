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
                    runCatching { job() }.onFailure {
                        post(Status(true, "Something broke making that clip, moving on", 1f))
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

    // R_BLUE PHONE EDIT: recordings whose clips never got cut, because the app was closed or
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
        val ranges = clip.segs()
        val theme = ThemeBook.byId(themeId)
        val out = File(Store.workDir, "2026-11-25-blue-cliprig-v1-work-${clip.id}.mp4")
        val name = g?.name ?: clip.gameName
        ClipEditor.render(
            ctx, EditSpec(src, ranges, clip.rapid, caption, hypes(theme, ranges.size), name,
                cardText(name, clip.store, promo(g, g?.url ?: ""), g?.endText ?: ""), music, themeId, Store.introOn,
                tagline(g), popups(g), accentFor(name)), out
        )
        val newUri = ClipEditor.publish(ctx, out, clip.gameName) ?: return@enqueue
        runCatching { ctx.contentResolver.delete(Uri.parse(clip.uri), null, null) }
        Store.replaceClip(clip.copy(uri = newUri.toString(), caption = caption, theme = themeId, music = music?.toString() ?: ""))
        withContext(Dispatchers.Main) { onClipAdded?.invoke() }
        post(Status(true, "Done", 1f))
    }

    private fun fastSeg(dur: Long, outMs: Long): Seg {
        val start = minOf(1500L, dur / 20)
        val len = dur - start
        val speed = (len.toFloat() / outMs).coerceIn(1.5f, 16f)
        return Seg(start, minOf(dur, start + (outMs * speed).toLong()), speed)
    }

    // R_BLUE PHONE EDIT: each cut gets its own line. Theme shouts, the game's pop up lines and
    // captions all go in the bank so a long montage keeps saying new things.
    private fun hypes(theme: Theme, n: Int, g: GameProfile? = null): List<String> {
        val extra = (g?.popups ?: emptyList()) + (g?.captions ?: emptyList())
        val own = Store.punchlines
        val ordered = Store.shoutMode == "In order" && own.isNotEmpty()
        val bank = if (ordered) own
            else ((if (own.isNotEmpty()) own else theme.hype) + extra).filter { it.isNotBlank() }.distinct().shuffled().ifEmpty { listOf("Watch this") }
        // R_BLUE PHONE EDIT: Shouts per ad picks how many cuts get a shout, spread evenly through the ad.
        val want = Store.shoutCount
        if (want <= 0 || want >= n) return (0 until n).map { bank[it % bank.size] }
        val slots = (0 until want).map { ((it + 0.5) * n / want).toInt().coerceIn(0, n - 1) }.toSet()
        var k = 0
        return (0 until n).map { if (it in slots) bank[(k++) % bank.size] else "" }
    }

    // Cuts for an ad montage: the best moments first, then evenly spaced moments to fill.
    private fun montageCuts(dur: Long, audio: FloatArray, visual: FloatArray, session: Session?): List<Seg> {
        val cutMs = Store.cutSec * 1000L
        val count = maxOf(2, (Store.adSec / Store.cutSec.coerceAtLeast(1)))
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
        return out.sortedBy { it.from }.take(count)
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

    private fun popups(g: GameProfile?): List<String> =
        (g?.popups?.takeIf { it.isNotEmpty() } ?: Store.defaultPopups).shuffled()

    // R_BLUE PHONE EDIT: ad kit games close on a store card that names every other store.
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
        val music: Uri? = if (clip.music.isNotBlank()) Uri.parse(clip.music) else if (Store.musicMode == "Off") null else pickMusic(ctx)
        var made = 0
        leads.forEachIndexed { i, lead ->
            post(Status(true, "Making the $lead version, ${i + 1} of ${leads.size}", (i + 0.2f) / leads.size))
            val out = File(Store.workDir, "2026-11-25-blue-cliprig-v1-store-$i.mp4")
            ClipEditor.render(
                ctx, EditSpec(src, ranges, clip.rapid, clip.caption, hypes(theme, ranges.size), kit.name,
                    AdKit.endText(kit, lead), music, themeId, Store.introOn,
                    g?.tagline?.ifBlank { null } ?: kit.tagline,
                    (g?.popups?.takeIf { it.isNotEmpty() } ?: kit.popups).shuffled(), kit.accent()), out
            )
            val pub = ClipEditor.publish(ctx, out, kit.name + " " + lead)
            if (pub != null) {
                made++
                Store.addClip(
                    ClipRecord(
                        UUID.randomUUID().toString().take(12), pub.toString(), kit.name, clip.caption, clip.source,
                        clip.startMs, clip.endMs, clip.gameId, System.currentTimeMillis(), clip.segments, clip.rapid,
                        themeId, music?.toString() ?: "", lead
                    )
                )
                withContext(Dispatchers.Main) { onClipAdded?.invoke() }
            }
        }
        post(Status(true, "Done, $made store versions in the Library", 1f))
    }

    private fun endText(url: String, custom: String): String {
        if (custom.isNotBlank()) return custom
        val clean = url.removePrefix("https://").removePrefix("http://").trimEnd('/')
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
        val sp = Store.speed
        val wantHighlights = style == "Highlights" || style == "Highlights and rapid fire" || style == "Everything"
        val wantRapid = style == "Rapid fire" || style == "Highlights and rapid fire" || style == "Everything"
        val wantFast = style == "Fast forward" || style == "Everything"
        if (wantHighlights) {
            val srcLen = (clipLenSec * 1000L * sp).toLong()
            // BLUE PHONE EDIT: every star you tap gets its own clip, on top of the clips per session setting.
            val want = maxOf(Store.clipCount, session?.marks?.size ?: 0)
            val picked = Analyzer.pick(dur, audio, visual, session, srcLen, want)
            picked.forEach { jobs.add(listOf(Seg(it.startMs, it.endMs, if (it.endMs - it.startMs < srcLen) 1f else sp)) to false) }
            if (picked.size < want && !wantFast) jobs.add(listOf(fastSeg(dur, clipLenSec * 1000L)) to false)
        }
        if (wantRapid) {
            val cuts = montageCuts(dur, audio, visual, session).toMutableList()
            if (false) {
                val fill = mutableListOf<Seg>()
                var k = 0
                while (cuts.size + fill.size < 5) {
                    val base = cuts.getOrNull(k % maxOf(1, cuts.size))
                    val speed = if (k < cuts.size) 2f else 3f + k
                    val want = (3000 * speed).toLong()
                    val center = base?.let { (it.from + it.to) / 2 } ?: dur / 2
                    var s0 = maxOf(0L, center - want / 2)
                    val e0 = minOf(dur, s0 + want)
                    s0 = maxOf(0L, e0 - want)
                    val actual = maxOf(1.1f, (e0 - s0) / 3000f)
                    fill.add(Seg(s0, e0, actual))
                    k++
                }
                cuts.addAll(fill)
            }
            if (cuts.isNotEmpty()) jobs.add(cuts to true)
        }
        if (wantFast) jobs.add(listOf(fastSeg(dur, clipLenSec * 1000L)) to false)
        var made = 0
        // R_BLUE PHONE EDIT: clips of 5 seconds or less skip the intro and end card so the action fills them.
        val short = clipLenSec <= 5
        jobs.forEachIndexed { i, (ranges, rapid) ->
            post(Status(true, if (rapid) "Cutting the ad montage" else "Cutting clip ${i + 1} of ${jobs.size}", 0.5f + 0.5f * i / jobs.size))
            val theme = ThemeBook.pick(Store.theme)
            val caption = pickCaption(gameId)
            val music = pickMusic(ctx)
            val out = File(Store.workDir, "2026-11-25-blue-cliprig-v1-work-$i.mp4")
            ClipEditor.render(
                ctx, EditSpec(uri, ranges, rapid, caption, hypes(theme, ranges.size, g), title,
                    if (short && !rapid) "" else cardText(title, "", promo(g, if (url == "camera") "" else url), g?.endText ?: ""), music, theme.id, Store.introOn && !(short && !rapid),
                    tagline(g), popups(g), accentFor(title)), out
            )
            val pub = ClipEditor.publish(ctx, out, title)
            if (pub != null) {
                made++
                Store.addClip(
                    ClipRecord(
                        UUID.randomUUID().toString().take(12), pub.toString(), title,
                        caption, uri.toString(), ranges.first().from, ranges.last().to, gameId,
                        System.currentTimeMillis(), ClipRecord.encode(ranges), rapid, theme.id, music?.toString() ?: ""
                    )
                )
                withContext(Dispatchers.Main) { onClipAdded?.invoke() }
            }
        }
        post(Status(true, "Done, $made clips in the Library", 1f))
    }
}
