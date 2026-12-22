@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package android.graphics

// BLUE PHONE EDIT: Android's drawing calls, answered by Skia on Ubuntu. Skia is the same drawing
// engine Android uses, so the clip looks come out the way they do on the phone.

import io.github.humbleui.skija.BlendMode
import io.github.humbleui.skija.ColorAlphaType
import io.github.humbleui.skija.ColorType
import io.github.humbleui.skija.Data
import io.github.humbleui.skija.EncoderPNG
import io.github.humbleui.skija.FilterMipmap
import io.github.humbleui.skija.FilterMode
import io.github.humbleui.skija.FilterTileMode
import io.github.humbleui.skija.Font
import io.github.humbleui.skija.FontEdging
import io.github.humbleui.skija.FontMgr
import io.github.humbleui.skija.FontStyle
import io.github.humbleui.skija.FontVariation
import io.github.humbleui.skija.GradientStyle
import io.github.humbleui.skija.Image
import io.github.humbleui.skija.ImageFilter
import io.github.humbleui.skija.ImageInfo
import io.github.humbleui.skija.Matrix33
import io.github.humbleui.skija.MipmapMode
import io.github.humbleui.skija.PaintMode
import io.github.humbleui.skija.PaintStrokeCap
import io.github.humbleui.skija.PaintStrokeJoin
import io.github.humbleui.skija.PathBuilder
import io.github.humbleui.skija.PathDirection
import io.github.humbleui.types.RRect
import io.github.humbleui.types.Rect as SkRect
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Color {
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val MAGENTA = 0xFFFF00FF.toInt()
    const val TRANSPARENT = 0
    @JvmStatic fun alpha(c: Int) = c ushr 24
    @JvmStatic fun red(c: Int) = c shr 16 and 255
    @JvmStatic fun green(c: Int) = c shr 8 and 255
    @JvmStatic fun blue(c: Int) = c and 255
    @JvmStatic fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
    @JvmStatic fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    @JvmStatic fun parseColor(s: String): Int {
        require(s.startsWith("#") && (s.length == 7 || s.length == 9)) { "Unknown color" }
        val v = s.substring(1).toLong(16)
        return (if (s.length == 7) v or 0xFF000000 else v).toInt()
    }
    @JvmStatic fun HSVToColor(hsv: FloatArray): Int = java.awt.Color.HSBtoRGB(hsv[0] / 360f, hsv[1], hsv[2])
}

class RectF(@JvmField var left: Float, @JvmField var top: Float, @JvmField var right: Float, @JvmField var bottom: Float) {
    constructor() : this(0f, 0f, 0f, 0f)
    constructor(r: RectF) : this(r.left, r.top, r.right, r.bottom)
    fun width() = right - left
    fun height() = bottom - top
    fun centerX() = (left + right) * 0.5f
    fun centerY() = (top + bottom) * 0.5f
    fun offset(dx: Float, dy: Float) { left += dx; right += dx; top += dy; bottom += dy }
    fun inset(dx: Float, dy: Float) { left += dx; right -= dx; top += dy; bottom -= dy }
    // Android sorts a flipped rectangle before drawing it, Skia here refuses one.
    internal fun sk(): SkRect = SkRect.makeLTRB(minOf(left, right), minOf(top, bottom), maxOf(left, right), maxOf(top, bottom))
}

class Matrix {
    internal var sx = 1f; internal var sy = 1f; internal var tx = 0f; internal var ty = 0f
    fun setScale(x: Float, y: Float) { sx = x; sy = y; tx = 0f; ty = 0f }
    fun postTranslate(x: Float, y: Float): Boolean { tx += x; ty += y; return true }
    internal fun sk() = Matrix33(sx, 0f, tx, 0f, sy, ty, 0f, 0f, 1f)
}

class Bitmap private constructor(internal val sk: io.github.humbleui.skija.Bitmap, val width: Int, val height: Int) {
    enum class Config { ARGB_8888 }
    enum class CompressFormat { PNG }

