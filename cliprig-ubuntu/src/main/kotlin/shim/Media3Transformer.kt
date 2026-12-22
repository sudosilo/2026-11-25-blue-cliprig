@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package androidx.media3.transformer

// BLUE PHONE EDIT: Android's video maker, rebuilt on ffmpeg and Skia. It takes the same edit plan
// the phone app writes and turns it into the finished clip.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import com.google.common.collect.ImmutableList
import com.sudosilo.cliprig.desk.Ff
import java.io.File
import kotlin.concurrent.thread

class Effects(val audio: ImmutableList<AudioProcessor>, val video: ImmutableList<Effect>)

class EditedMediaItem private constructor(val item: MediaItem, val effects: Effects, val soundOnly: Boolean) {
    class Builder(private val m: MediaItem) {
        private var e = Effects(ImmutableList.of(), ImmutableList.of()); private var s = false
        fun setEffects(x: Effects) = apply { e = x }
        fun setRemoveVideo(x: Boolean) = apply { s = x }
        fun build() = EditedMediaItem(m, e, s)
    }
}

class EditedMediaItemSequence private constructor(val items: List<EditedMediaItem>, val looping: Boolean) {
    class Builder(private val items: List<EditedMediaItem>) {
        constructor(vararg i: EditedMediaItem) : this(i.toList())
        private var l = false
        fun setIsLooping(x: Boolean) = apply { l = x }
        fun build() = EditedMediaItemSequence(items, l)
    }
}

class Composition private constructor(val sequences: List<EditedMediaItemSequence>) {
    class Builder(private val s: List<EditedMediaItemSequence>) { fun build() = Composition(s) }
}

class ExportResult
class ExportException(m: String, @JvmField val errorCode: Int, c: Throwable? = null) : Exception(m, c)
class ProgressHolder { @JvmField var progress = 0 }

