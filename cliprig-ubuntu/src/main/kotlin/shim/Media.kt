@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package android.media

// BLUE PHONE EDIT: Android's video and sound readers, answered by ffmpeg.

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.sudosilo.cliprig.desk.Ff
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MediaMetadataRetriever {
    private var file = ""
    private var proc: Process? = null
    private var stepUs = 0L; private var nextUs = 0L; private var lastUs = -1L
    private var w = 0; private var h = 0

    fun setDataSource(ctx: Context, u: Uri) { file = u.path!!; require(java.io.File(file).exists()) { "no such video" } }

    fun extractMetadata(k: Int): String? {
        val i = Ff.probe(file)
        return when (k) {
            METADATA_KEY_DURATION -> i.durMs.toString()
            METADATA_KEY_VIDEO_WIDTH -> i.width.takeIf { it > 0 }?.toString()
            METADATA_KEY_VIDEO_HEIGHT -> i.height.takeIf { it > 0 }?.toString()
            METADATA_KEY_VIDEO_ROTATION -> i.rotation.toString()
            else -> null
        }
    }

    // The highlight finder asks for evenly spaced small pictures, so one ffmpeg run reads them all in a row.
    fun getScaledFrameAtTime(us: Long, opt: Int, maxW: Int, maxH: Int): Bitmap? {
        if (proc == null || us != nextUs) {
            val step = if (lastUs in 0 until us) us - lastUs else 500_000L
            stop()
            val i = Ff.probe(file)
            if (us / 1000 >= i.durMs || i.shownW <= 0) return null
            val s = minOf(maxW.toFloat() / i.shownW, maxH.toFloat() / i.shownH)
            w = maxOf(1, (i.shownW * s).toInt()); h = maxOf(1, (i.shownH * s).toInt())
            stepUs = step; nextUs = us
            proc = Ff.read("-ss", Ff.sec(us / 1000), "-i", file, "-an", "-vf", "fps=1000000/$step,scale=$w:$h:flags=area,setsar=1", "-pix_fmt", "bgra", "-f", "rawvideo", "-")
        }
        val px = proc!!.inputStream.readNBytes(w * h * 4)
        lastUs = us; nextUs = us + stepUs
        return if (px.size < w * h * 4) null else Bitmap.fromBytes(w, h, px)
    }

    fun getFrameAtTime(us: Long, opt: Int): Bitmap? {
        val i = Ff.probe(file)
        val p = Ff.read("-ss", Ff.sec(us / 1000), "-i", file, "-an", "-frames:v", "1", "-pix_fmt", "bgra", "-f", "rawvideo", "-")
        val px = p.inputStream.readAllBytes(); p.waitFor()
        return if (px.size < i.shownW * i.shownH * 4) null else Bitmap.fromBytes(i.shownW, i.shownH, px)
    }

    private fun stop() { proc?.destroyForcibly(); proc = null }
    fun release() = stop()

    companion object {
        const val METADATA_KEY_DURATION = 9
        const val METADATA_KEY_VIDEO_WIDTH = 18
        const val METADATA_KEY_VIDEO_HEIGHT = 19
        const val METADATA_KEY_VIDEO_ROTATION = 24
        const val OPTION_CLOSEST_SYNC = 2
        const val OPTION_CLOSEST = 3
    }
}

class MediaFormat {
    internal var file = ""
    fun getString(k: String): String? = if (k == KEY_MIME) "audio/raw" else null
    fun getInteger(k: String): Int = if (k == KEY_CHANNEL_COUNT) 2 else Ff.RATE
    companion object { const val KEY_MIME = "mime"; const val KEY_CHANNEL_COUNT = "channel-count"; const val KEY_SAMPLE_RATE = "sample-rate" }
}

class MediaExtractor {
    private var file = ""
    private var fromUs = 0L
    private var proc: Process? = null
    private var chunk: ByteArray? = null
    private var frames = 0L

    fun setDataSource(ctx: Context, u: Uri, headers: Map<String, String>?) { file = u.path!!; require(java.io.File(file).exists()) { "no such file" } }
    val trackCount: Int get() = if (Ff.probe(file).hasSound) 1 else 0
    fun getTrackFormat(i: Int) = MediaFormat().also { it.file = file }
    fun selectTrack(i: Int) {}
    fun seekTo(us: Long, mode: Int) { fromUs = us }
    val sampleTime: Long get() = fromUs + frames * 1_000_000L / Ff.RATE

    private fun input(): InputStream = (proc ?: Ff.read("-ss", Ff.sec(fromUs / 1000), "-i", file, "-vn", "-ac", "2", "-ar", "${Ff.RATE}", "-f", "s16le", "-").also { proc = it }).inputStream

    fun readSampleData(b: ByteBuffer, off: Int): Int {
        val c = chunk ?: input().readNBytes(16384).also { chunk = it }
        if (c.isEmpty()) return -1
        b.clear(); b.put(c); b.flip()
        return c.size
    }

    fun advance(): Boolean { frames += (chunk?.size ?: 0) / 4; chunk = null; return true }
    fun release() { proc?.destroyForcibly() }
    companion object { const val SEEK_TO_PREVIOUS_SYNC = 0 }
}

class MediaCodec private constructor() {
    class BufferInfo { @JvmField var offset = 0; @JvmField var size = 0; @JvmField var flags = 0; @JvmField var presentationTimeUs = 0L }
    private val buf = ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN)
    private var full = false
    private var size = 0; private var at = 0L; private var flags = 0
    val outputFormat = MediaFormat()

    fun configure(f: MediaFormat, surface: Any?, crypto: Any?, flags: Int) {}
    fun start() {}
    fun stop() {}
    fun release() {}
    fun dequeueInputBuffer(us: Long) = if (full) -1 else 0
    fun getInputBuffer(i: Int): ByteBuffer? = buf
    fun queueInputBuffer(i: Int, off: Int, n: Int, t: Long, fl: Int) { size = n; at = t; flags = fl; full = true }
    fun dequeueOutputBuffer(b: BufferInfo, us: Long): Int {
        if (!full) return INFO_TRY_AGAIN_LATER
        b.offset = 0; b.size = size; b.flags = flags; b.presentationTimeUs = at
        return 0
    }
    fun getOutputBuffer(i: Int): ByteBuffer? = buf.apply { clear() }
    fun releaseOutputBuffer(i: Int, render: Boolean) { full = false }

    companion object {
        const val BUFFER_FLAG_END_OF_STREAM = 4
        const val INFO_OUTPUT_FORMAT_CHANGED = -2
        const val INFO_TRY_AGAIN_LATER = -1
        @JvmStatic fun createDecoderByType(m: String) = MediaCodec()
    }
}