    fun eraseColor(c: Int) { sk.erase(c) }
    fun recycle() { sk.close() }
    fun bytes(): ByteArray = sk.readPixels()!!
    internal fun image(): Image = Image.makeRasterFromBitmap(sk)

    fun getPixels(out: IntArray, offset: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        val b = ByteBuffer.wrap(bytes()).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        for (r in 0 until h) for (c in 0 until w) out[offset + r * stride + c] = b.get((y + r) * width + x + c)
    }

    fun compress(f: CompressFormat, q: Int, out: OutputStream): Boolean {
        image().use { i -> EncoderPNG.encode(i)!!.use { out.write(it.bytes) } }
        return true
    }

    companion object {
        fun info(w: Int, h: Int) = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL)

        @JvmStatic fun createBitmap(w: Int, h: Int, c: Config): Bitmap {
            val b = io.github.humbleui.skija.Bitmap()
            check(b.allocPixels(info(w, h))) { "not enough memory for a picture" }
            b.erase(0)
            return Bitmap(b, w, h)
        }

        /** Wraps raw blue, green, red, alpha pixels. */
        fun fromBytes(w: Int, h: Int, px: ByteArray): Bitmap {
            val b = io.github.humbleui.skija.Bitmap()
            check(b.installPixels(info(w, h), px, w * 4L)) { "that picture could not be read" }
            return Bitmap(b, w, h)
        }
    }
}

object PorterDuff { enum class Mode { CLEAR } }
class PorterDuffXfermode(val mode: PorterDuff.Mode)

abstract class Shader {
    enum class TileMode { CLAMP }
    internal abstract val sk: io.github.humbleui.skija.Shader
}

class LinearGradient(x0: Float, y0: Float, x1: Float, y1: Float, a: Int, b: Int, t: TileMode) : Shader() {
    override val sk = io.github.humbleui.skija.Shader.makeLinearGradient(x0, y0, x1, y1, intArrayOf(a, b), null, GradientStyle.DEFAULT)
}

class RadialGradient(cx: Float, cy: Float, r: Float, colors: IntArray, stops: FloatArray?, t: TileMode) : Shader() {
    constructor(cx: Float, cy: Float, r: Float, a: Int, b: Int, t: TileMode) : this(cx, cy, r, intArrayOf(a, b), null, t)
    override val sk = io.github.humbleui.skija.Shader.makeRadialGradient(cx, cy, r, colors, stops, GradientStyle.DEFAULT)
}

class BitmapShader(private val b: Bitmap, x: TileMode, y: TileMode) : Shader() {
    private var m = Matrix33.IDENTITY
    fun setLocalMatrix(n: Matrix) { m = n.sk() }
    override val sk get() = b.image().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), m)
}

class Typeface private constructor(internal val sk: io.github.humbleui.skija.Typeface, private val family: String, internal val slant: Boolean, internal val thick: Boolean = false) {
    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        const val ITALIC = 2

        private fun load(name: String) = FontMgr.getDefault().makeFromData(
            Data.makeFromBytes(Typeface::class.java.getResourceAsStream("/fonts/$name")!!.use { it.readBytes() }))!!
        private val roboto by lazy { load("roboto.ttf") }
        private fun weight(w: Float) = roboto.makeClone(FontVariation("wght", w))
        private val cuts by lazy {
            mapOf("sans" to weight(400f), "sans-bold" to weight(700f), "black" to weight(900f), "mono" to load("mono.ttf"), "casual" to load("casual.ttf"))
        }

        private fun of(family: String, style: Int): Typeface {
            val key = when (family) {
                "sans-serif-black" -> "black"
                "casual" -> "casual"
                "monospace" -> "mono"
                else -> if (style and BOLD != 0) "sans-bold" else "sans"
            }
            // The handwriting font has one weight, so bold is drawn thicker, the way Android does it.
            return Typeface(cuts.getValue(key), family, style and ITALIC != 0, key == "casual" && style and BOLD != 0)
        }

