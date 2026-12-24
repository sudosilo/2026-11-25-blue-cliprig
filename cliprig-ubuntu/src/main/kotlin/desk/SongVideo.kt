@file:Suppress("PackageDirectoryMismatch")
package com.sudosilo.cliprig.desk

// BLUE PHONE EDIT: music videos. Finds every beat of a whole song, has your apps played on that beat
// while they are filmed, and cuts the footage together so each cut lands on a beat.

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.sudosilo.cliprig.Beat
import com.sudosilo.cliprig.GameProfile
import com.sudosilo.cliprig.R_BLUE
import com.sudosilo.cliprig.Store
import java.io.File
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Every beat of a song, start to end. */
class Grid(val beats: LongArray, val bar: BooleanArray, val loud: FloatArray, val durMs: Long, val found: Boolean) {
    val beatMs: Double get() = if (beats.size < 2) 500.0 else (beats.last() - beats.first()).toDouble() / (beats.size - 1)

    companion object {
        private const val BIN = 10
        private const val RATE = 12000
        private const val HOP = RATE / 1000 * BIN

        private fun fill(s: InputStream, b: ByteArray): Int { var n = 0; while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) break; n += r }; return n }

        fun of(song: String): Grid {
            val dur = Ff.probe(song).durMs
            val bins = (dur / BIN + 2).toInt()
            val all = FloatArray(bins); val low = FloatArray(bins)
            val p = Ff.read("-i", song, "-vn", "-ac", "1", "-ar", "$RATE", "-f", "s16le", "-")
            val buf = ByteArray(HOP * 2); var a = 0.0; var b = 0.0; var i = 0
            val k = 1 - exp(-2 * Math.PI * 150 / RATE)
            p.inputStream.buffered(1 shl 16).use { s ->
                while (i < bins) {
                    val n = fill(s, buf) / 2; if (n == 0) break
                    var e = 0.0; var l = 0.0
                    for (j in 0 until n) { val v = ((buf[j * 2].toInt() and 255) or (buf[j * 2 + 1].toInt() shl 8)) / 32768.0; a += k * (v - a); b += k * (a - b); e += v * v; l += b * b }
                    all[i] = sqrt(e / n).toFloat(); low[i] = sqrt(l / n).toFloat(); i++
                }
            }
            p.destroy()
            return track(all.copyOf(i), low.copyOf(i), i.toLong() * BIN)
        }

        private fun onsets(v: FloatArray) = FloatArray(v.size) { if (it < 2) 0f else maxOf(0f, ln(1f + 200f * v[it]) - ln(1f + 200f * v[it - 2])) }

        fun track(all: FloatArray, low: FloatArray, dur: Long): Grid {
            val n = all.size
            val oa = onsets(all); val ol = onsets(low)
            // How long a beat is, measured again every fifteen seconds so a mix can change speed.
            val step = 1500
            val per = DoubleArray(maxOf(1, n / step)) { w -> val f = w * step; Beat.fromLevels(all.copyOfRange(f, minOf(n, f + 3000)))?.beatMs?.div(BIN) ?: 0.0 }
            val good = per.filter { it > 0 }.sorted()
            val found = good.isNotEmpty()
            val mid = if (found) good[good.size / 2] else 50.0
            for (w in per.indices) {
                var x = if (per[w] > 0) per[w] else mid
                while (x > mid * 1.42) x /= 2; while (x < mid / 1.42) x *= 2
                // One odd reading inside a steady song is a misread, not a new speed.
                if (abs(x / mid - 1) > 0.04 && listOf(w - 1, w + 1).none { per.getOrElse(it) { 0.0 }.let { y -> y > 0 && abs(y / x - 1) < 0.02 } }) x = mid
                per[w] = x
            }
            val beats: List<Int> = if (!found) generateSequence(0) { it + 50 }.takeWhile { it < n }.toList() else {
                val on = FloatArray(n) { oa[it] + ol[it] }
                val sd = sqrt(on.sumOf { (it * it).toDouble() } / n).coerceAtLeast(1e-6)
                val s = DoubleArray(n); val from = IntArray(n) { -1 }
                for (i in 0 until n) {
                    val q = per[minOf(per.size - 1, i / step)]; var best = 0.0
                    for (lag in (q * 0.6).toInt()..(q * 1.6).toInt()) {
                        if (i - lag < 0) break
                        val d = ln(lag / q); val v = s[i - lag] - 300 * d * d
                        if (v > best) { best = v; from[i] = i - lag }
                    }
                    s[i] = best + on[i] / sd
                }
                var x = (maxOf(0, n - (mid * 1.5).toInt()) until n).maxByOrNull { s[it] } ?: 0
                val out = ArrayList<Int>(); while (x >= 0) { out.add(x); x = from[x] }
                out.reversed()
            }
            // The first beat of a bar is the one of every four where the low end hits hardest.
            fun near(v: FloatArray, i: Int) = (i - 2..i + 2).maxOf { v.getOrElse(it) { 0f } }
            val chunk = if (dur > 600_000) 128 else maxOf(1, beats.size)
            val bar = BooleanArray(beats.size)
            for (f in beats.indices step chunk) {
                val sum = DoubleArray(4)
                for (j in f until minOf(beats.size, f + chunk)) sum[j % 4] += near(ol, beats[j]) + 0.5 * near(oa, beats[j])
                val top = sum.indices.maxByOrNull { sum[it] }!!
                for (j in f until minOf(beats.size, f + chunk)) bar[j] = j % 4 == top
            }
            val raw = FloatArray(beats.size) { j -> val f = beats[j]; val t = beats.getOrElse(j + 1) { minOf(n, f + mid.toInt()) }; if (t > f) (f until t).map { all[it] }.average().toFloat() else 0f }
            val soft = FloatArray(raw.size) { j -> var t = 0f; var c = 0; for (m in j - 4..j + 8) raw.getOrNull(m)?.let { t += it; c++ }; t / c }
            val ref = soft.sortedArray().let { if (it.isEmpty()) 1f else it[(it.size * 0.95f).toInt().coerceAtMost(it.size - 1)] }.coerceAtLeast(1e-6f)
            return Grid(LongArray(beats.size) { beats[it].toLong() * BIN }, bar, FloatArray(soft.size) { (soft[it] / ref).coerceIn(0f, 1f) }, dur, found)
        }
    }
}