class Transformer private constructor(private val listener: Listener) {
    interface Listener {
        fun onCompleted(composition: Composition, exportResult: ExportResult)
        fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException)
    }

    class Builder(ctx: Context) {
        private lateinit var l: Listener
        fun setVideoMimeType(m: String) = this
        fun setAudioMimeType(m: String) = this
        fun addListener(x: Listener) = apply { l = x }
        fun build() = Transformer(l)
    }

    @Volatile private var done = 0f
    @Volatile private var stopped = false
    fun getProgress(h: ProgressHolder): Int { h.progress = (done * 100).toInt(); return PROGRESS_STATE_AVAILABLE }
    fun cancel() { stopped = true }

    fun start(c: Composition, path: String) {
        thread(isDaemon = true, name = "cliprig-render") {
            try {
                export(c, File(path))
                listener.onCompleted(c, ExportResult())
            } catch (e: ExportException) {
                listener.onError(c, ExportResult(), e)
            } catch (e: Throwable) {
                listener.onError(c, ExportResult(), ExportException(e.message ?: e.javaClass.simpleName, 5001, e))
            }
        }
    }

    private class Part(val it: EditedMediaItem) {
        val speed = it.effects.video.filterIsInstance<SpeedChangeEffect>().firstOrNull()?.speed ?: 1f
        val srcMs = maxOf(0L, (it.item.toMs ?: Ff.probe(it.item.uri.path!!).durMs) - it.item.fromMs)
        val outMs = (srcMs / speed).toLong()
    }

    private fun export(c: Composition, out: File) {
        val parts = c.sequences.first().items.map { Part(it) }
        val total = parts.sumOf { it.outMs }
        if (total <= 0) throw ExportException("nothing to cut", 2000)
        val show = parts.first().it.effects.video.filterIsInstance<Presentation>().first()
        val fps = (parts.first().it.effects.video.filterIsInstance<FrameDropEffect>().firstOrNull()?.fps ?: 30f).toInt()

        val wav = File(out.path + ".pcm")
        val log = File(out.path + ".log")
        var enc: Process? = null
        try {
            wav.writeBytes(sound(c, parts, total))
            enc = Ff.write(log, "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${show.w}x${show.h}", "-r", "$fps", "-i", "-",
                "-f", "s16le", "-ar", "${Ff.RATE}", "-ac", "2", "-i", wav.path,
                "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p", "-c:v", "libx264", "-preset", "veryfast", "-crf", "18",
                "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv",
                "-c:a", "aac", "-b:a", "192k", "-t", Ff.sec(total), "-movflags", "+faststart", "-f", "mp4", out.path)
            val sink = enc.outputStream
            val frame = Bitmap.createBitmap(show.w, show.h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(frame)
            val all = total * fps / 1000
            var n = 0L; var offset = 0L
            for (p in parts) {
                val until = (offset + p.outMs) * fps / 1000
                val dec = decode(p, show, fps)
                val moves = p.it.effects.video.filterIsInstance<MatrixTransformation>()
                val layers = p.it.effects.video.filterIsInstance<OverlayEffect>().flatMap { it.layers }.filterIsInstance<BitmapOverlay>()
                var pic: Bitmap? = null
                val size = show.w * show.h * 4
                try {
                    var first = -1L
                    while (n < until) {
                        if (stopped) throw ExportException("stopped", 1000)
                        val px = dec.inputStream.readNBytes(size)
                        // A recording that runs out early holds its last picture.
                        if (px.size == size) { pic?.recycle(); pic = Bitmap.fromBytes(show.w, show.h, px) }
                        else if (pic == null) throw ExportException("no picture at that point in the recording", 3000)
                        if (first < 0) first = n
                        val us = (n - first) * 1_000_000L / fps
                        cv.drawColor(Color.BLACK)
                        val r = RectF(0f, 0f, show.w.toFloat(), show.h.toFloat())
                        moves.forEach { m -> place(r, m.getMatrix(us), show) }
                        if (r.width() >= 3 && r.height() >= 3) cv.drawInto(pic!!, r)
                        layers.forEach { l ->
                            val b = l.getBitmap(us)
                            if (b.width == show.w && b.height == show.h) cv.drawBitmap(b, 0f, 0f, null)
                            else {
                                val s = l.getOverlaySettings(us).scale
                                val hw = b.width * s / 2; val hh = b.height * s / 2
                                cv.drawInto(b, RectF(show.w / 2f - hw, show.h / 2f - hh, show.w / 2f + hw, show.h / 2f + hh))
                            }
                        }
                        try { sink.write(frame.bytes()) } catch (e: java.io.IOException) { throw ExportException("ffmpeg stopped: " + log.readText().takeLast(300), 4001, e) }
                        n++
                        done = n.toFloat() / all
                    }
                } finally { dec.destroyForcibly(); pic?.recycle() }
                offset += p.outMs
            }
            sink.close()
            if (enc.waitFor() != 0) throw ExportException("ffmpeg could not finish the file: " + log.readText().takeLast(300), 7001)
            frame.recycle()
        } finally {
            enc?.destroyForcibly(); wav.delete(); log.delete()
        }
    }

    // Android gives the picture's place in units that run from minus one to one, with up as plus.
    private fun place(r: RectF, m: android.graphics.Matrix, s: Presentation) {
        val cx = (m.tx + 1) / 2 * s.w; val cy = (1 - m.ty) / 2 * s.h
        val hw = r.width() * m.sx / 2; val hh = r.height() * m.sy / 2
        r.left = cx - hw; r.right = cx + hw; r.top = cy - hh; r.bottom = cy + hh
    }

    private fun decode(p: Part, s: Presentation, fps: Int): Process {
        val f = ArrayList<String>()
        p.it.effects.video.filterIsInstance<Crop>().firstOrNull()?.let { f.add("crop=iw:ih*${(it.top - it.bottom) / 2}:0:ih*${(1 - it.top) / 2}") }
        f.add("setpts=(PTS-STARTPTS)/${p.speed}")
        f.add("fps=$fps")
        if (s.layout == Presentation.LAYOUT_SCALE_TO_FIT) f.add("scale=${s.w}:${s.h}:force_original_aspect_ratio=decrease:flags=bicubic,pad=${s.w}:${s.h}:-1:-1:black")
        else f.add("scale=${s.w}:${s.h}:force_original_aspect_ratio=increase:flags=bicubic,crop=${s.w}:${s.h}")
        f.add("setsar=1")
        return Ff.read("-ss", Ff.sec(p.it.item.fromMs), "-t", Ff.sec(p.srcMs), "-i", p.it.item.uri.path!!, "-an", "-vf", f.joinToString(","), "-pix_fmt", "bgra", "-f", "rawvideo", "-")
    }

    private val format = AudioProcessor.AudioFormat(Ff.RATE, 2, 2)
    private fun bytes(ms: Long) = (ms * Ff.RATE / 1000 * 4).toInt()
    private fun process(pcm: ByteArray, l: List<AudioProcessor>) = l.filterIsInstance<BaseAudioProcessor>().fold(pcm) { a, p -> p.run(a, format) }

    private fun sound(c: Composition, parts: List<Part>, total: Long): ByteArray {
        val mix = ByteArray(bytes(total))
        var at = 0L
        for (p in parts) {
            val from = bytes(at); at += p.outMs
            val room = minOf(bytes(at), mix.size) - from
            val raw = Ff.pcm(p.it.item.uri.path!!, p.it.item.fromMs, p.srcMs, p.speed).copyOf(room)
            System.arraycopy(process(raw, p.it.effects.audio), 0, mix, from, room)
        }
        for (s in c.sequences.drop(1)) {
            val m = s.items.first()
            val one = Ff.pcm(m.item.uri.path!!, m.item.fromMs, total, 1f)
            if (one.isEmpty()) continue
            val full = ByteArray(mix.size)
            var i = 0
            do { val n = minOf(one.size, full.size - i); System.arraycopy(one, 0, full, i, n); i += n } while (s.looping && i < full.size)
            add(mix, process(full, m.effects.audio))
        }
        return mix
    }

    private fun add(a: ByteArray, b: ByteArray) {
        val x = java.nio.ByteBuffer.wrap(a).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val y = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until minOf(x.limit(), y.limit())) x.put(i, (x.get(i) + y.get(i)).coerceIn(-32768, 32767).toShort())
    }

    companion object { const val PROGRESS_STATE_AVAILABLE = 2 }
}
