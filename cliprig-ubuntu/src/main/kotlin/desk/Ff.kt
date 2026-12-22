@file:Suppress("PackageDirectoryMismatch")
package com.sudosilo.cliprig.desk

import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Every call to ffmpeg goes through here. */
object Ff {
    const val RATE = 48000

    data class Info(val durMs: Long, val width: Int, val height: Int, val rotation: Int, val hasSound: Boolean) {
        private val turned get() = rotation == 90 || rotation == 270
        val shownW get() = if (turned) height else width
        val shownH get() = if (turned) width else height
    }

    private val known = HashMap<String, Info>()

    @Synchronized fun probe(f: String): Info {
        val file = File(f)
        return known.getOrPut("$f|${file.length()}|${file.lastModified()}") {
            val p = ProcessBuilder("ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", f).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val o = JSONObject(p.inputStream.bufferedReader().readText().ifBlank { "{}" }); p.waitFor()
            val s = o.optJSONArray("streams")
            val all = (0 until (s?.length() ?: 0)).map { s!!.getJSONObject(it) }
            val v = all.firstOrNull { it.optString("codec_type") == "video" }
            var rot = 0
            v?.optJSONArray("side_data_list")?.let { l -> for (i in 0 until l.length()) if (l.getJSONObject(i).has("rotation")) rot = ((-l.getJSONObject(i).getDouble("rotation")).roundToInt() % 360 + 360) % 360 }
            Info(((o.optJSONObject("format")?.optString("duration")?.toDoubleOrNull() ?: 0.0) * 1000).toLong(),
                v?.optInt("width") ?: 0, v?.optInt("height") ?: 0, rot, all.any { it.optString("codec_type") == "audio" })
        }
    }

    fun sec(ms: Long): String = String.format(Locale.US, "%.3f", ms / 1000.0)

    fun read(vararg a: String): Process =
        ProcessBuilder(listOf("ffmpeg", "-v", "error", "-nostdin") + a).redirectError(ProcessBuilder.Redirect.DISCARD).start().also { it.outputStream.close() }

    fun write(log: File, vararg a: String): Process =
        ProcessBuilder(listOf("ffmpeg", "-v", "error", "-y") + a).redirectError(log).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()

    fun run(vararg a: String) {
        val p = ProcessBuilder(listOf("ffmpeg", "-v", "error", "-nostdin", "-y") + a).redirectErrorStream(true).start()
        val t = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "ffmpeg said " + t.takeLast(400) }
    }

    /** Stereo sound from part of a file, sped up without changing pitch. Empty when there is none. */
    fun pcm(f: String, fromMs: Long, lenMs: Long, speed: Float): ByteArray {
        if (!probe(f).hasSound) return ByteArray(0)
        val a = mutableListOf("-ss", sec(fromMs), "-t", sec(lenMs), "-i", f, "-vn")
        if (speed != 1f) { a.add("-af"); a.add("atempo=$speed") }
        a.addAll(listOf("-ac", "2", "-ar", "$RATE", "-f", "s16le", "-"))
        val p = read(*a.toTypedArray())
        return p.inputStream.readAllBytes().also { p.waitFor() }
    }
}