object SongVideo {
    const val FPS = 30

    data class Plan(val song: File, val from: List<String>, val plays: File?, val tall: Boolean, val filmSec: Int, val every: Int, val startMs: Long, val lenMs: Long,
                    val bars: Boolean, val names: Boolean, val taps: Boolean, val warmMs: Long, val out: File)

    /** Footage from one app or one video, with the places a shot can start, best first. */
    class Reel(val file: File, val name: String, val spots: List<Long>, val place: Map<Long, Int>, val wide: Boolean, val durMs: Long, val still: Boolean) {
        private val used = ArrayList<LongRange>()
        /** at is where in the bar the shot starts, so a downbeat in the footage lands on a downbeat in the song. */
        fun take(len: Long, at: Int): Long {
            val room = spots.filter { it + len <= durMs }.ifEmpty { return 0L }
            val fits = if (place.isEmpty()) room else room.filter { place[it] == at }.ifEmpty { room }
            fun free() = fits.firstOrNull { s -> used.none { s < it.last && it.first < s + len } }
            val s = free() ?: run { used.clear(); free()!! }
            used.add(s..s + len)
            return s
        }
    }

    class Shot(val f0: Int, val f1: Int, val beatMs: Double, val onBeat: Boolean, val hot: Boolean, val bar: Boolean, val at: Int = 0) { val frames get() = f1 - f0 }