        @JvmField val SANS_SERIF: Typeface = of("sans-serif", NORMAL)
        @JvmField val MONOSPACE: Typeface = of("monospace", NORMAL)
        @JvmStatic fun create(family: String, style: Int) = of(family, style)
        @JvmStatic fun create(t: Typeface, style: Int) = of(t.family, style)
    }
}

open class Paint(flags: Int = 0) {
    enum class Style { FILL, STROKE }
    enum class Join { ROUND }
    enum class Cap { ROUND }
    enum class Align { LEFT, CENTER, RIGHT }

    var color: Int = Color.BLACK
    var style = Style.FILL
    var strokeWidth = 0f
    var strokeJoin: Join? = null
    var strokeCap: Cap? = null
    var shader: Shader? = null
    var xfermode: PorterDuffXfermode? = null
    var textSize = 12f
    var typeface: Typeface? = null
    var textAlign = Align.LEFT
    private var glow: FloatArray? = null
    private var glowColor = 0

    fun setShadowLayer(r: Float, dx: Float, dy: Float, c: Int) { glow = floatArrayOf(r, dx, dy); glowColor = c }

    internal fun sk(): io.github.humbleui.skija.Paint {
        val p = io.github.humbleui.skija.Paint()
        p.setAntiAlias(true); p.setColor(color)
        if (style == Style.STROKE) { p.setMode(PaintMode.STROKE); p.setStrokeWidth(strokeWidth) }
        if (strokeJoin != null) p.setStrokeJoin(PaintStrokeJoin.ROUND)
        if (strokeCap != null) p.setStrokeCap(PaintStrokeCap.ROUND)
        shader?.let { p.setShader(it.sk) }
        if (xfermode != null) p.setBlendMode(BlendMode.CLEAR)
        glow?.let { val s = it[0] * 0.57735f + 0.5f; p.setImageFilter(ImageFilter.makeDropShadow(it[1], it[2], s, s, glowColor)) }
        return p
    }

    private fun font(tf: io.github.humbleui.skija.Typeface): Font {
        val slant = (typeface ?: Typeface.SANS_SERIF).slant
        val thick = (typeface ?: Typeface.SANS_SERIF).thick
        return Font(tf, textSize).apply { isSubpixel = true; edging = FontEdging.ANTI_ALIAS; if (slant) skewX = -0.25f; if (thick) isEmboldened = true }
    }

    internal class Run(val text: String, val font: Font, val width: Float)

    // Letters the main font does not have, such as arrows and icons, come from the system's fonts.
    internal fun runs(s: String): List<Run> {
        val main = (typeface ?: Typeface.SANS_SERIF).sk
        val out = ArrayList<Run>()
        val sb = StringBuilder()
        var cur = main
        fun flush() { if (sb.isNotEmpty()) { val f = font(cur); val t = sb.toString(); out.add(Run(t, f, f.measureTextWidth(t))); sb.setLength(0) } }
        s.codePoints().forEach { cp ->
            if (cp in 0xFE00..0xFE0F) return@forEach
            val tf = if (cp < 32 || main.getUTF32Glyph(cp).toInt() != 0) main else spare(cp) ?: main
            if (tf !== cur) { flush(); cur = tf }
            sb.appendCodePoint(cp)
        }
        flush()
        return out
    }

    fun measureText(s: String): Float { val r = runs(s); return r.sumOf { it.width.toDouble() }.toFloat().also { r.forEach { x -> x.font.close() } } }

    internal fun metrics() = font((typeface ?: Typeface.SANS_SERIF).sk).use { it.metrics }

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        private val spares = HashMap<Int, io.github.humbleui.skija.Typeface?>()
        @Synchronized private fun spare(cp: Int) = spares.getOrPut(cp) {
            FontMgr.getDefault().matchFamilyStyleCharacter(null, FontStyle.BOLD, arrayOf("en"), cp)
        }
    }
}

