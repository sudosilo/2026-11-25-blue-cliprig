@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package androidx.media3.effect

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.media3.common.Effect
import androidx.media3.common.OverlaySettings

class SpeedChangeEffect(val speed: Float) : Effect
class Crop(val left: Float, val right: Float, val bottom: Float, val top: Float) : Effect
class FrameDropEffect private constructor(val fps: Float) : Effect { companion object { @JvmStatic fun createDefaultFrameDropEffect(f: Float) = FrameDropEffect(f) } }
class Presentation private constructor(val w: Int, val h: Int, val layout: Int) : Effect {
    companion object {
        const val LAYOUT_SCALE_TO_FIT = 0
        const val LAYOUT_SCALE_TO_FIT_WITH_CROP = 1
        @JvmStatic fun createForWidthAndHeight(w: Int, h: Int, l: Int) = Presentation(w, h, l)
    }
}
interface MatrixTransformation : Effect { fun getMatrix(presentationTimeUs: Long): Matrix }
class StaticOverlaySettings private constructor(override val scale: Float) : OverlaySettings {
    class Builder { private var s = 1f; fun setScale(x: Float, y: Float) = apply { s = x }; fun build() = StaticOverlaySettings(s) }
}
abstract class TextureOverlay { open fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = StaticOverlaySettings.Builder().build() }
abstract class BitmapOverlay : TextureOverlay() { abstract fun getBitmap(presentationTimeUs: Long): Bitmap }
class OverlayEffect(val layers: List<TextureOverlay>) : Effect