    /** Loud parts cut twice as fast as normal, quiet parts half as fast. Frame numbers come off the song's own clock, so nothing drifts. */
    fun shots(g: Grid, startMs: Long, lenMs: Long, every: Int): List<Shot> {
        val end = startMs + lenMs
        fun fr(ms: Long) = ((ms - startMs) * FPS / 1000.0).roundToInt()
        val idx = g.beats.indices.filter { g.beats[it] >= startMs + 200 && g.beats[it] < end - 400 }
        val total = fr(end)
        if (idx.isEmpty()) return listOf(Shot(0, total, g.beatMs, false, false, true))
        val cuts = ArrayList<Int>(); var i = idx.firstOrNull { g.bar[it] } ?: idx.first()
        while (i <= idx.last()) {
            cuts.add(i)
            var n = if (every > 0) every else if (g.loud[i] > 0.82f) 2 else if (g.loud[i] > 0.5f) 4 else 8
            // A long shot never runs over the start of a louder part.
            if (every == 0 && n > 2) for (m in 1 until n) if (g.bar.getOrElse(i + m) { false } && g.loud.getOrElse(i + m) { 0f } > 0.82f) { n = m; break }
            i += n
        }
        val out = ArrayList<Shot>()
        out.add(Shot(0, fr(g.beats[cuts[0]]), g.beatMs, false, false, false))
        cuts.forEachIndexed { k, c ->
            val nx = cuts.getOrNull(k + 1)
            val ms = if (nx != null) (g.beats[nx] - g.beats[c]).toDouble() / (nx - c) else g.beatMs
            out.add(Shot(fr(g.beats[c]), nx?.let { fr(g.beats[it]) } ?: total, ms, g.found, g.loud[c] > 0.82f, g.bar[c], (0..3).firstOrNull { b -> g.bar.getOrElse(c - b) { false } } ?: 0))
        }
        return out.filter { it.frames > 0 }
    }

    /** How much the picture moves, four times a second. */
    private fun motion(f: File): FloatArray {
        val w = 36; val h = 64; val p = Ff.read("-i", f.path, "-an", "-vf", "fps=4,scale=$w:$h,format=gray", "-f", "rawvideo", "-")
        val out = ArrayList<Float>(); var prev: ByteArray? = null
        p.inputStream.buffered().use { s ->
            while (true) {
                val b = s.readNBytes(w * h); if (b.size < w * h) break
                out.add(prev?.let { q -> var d = 0L; for (i in b.indices) d += abs((b[i].toInt() and 255) - (q[i].toInt() and 255)); d.toFloat() / b.size } ?: 0f); prev = b
            }
        }
        p.waitFor()
        return out.toFloatArray()
    }

    private fun reel(f: File, name: String): Reel {
        val i = Ff.probe(f.path)
        check(i.width > 0) { "$f has no picture in it" }
        val m = motion(f)
        val beats = File(f.path + ".beats").takeIf { it.exists() }?.readLines()?.map { it.split(" ") }?.associate { it[0].toLong() to it[1].toInt() % 4 } ?: emptyMap()
        val at = beats.keys.filter { it < i.durMs - 600 }.ifEmpty { (0L until maxOf(1L, i.durMs - 600) step 500L).toList() }
        return Reel(f, name, at.sortedByDescending { t -> (1..6).sumOf { k -> minOf(12f, m.getOrElse((t / 250).toInt() + k) { 0f }).toDouble() } }, beats, i.shownW > i.shownH, i.durMs, (m.maxOrNull() ?: 0f) < 0.12f)
    }