class Path {
    enum class Direction { CW }
    private val b = PathBuilder()
    fun moveTo(x: Float, y: Float) { b.moveTo(x, y) }
    fun lineTo(x: Float, y: Float) { b.lineTo(x, y) }
    fun quadTo(a: Float, c: Float, x: Float, y: Float) { b.quadTo(a, c, x, y) }
    fun cubicTo(a: Float, c: Float, d: Float, e: Float, x: Float, y: Float) { b.cubicTo(a, c, d, e, x, y) }
    fun addRoundRect(r: RectF, rx: Float, ry: Float, d: Direction) { b.addRRect(round(r, rx, ry), PathDirection.CLOCKWISE) }
    fun close() { b.closePath() }
    internal fun sk() = b.snapshot()
}

internal fun round(r: RectF, rx: Float, ry: Float): RRect {
    val s = r.sk()
    return RRect.makeLTRB(s.left, s.top, s.right, s.bottom, maxOf(0f, minOf(rx, s.width / 2)), maxOf(0f, minOf(ry, s.height / 2)))
}

class PathMeasure(p: Path, closed: Boolean) {
    private val m = io.github.humbleui.skija.PathMeasure(p.sk(), closed)
    val length: Float get() = m.length
    fun getPosTan(d: Float, pos: FloatArray, tan: FloatArray?): Boolean {
        val q = m.getPosition(d) ?: return false
        pos[0] = q.x; pos[1] = q.y; return true
    }
}

class Canvas(b: Bitmap) {
    internal val sk = io.github.humbleui.skija.Canvas(b.sk)
    private inline fun with(p: Paint, f: (io.github.humbleui.skija.Paint) -> Unit) = p.sk().use(f)

    fun save() = sk.save()
    fun restore() { sk.restore() }
    fun translate(x: Float, y: Float) { sk.translate(x, y) }
    fun scale(x: Float, y: Float) { sk.scale(x, y) }
    fun scale(x: Float, y: Float, px: Float, py: Float) { sk.translate(px, py); sk.scale(x, y); sk.translate(-px, -py) }
    fun rotate(d: Float, px: Float, py: Float) { sk.translate(px, py); sk.rotate(d); sk.translate(-px, -py) }
    fun clipRect(r: RectF) { sk.clipRect(r.sk(), true) }
    fun clipPath(p: Path) { sk.clipPath(p.sk(), true) }
    fun drawColor(c: Int) { sk.drawColor(c) }
    fun drawRect(r: RectF, p: Paint) = with(p) { sk.drawRect(r.sk(), it) }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) = drawRect(RectF(l, t, r, b), p)
    fun drawRoundRect(r: RectF, rx: Float, ry: Float, p: Paint) = with(p) { sk.drawRRect(round(r, rx, ry), it) }
    fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, p: Paint) = drawRoundRect(RectF(l, t, r, b), rx, ry, p)
    fun drawCircle(x: Float, y: Float, r: Float, p: Paint) { if (r > 0) with(p) { sk.drawCircle(x, y, r, it) } }
    fun drawOval(r: RectF, p: Paint) = with(p) { sk.drawOval(r.sk(), it) }
    fun drawLine(a: Float, b: Float, c: Float, d: Float, p: Paint) = with(p) { sk.drawLine(a, b, c, d, it) }
    fun drawPath(q: Path, p: Paint) = with(p) { k -> q.sk().use { sk.drawPath(it, k) } }

    fun drawBitmap(b: Bitmap, x: Float, y: Float, p: Paint?) { b.image().use { sk.drawImage(it, x, y) } }

    /** Draws a picture stretched into a box, smoothly. */
    fun drawInto(b: Bitmap, r: RectF) {
        b.image().use { i -> sk.drawImageRect(i, SkRect.makeWH(b.width.toFloat(), b.height.toFloat()), r.sk(), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true) }
    }

    fun drawText(s: String, x: Float, y: Float, p: Paint) {
        val runs = p.runs(s)
        val w = runs.sumOf { it.width.toDouble() }.toFloat()
        var at = when (p.textAlign) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - w / 2; Paint.Align.RIGHT -> x - w }
        with(p) { k -> runs.forEach { sk.drawString(it.text, at, y, it.font, k); at += it.width; it.font.close() } }
    }
}
