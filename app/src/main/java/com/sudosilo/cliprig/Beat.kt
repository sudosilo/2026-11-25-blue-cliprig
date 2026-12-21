package com.sudosilo.cliprig

// BLUE PHONE EDIT: finds the beat of a song so cuts land on it, and holds the loudness
// of a finished clip so looks with a meter move with the real sound.

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** Loudness from 0 to 1 along a finished clip. */
class Levels(private val binMs: Int, raw: FloatArray) {
    private val v: FloatArray
    init {
        val sorted = raw.sortedArray()
        val top = if (sorted.isEmpty()) 0f else sorted[(sorted.size * 0.96f).toInt().coerceAtMost(sorted.size - 1)]
        v = FloatArray(raw.size) { if (top < 0.0015f) 0f else (raw[it] / top).coerceIn(0f, 1f) }
    }
    fun at(ms: Long): Float = if (ms < 0) 0f else v.getOrElse((ms / binMs).toInt()) { 0f }
}

object Beat {
    /** beatMs is the time between beats, firstMs is where a beat lands in the song. */
    data class Info(val beatMs: Double, val firstMs: Double)

    private const val BIN = 10
    private val cache = HashMap<String, Info?>()

    @Synchronized
    fun find(ctx: Context, song: Uri, startMs: Long): Info? {
        val k = "$song@$startMs"
        if (cache.containsKey(k)) return cache[k]
        val lv = Analyzer.levels(ctx, song, startMs, startMs + 30_000, BIN)
        val r = runCatching { fromLevels(lv) }.getOrNull()?.let { Info(it.beatMs, startMs + it.firstMs) }
        cache[k] = r
        return r
    }

    fun fromLevels(lv: FloatArray): Info? {
        val n = lv.size
        if (n < 600) return null
        val e = FloatArray(n) { ln(1f + 200f * lv[it]) }
        val on = FloatArray(n)
        for (i in 2 until n) on[i] = maxOf(0f, e[i] - e[i - 2])
        val mean = on.average()
        if (mean < 1e-4) return null
        // Rough beat length, leaning toward the middle of normal song speeds.
        var bestLag = 0; var best = 0.0
        for (lag in 33..100) {
            var s = 0.0
            for (i in lag until n) s += on[i] * (on[i - lag] + 0.5 * on.getOrElse(i - lag - 1) { 0f } + 0.5 * on[i - lag + 1])
            val oct = ln(lag / 50.0) / ln(2.0)
            val w = s / (n - lag) * exp(-0.5 * oct * oct / 0.36)
            if (w > best) { best = w; bestLag = lag }
        }
        if (bestLag == 0) return null
        // Fine beat length and where the first beat lands.
        var top = 0.0; var per = bestLag.toDouble(); var first = 0.0
        var p = bestLag - 1.2
        while (p <= bestLag + 1.2) {
            var ph = 0.0
            while (ph < p) {
                var s = 0.0; var c = 0
                var x = ph
                while (x < n - 1) { val i = x.roundToInt(); s += on[i] + 0.5 * (on.getOrElse(i - 1) { 0f } + on.getOrElse(i + 1) { 0f }); c++; x += p }
                val m = s / maxOf(1, c)
                if (m > top) { top = m; per = p; first = ph }
                ph += 1.0
            }
            p += 0.02
        }
        if (top < mean * 2 * 1.7) return null
        return Info(per * BIN, first * BIN)
    }

    /** The closest whole number of beats to the cut length you asked for. */
    fun fit(wantMs: Long, beat: Info?): Long =
        if (beat == null) wantMs else (maxOf(1, (wantMs / beat.beatMs).roundToInt()) * beat.beatMs).toLong()

    /** Shifts the song start so a beat lands at atMs in the clip. */
    fun align(startMs: Long, atMs: Long, beat: Info?): Long {
        if (beat == null) return startMs
        val off = (beat.firstMs - (startMs + atMs)) % beat.beatMs
        return startMs + (if (off < 0) off + beat.beatMs else off).toLong()
    }
}

/** Turns the sound down smoothly at the end of a clip so it never stops mid note. */
@UnstableApi
class FadeOut(private val endMs: Long, private val fadeMs: Long = 900) : BaseAudioProcessor() {
    private var frames = 0L
    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (f.encoding == C.ENCODING_PCM_16BIT) f else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(input: ByteBuffer) {
        val f = inputAudioFormat
        val size = input.remaining() / f.bytesPerFrame * f.bytesPerFrame
        val out = replaceOutputBuffer(size)
        repeat(size / f.bytesPerFrame) {
            val ms = frames * 1000 / f.sampleRate
            val g = ((endMs - ms).toFloat() / fadeMs).coerceIn(0f, 1f)
            repeat(f.channelCount) { out.putShort((input.short * g).toInt().toShort()) }
            frames++
        }
        out.flip()
    }

    override fun onFlush() { frames = 0 }
    override fun onReset() { frames = 0 }
}