    private val VIDEO = setOf("mp4", "mkv", "webm", "mov", "m4v")
    private fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private fun reels(p: Plan, g: Grid, assets: (String) -> ByteArray): List<Reel> {
        val out = ArrayList<Reel>()
        for (q in p.from) {
            val f = File(q)
            if (f.isDirectory) { f.listFiles()!!.filter { it.extension.lowercase() in VIDEO }.sorted().forEach { out.add(reel(it, "")) }; continue }
            if (f.exists() && f.extension.lowercase() in VIDEO) { out.add(reel(f.absoluteFile, Store.sessionForVideo(f.absolutePath)?.gameName ?: "")); continue }
            val link = "://" in q || f.exists()
            val game = Apps.find(q, link) ?: if (link) GameProfile(name = "", url = q) else error("There is no app or video called $q. Try cliprig games")
            println("Filming ${game.name.ifBlank { q }}")
            val url = if (link) q else game.url
            val steps = p.plays?.listFiles()?.firstOrNull { it.extension == "txt" && it.nameWithoutExtension.lowercase() in setOf(slug(game.name), slug(q)) }
            // The app hears the busiest part of the song, so its taps run at the song's own speed.
            val from = g.beats.indices.filter { g.beats[it] >= p.startMs }.let { l -> l.firstOrNull { g.bar[it] && g.loud[it] > 0.82f && g.beats[it] + p.filmSec * 1000L < g.durMs } ?: l.firstOrNull { g.bar[it] } ?: l.firstOrNull() } ?: 0
            val beats = if (!p.taps) null else LongArray(maxOf(1, (p.filmSec * 1000 / g.beatMs).toInt())) { k -> 500 + (if (from + k < g.beats.size) g.beats[from + k] - g.beats[from] else (k * g.beatMs).roundToLong()) }
            val hit = ArrayList<Pair<Long, Int>>()
            val moves = if (steps != null || !p.taps) null else SongVideo::class.java.getResource("/plays/${slug(game.name)}.txt")?.readText()?.lines()
            val heard = File(Store.workDir, "heard-${System.nanoTime()}.mp3")
            if (p.taps && g.beats.isNotEmpty()) Ff.run("-ss", Ff.sec(g.beats[from]), "-t", "${p.filmSec}", "-i", p.song.path, "-vn", "-ac", "1", "-ar", "44100", "-b:a", "96k", heard.path)
            val s = runCatching { Recorder.record(Recorder.Plan(url, game.id, game.name, p.filmSec, steps, null, p.warmMs, false, 2, beats, hit, heard.takeIf { it.exists() }, moves), assets) }.also { heard.delete() }
                .getOrElse { println("Left out ${game.name.ifBlank { q }}. ${it.message}"); null } ?: continue
            if (hit.isNotEmpty()) File(s.videoPath + ".beats").writeText(hit.joinToString("\n") { "${it.first} ${it.second}" })
            Store.markSessionDone(s.id)
            out.add(reel(File(s.videoPath), game.name))
        }
        val live = out.filter { !it.still }
        out.filter { it.still }.forEach { println("${it.name.ifBlank { it.file.name }} barely moved" + if (live.isNotEmpty()) ", so it is left out" else "") }
        return live.ifEmpty { out }.ifEmpty { error("There is no footage to cut") }
    }

