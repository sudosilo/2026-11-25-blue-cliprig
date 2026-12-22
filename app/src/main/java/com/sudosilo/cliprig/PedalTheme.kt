package com.sudosilo.cliprig

// BLUE PHONE EDIT: the Pedal look, made to show off music apps. The app plays on the screen of
// a stomp box. The meters, knobs and light all move with the real sound of the clip.

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object PedalTheme : Theme("pedal", "Pedal", "Your app inside a stomp box, with meters that move to its sound") {
    override val introMs = 1900L
    override val wantsLevels = true
    override val screen = RectF(177f, 345f, 903f, 1635f)
    override val screenRadius = 26f
    override val hype = listOf("Turn it up", "Hear that", "Stomp it", "One more loop", "Louder")

    private val box = RectF(70f, 150f, 1010f, 1850f)
    private val tape = 0xFFF6EFD9.toInt()
    private val marker = 0xFF23262E.toInt()
    private val paints = intArrayOf(0xFF1E6BFF.toInt(), 0xFFE8590C.toInt(), 0xFF12A594.toInt(), 0xFFD6336C.toInt(),
        0xFF7C4DFF.toInt(), 0xFFE0A100.toInt(), 0xFF2F9E44.toInt())

    private fun color(f: Frame) = if (f.accent != R_BLUE || f.title.isBlank()) f.accent else paints[abs(f.title.hashCode()) % paints.size]
    private fun mix(a: Int, b: Int, p: Float) = Color.rgb(
        Fx.lerp(Color.red(a).toFloat(), Color.red(b).toFloat(), p).toInt(),
        Fx.lerp(Color.green(a).toFloat(), Color.green(b).toFloat(), p).toInt(),
        Fx.lerp(Color.blue(a).toFloat(), Color.blue(b).toFloat(), p).toInt())

    private fun view(f: Frame): RectF {
        if (!f.wide) return screen
        val w = 880f; val h = w / f.aspect
        return RectF(100f, 900f - h / 2, 980f, 900f + h / 2)
    }

    private const val PRESS = 900L
    private const val OPEN = 1350L

    override fun videoRect(f: Frame): RectF {
        if (f.t < PRESS && f.inIntro) return RectF()
        if (!f.wide) return RectF(screen)
        val v = view(f); val h = v.width() * H / W
        return RectF(v.left, v.centerY() - h / 2, v.right, v.centerY() + h / 2)
    }

    override fun key(f: Frame) = "p${f.t / 33}"

    private var baseKey = ""
    private var baseBmp: Bitmap? = null

    private fun base(f: Frame): Bitmap {
        val k = "${color(f)}|${f.title}|${f.wide}|${f.aspect}"
        baseBmp?.let { if (k == baseKey) return it }
        val b = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888)
        drawBox(Canvas(b), f)
        baseBmp = b; baseKey = k
        return b
    }

    private fun drawBox(c: Canvas, f: Frame) {
        val col = color(f)
        c.drawRoundRect(RectF(box).apply { offset(0f, 26f); inset(-8f, 0f) }, 66f, 66f, Fx.fill(0x44000000))
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(box.left, box.top, box.right, box.bottom, mix(col, Color.WHITE, 0.30f), mix(col, Color.BLACK, 0.16f), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(box, 60f, 60f, body)
        c.drawRoundRect(RectF(box).apply { inset(7f, 7f) }, 54f, 54f, Fx.stroke(0x66FFFFFF, 5f))
        for (x in listOf(112f, 968f)) for (y in listOf(192f, 1808f)) {
            c.drawCircle(x, y, 17f, Fx.fill(0xFFD9DDE3.toInt())); c.drawCircle(x, y, 17f, Fx.stroke(0xFF8B929C.toInt(), 3f))
            c.drawLine(x - 9, y - 7, x + 9, y + 7, Fx.stroke(0xFF6B727C.toInt(), 4f))
        }
        val v = RectF(view(f))
        c.drawRoundRect(RectF(v).apply { inset(-13f, -13f) }, screenRadius + 11, screenRadius + 11, Fx.fill(0xFF14171D.toInt()))
        // Name plate
        val s = Fx.fitSize(f.title, 640f, 82f, Fx.black)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = s; typeface = Typeface.create(Fx.black, Typeface.ITALIC); color = Color.WHITE
            setShadowLayer(7f, 0f, 4f, 0x55000000)
        }
        c.drawText(f.title, 150f, 1748f + s * 0.34f, tp)
    }

    private fun board(c: Canvas) {
        c.drawColor(0xFFEDE4D3.toInt())
        var y = -40f
        while (y < H) {
            c.drawRect(0f, y, W, y + 236f, Fx.fill(0xFFD9C7A6.toInt()))
            c.drawRect(0f, y, W, y + 6f, Fx.fill(0xFFF3E9D5.toInt()))
            c.drawRect(0f, y + 230f, W, y + 236f, Fx.fill(0xFFB79F78.toInt()))
            y += 290f
        }
    }

    private fun cable(c: Canvas, left: Boolean, f: Frame, on: Boolean) {
        val x0 = if (left) -20f else W + 20f
        val x1 = if (left) box.left + 6 else box.right - 6
        val y = 520f
        val p = Path().apply { moveTo(x0, y + 90); cubicTo(Fx.lerp(x0, x1, 0.3f), y + 90, Fx.lerp(x0, x1, 0.4f), y, x1, y) }
        c.drawPath(p, Fx.stroke(0xFF20242C.toInt(), 26f)); c.drawPath(p, Fx.stroke(0xFF4B5362.toInt(), 6f))
        c.drawRoundRect(RectF(min(x1, x1 + if (left) -34f else 0f), y - 28, min(x1, x1 + if (left) -34f else 0f) + 34f, y + 28), 8f, 8f, Fx.fill(0xFFC9CED6.toInt()))
        if (on) {
            val m = android.graphics.PathMeasure(p, false)
            val pos = FloatArray(2)
            val q = (f.t % 700) / 700f
            m.getPosTan(m.length * (if (left) q else 1 - q), pos, null)
            c.drawCircle(pos[0], pos[1], 7f + 8f * f.level(), Fx.fill(0xFF7CC4FF.toInt()))
        }
    }

    private fun knob(c: Canvas, x: Float, y: Float, r: Float, v: Float) {
        c.drawCircle(x, y + 7, r + 5, Fx.fill(0x44000000))
        c.drawCircle(x, y, r + 4, Fx.fill(0xFF11141A.toInt()))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(x - r * 0.35f, y - r * 0.35f, r * 1.5f, 0xFF5A6270.toInt(), 0xFF1B1F27.toInt(), Shader.TileMode.CLAMP) }
        c.drawCircle(x, y, r, p)
        val a = ((-225 + 270 * v) * PI / 180).toFloat()
        c.drawLine(x + cos(a) * r * 0.35f, y + sin(a) * r * 0.35f, x + cos(a) * r * 0.88f, y + sin(a) * r * 0.88f, Fx.stroke(Color.WHITE, r * 0.14f))
    }

    private fun light(c: Canvas, x: Float, y: Float, on: Boolean, lv: Float) {
        if (on) {
            val g = 60f + 90f * lv
            c.drawCircle(x, y, g, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(x, y, g, intArrayOf(0xCCFF5A4E.toInt(), 0x00FF5A4E), null, Shader.TileMode.CLAMP) })
        }
        c.drawCircle(x, y, 23f, Fx.fill(0xFFC9CED6.toInt()))
        c.drawCircle(x, y, 17f, Fx.fill(if (on) mix(0xFFB3261E.toInt(), 0xFFFF8A80.toInt(), lv) else 0xFF4A1512.toInt()))
        c.drawCircle(x - 5, y - 6, 5f, Fx.fill(0xAAFFFFFF.toInt()))
    }

    private fun footSwitch(c: Canvas, x: Float, y: Float, down: Boolean) {
        val r = if (down) 47f else 53f
        c.drawCircle(x, y, 66f, Fx.fill(0xFF9AA2AE.toInt())); c.drawCircle(x, y, 60f, Fx.fill(0xFFDDE1E7.toInt()))
        c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(x - 16, y - 18, r * 1.6f, Color.WHITE, 0xFF8E96A3.toInt(), Shader.TileMode.CLAMP) })
        c.drawCircle(x, y, r, Fx.stroke(0xFF79818D.toInt(), 3f))
    }

    // Each bar is how loud the clip was a moment ago. The newest sound is at the bottom or the right.
    private fun meters(c: Canvas, f: Frame, on: Boolean) {
        if (!f.wide) {
            val n = 36; val step = screen.height() / n
            for (i in 0 until n) {
                val lv = if (on) f.levelAgo(i * 45L) else 0f
                val y = screen.bottom - (i + 1) * step
                val fresh = 1f - i / (n * 1.25f)
                for (side in 0..1) {
                    val cx = if (side == 0) 124f else 956f
                    c.drawRoundRect(RectF(cx - 31, y + 6, cx + 31, y + step - 6), 9f, 9f, Fx.fill(0x40000000))
                    if (lv > 0.02f) {
                        val hw = 5f + 26f * lv
                        c.drawRoundRect(RectF(cx - hw, y + 6, cx + hw, y + step - 6), 9f, 9f, Fx.fill(Color.argb((255 * fresh).toInt().coerceIn(60, 255), 255, 255, 255)))
                    }
                }
            }
        } else {
            val v = view(f)
            val area = RectF(110f, v.bottom + 60, 970f, 1630f)
            c.drawRoundRect(area, 24f, 24f, Fx.fill(0x40000000))
            val n = 40; val step = (area.width() - 40) / n
            for (i in 0 until n) {
                val lv = if (on) f.levelAgo((n - 1 - i) * 45L) else 0f
                val h = 5f + (area.height() / 2 - 26) * lv
                val x = area.left + 20 + i * step
                c.drawRoundRect(RectF(x + 4, area.centerY() - h, x + step - 4, area.centerY() + h), 7f, 7f, Fx.fill(Color.argb(110 + 145 * i / n, 255, 255, 255)))
            }
        }
    }

    private fun tapeStrip(c: Canvas, s: String, cx: Float, cy: Float, maxW: Float, size: Float, tilt: Float, seed: Int) {
        val l = Fx.layout(s, (maxW - 80).toInt(), size, marker, Fx.casual)
        var w = 0f; for (i in 0 until l.lineCount) w = maxOf(w, l.getLineWidth(i))
        val hw = min(maxW, w + 90) / 2; val hh = l.height / 2f + 20
        c.save(); c.rotate(tilt, cx, cy)
        val r = java.util.Random(seed.toLong())
        fun edge(p: Path, x: Float, up: Boolean) { val n = 7; for (i in 0..n) { val q = if (up) 1f - i / n.toFloat() else i / n.toFloat(); p.lineTo(x + (r.nextFloat() - 0.5f) * 16, cy - hh + 2 * hh * q) } }
        val p = Path().apply { moveTo(cx - hw, cy - hh); lineTo(cx + hw, cy - hh); edge(this, cx + hw, false); lineTo(cx - hw, cy + hh); edge(this, cx - hw, true); close() }
        c.save(); c.translate(0f, 8f); c.drawPath(p, Fx.fill(0x40000000)); c.restore()
        c.drawPath(p, Fx.fill(tape))
        Fx.drawLayout(c, l, cx - (maxW - 80) / 2, cy - l.height / 2f)
        c.restore()
    }

    override fun draw(c: Canvas, f: Frame) {
        val v = view(f)
        val on = !f.inIntro || f.t >= PRESS
        val lv = if (on) f.level() else 0f
        board(c)
        val rise = if (f.inIntro) (1 - Fx.easeOut(Fx.prog(f.t, 0, 560))) * 1700f else 0f
        c.save(); c.translate(0f, rise)
        cable(c, true, f, on); cable(c, false, f, on)
        c.drawBitmap(base(f), 0f, 0f, null)
        val ky = if (f.wide) 360f else 246f
        val kr = if (f.wide) 92f else 55f
        val ks = if (f.wide) floatArrayOf(230f, 850f) else floatArrayOf(232f, 390f, 690f, 848f)
        ks.forEachIndexed { i, x -> knob(c, x, ky, kr, ((0.30f + 0.13f * i) + 0.35f * f.levelAgo(i * 70L) * (if (on) 1 else 0)).coerceIn(0f, 1f)) }
        light(c, W / 2, ky, on, lv)
        meters(c, f, on)
        footSwitch(c, 905f, 1738f, f.inIntro && f.t in (PRESS - 90)..(PRESS + 160))
        if (on) hole(c, v)
        val shut = when { f.inIntro -> 1 - Fx.easeInOut(Fx.prog(f.t, PRESS, OPEN)); f.inEnd -> Fx.easeOut(Fx.prog(f.t, f.endStart, f.endStart + 380)); else -> 0f }
        if (shut > 0.002f) {
            c.save(); c.clipPath(Path().apply { addRoundRect(v, screenRadius, screenRadius, Path.Direction.CW) })
            val hh = v.height() / 2 * shut
            c.drawRect(v.left, v.top, v.right, v.top + hh, Fx.fill(tape)); c.drawRect(v.left, v.bottom - hh, v.right, v.bottom, Fx.fill(tape))
            c.restore()
            if (shut > 0.97f) card(c, f, v)
        }
        c.restore()
        if (f.showCaption && !f.wide) tapeStrip(c, f.caption, W / 2, 82f, 1000f, min(52f, Fx.fitSize(f.caption, 880f, 52f, Fx.casual)), -1.2f, 5)
        if (f.showCaption && f.wide) tapeStrip(c, f.caption, W / 2, v.top - 95, 860f, 52f, -1.2f, 5)
        if (f.burst && f.rapid) {
            val p = Fx.easeBack(Fx.prog(f.cutT, 0, 240))
            c.save(); c.scale(p, p, v.centerX(), v.centerY())
            tapeStrip(c, f.hype, v.centerX(), v.centerY(), 860f, 96f, -4f, f.cut)
            c.restore()
        }
    }

    private fun card(c: Canvas, f: Frame, v: RectF) {
        val intro = f.inIntro
        val w = v.width().toInt() - 90
        val head = Fx.layout(f.title, w, min(104f, Fx.fitSize(f.title.split(" ").maxByOrNull { it.length } ?: "", w.toFloat(), 104f, Fx.black)), mix(color(f), Color.BLACK, 0.12f), Fx.black)
        val sub = if (intro) f.tagline else f.endText
        var size = 50f
        // Links stay on one line each so they can be read.
        sub.lines().forEach { size = min(size, Fx.fitSize(if (!it.trim().contains(' ')) it else "", w.toFloat(), 50f, Fx.bold)) }
        val body = Fx.layout(sub, w, size, marker, Fx.bold)
        val total = head.height + 34 + body.height
        val y = v.centerY() - total / 2f
        Fx.drawLayout(c, head, v.left + 45, y)
        Fx.drawLayout(c, body, v.left + 45, y + head.height + 34)
    }

    override fun drawPopup(c: Canvas, f: Frame) {
        val p = popIn(f)
        if (p <= 0.01f) return
        val v = view(f)
        // Sits on the name plate, so the app's own controls stay in view.
        val cy = if (f.wide) v.bottom + 90 else v.bottom + 62
        c.save(); c.scale(p, p, W / 2, cy)
        tapeStrip(c, f.popup, W / 2, cy, 900f, 60f, if (f.popup.hashCode() % 2 == 0) -2.2f else 1.8f, f.popup.hashCode())
        c.restore()
    }
}
