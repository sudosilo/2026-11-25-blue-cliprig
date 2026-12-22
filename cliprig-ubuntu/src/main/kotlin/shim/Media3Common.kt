@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package androidx.media3.common

import android.net.Uri

object C { const val TIME_UNSET = Long.MIN_VALUE + 1; const val ENCODING_PCM_16BIT = 2 }
object MimeTypes { const val VIDEO_H264 = "video/avc"; const val AUDIO_AAC = "audio/mp4a-latm" }
interface Effect
interface OverlaySettings { val scale: Float }

class MediaItem private constructor(val uri: Uri, val fromMs: Long, val toMs: Long?) {
    class ClippingConfiguration private constructor(val from: Long, val to: Long?) {
        class Builder {
            private var a = 0L; private var b: Long? = null
            fun setStartPositionMs(v: Long) = apply { a = v }
            fun setEndPositionMs(v: Long) = apply { b = v }
            fun build() = ClippingConfiguration(a, b)
        }
    }
    class Builder {
        private lateinit var u: Uri
        private var c: ClippingConfiguration? = null
        fun setUri(x: Uri) = apply { u = x }
        fun setClippingConfiguration(x: ClippingConfiguration) = apply { c = x }
        fun build() = MediaItem(u, c?.from ?: 0L, c?.to)
    }
}