    private fun label(name: String, f: File) {
        val t = Paint(1).apply { textSize = 34f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); color = R_BLUE }
        val w = (t.measureText(name) + 48).toInt()
        val b = Bitmap.createBitmap(w, 64, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val r = RectF(3f, 3f, w - 3f, 61f)
        c.drawRoundRect(r, 12f, 12f, Paint(1).apply { color = Color.WHITE })
        c.drawRoundRect(r, 12f, 12f, Paint(1).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 5f })
        c.drawText(name, 24f, 44f, t)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun make(p: Plan, assets: (String) -> ByteArray): File {
        // Every name is checked before anything is filmed.
        p.from.forEach { q -> check(File(q).exists() || "://" in q || Apps.find(q) != null) { "There is no app or video called $q. Try cliprig games" } }
        val g = Grid.of(p.song.path)
        val len = minOf(if (p.lenMs > 0) p.lenMs else Long.MAX_VALUE, g.durMs - p.startMs)
        check(len > 2000) { "The song ends before that start point" }
        println(if (g.found) "${p.song.name} runs at ${(60000 / g.beatMs).roundToInt()} beats a minute" else "${p.song.name} has no steady beat, so cuts land every half second step")
        val shots = shots(g, p.startMs, len, p.every)
        val all = reels(p, g, assets)
        val W = if (p.tall) 1080 else 1920; val H = if (p.tall) 1920 else 1080
        val dir = File(Store.workDir, "song-${System.nanoTime()}").apply { mkdirs() }
        try {
            val tags = HashMap<String, File>()
            if (p.names) all.map { it.name }.filter { it.isNotBlank() }.distinct().forEachIndexed { i, n -> tags[n] = File(dir, "tag$i.png").also { label(n, it) } }
            val parts = File(dir, "parts.txt"); val list = StringBuilder()
            var turn = 0; var said = -1
            shots.forEachIndexed { i, s ->
                val ms = s.frames * 1000L / FPS + 1
                val three = !p.tall && all.count { !it.wide } >= 3 && if (s.hot) i % 3 != 2 else i % 3 == 1
                val pool = if (three) all.filter { !it.wide } else all
                val use = List(if (three) 3 else 1) { pool[(turn + it) % pool.size] }; turn += use.size
                val args = ArrayList<String>(); val fc = StringBuilder()
                use.forEach { r -> args.addAll(listOf("-ss", Ff.sec(r.take(ms, s.at)), "-t", Ff.sec(ms + 200), "-i", r.file.path)) }
                fun cover(w: Int, h: Int) = "scale=$w:$h:force_original_aspect_ratio=increase:flags=bicubic,crop=$w:$h,setsar=1"
                val clean = "fps=$FPS,setpts=PTS-STARTPTS,tpad=stop_mode=clone:stop_duration=30"
                if (three) {
                    use.indices.forEach { k -> fc.append("[$k:v]$clean,${cover(W / 3, H)}[c$k];") }
                    fc.append("[c0][c1][c2]hstack=3[pic];")
                } else if (use[0].wide != p.tall) fc.append("[0:v]$clean,${cover(W, H)}[pic];")
                else fc.append("[0:v]$clean,split[a][b];[a]scale=${W / 8}:${H / 8}:force_original_aspect_ratio=increase,crop=${W / 8}:${H / 8},gblur=6,scale=$W:$H,setsar=1[bg];" +
                    "[b]scale=$W:$H:force_original_aspect_ratio=decrease:flags=bicubic,setsar=1[fg];[bg][fg]overlay=(W-w)/2:(H-h)/2[pic];")
                var last = "pic"
                if (s.onBeat) {
                    val z = "(1+${if (s.hot) 0.06 else 0.025}*exp(-9*mod(t\\,${s.beatMs / 1000})))"
                    fc.append("[pic]scale=w='2*trunc($W*$z/2)':h='2*trunc($H*$z/2)':eval=frame:flags=bilinear,crop=$W:$H")
                    if (s.hot && s.bar) fc.append(",eq=brightness='0.16*exp(-12*t)':eval=frame")
                    fc.append("[hit];"); last = "hit"
                }
                var n = use.size
                if (p.bars) {
                    args.addAll(listOf("-ss", Ff.sec(p.startMs + s.f0 * 1000L / FPS), "-t", Ff.sec(ms + 200), "-i", p.song.path))
                    fc.append("[$n:a]aresample=16000,aformat=channel_layouts=mono,volume=3,showfreqs=s=96x${H / 6}:rate=$FPS:mode=bar:ascale=cbrt:fscale=lin:win_size=256:averaging=2:colors=0x1E6BFF,scale=$W:${H / 6}:flags=neighbor,drawgrid=w=${W / 48}:h=0:t=6:c=black,format=rgba,colorkey=black:0.2:0,colorchannelmixer=aa=0.85,setpts=PTS-STARTPTS[eq];[$last][eq]overlay=0:H-h:eof_action=repeat[eqd];")
                    last = "eqd"; n++
                }
                use.forEachIndexed { k, r -> tags[r.name]?.let { t -> args.addAll(listOf("-i", t.path)); fc.append("[$last][$n:v]overlay=${k * W / 3 + 28}:28[t$k];"); last = "t$k"; n++ } }
                fc.append("[$last]format=yuv420p[v]")
                val seg = File(dir, "p$i.mp4")
                args.addAll(listOf("-filter_complex", fc.toString(), "-map", "[v]", "-an", "-frames:v", "${s.frames}", "-r", "$FPS", "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-video_track_timescale", "15360", seg.path))
                Ff.run(*args.toTypedArray())
                list.append("file '${seg.path}'\n")
                val pct = (i + 1) * 100 / shots.size / 10 * 10; if (pct != said) { said = pct; println("$pct percent") }
            }
            parts.writeText(list.toString())
            p.out.mkdirs()
            val base = "cliprig-song-${slug(p.song.nameWithoutExtension).ifBlank { "song" }}-${if (p.tall) "tall" else "wide"}"
            val out = generateSequence(1) { it + 1 }.map { File(p.out, "$base-v$it.mp4") }.first { !it.exists() }
            val whole = p.startMs == 0L && len >= g.durMs - 50
            val a = mutableListOf("-f", "concat", "-safe", "0", "-i", parts.path, "-ss", Ff.sec(p.startMs), "-t", Ff.sec(len), "-i", p.song.path, "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-c:a", "aac", "-b:a", "256k")
            if (!whole) a.addAll(listOf("-af", "afade=t=out:st=${Ff.sec(maxOf(0, len - 900))}:d=0.9"))
            a.addAll(listOf("-movflags", "+faststart", out.path))
            Ff.run(*a.toTypedArray())
            println("${shots.size} shots from ${all.size} sources")
            return out
        } finally { if (System.getenv("CLIPRIG_LOG") == null) dir.deleteRecursively() }
    }
}
