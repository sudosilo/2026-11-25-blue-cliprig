package com.sudosilo.cliprig

// R_BLUE PHONE EDIT: Showcase theme. Light store style ad look that takes each game's own
// color, opens on a title splash, and closes on a store card with the other stores as chips.

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min

object Showcase {
    fun tint(color: Int, amount: Float): Int {
        val a = Fx.clamp01(amount)
        return Color.rgb(
            (255 + (Color.red(color) - 255) * a).toInt(),
            (255 + (Color.green(color) - 255) * a).toInt(),
            (255 + (Color.blue(color) - 255) * a).toInt()
        )
    }

    fun shade(color: Int, f: Float): Int =
        Color.rgb((Color.red(color) * f).toInt(), (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt())

    fun withAlpha(color: Int, a: Float): Int = Color.argb((255 * Fx.clamp01(a)).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    fun rings(c: Canvas, r: RectF, color: Int) {
        c.save(); c.clipRect(r)
        val p = Fx.stroke(withAlpha(color, 0.16f), 6f)
        val cx = r.right - r.width() * 0.15f
        val cy = r.top + r.height() * 0.2f
        var rad = 60f
        while (rad < max(r.width(), r.height()) * 1.3f) { c.drawCircle(cx, cy, rad, p); rad += 70f }
        c.restore()
    }

    // A centered row of rounded store chips. Shrinks the type until the row fits.
    fun chips(c: Canvas, names: List<String>, cx: Float, cy: Float, start: Float, accent: Int, maxW: Float) {
        if (names.isEmpty()) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fx.bold }
        var size = start
        fun total(): Float { p.textSize = size; return names.sumOf { (p.measureText(it) + size * 1.4f).toDouble() }.toFloat() + (names.size - 1) * size * 0.5f }
        while (size > 20f && total() > maxW) size -= 2f
        var x = cx - total() / 2
        val h = size * 1.9f
        names.forEach { n ->
            val w = p.measureText(n) + size * 1.4f
            val r = RectF(x, cy - h / 2, x + w, cy + h / 2)
            c.drawRoundRect(r, h / 2, h / 2, Fx.fill(Color.WHITE))
            c.drawRoundRect(r, h / 2, h / 2, Fx.stroke(tint(accent, 0.55f), 4f))
            Fx.text(c, n, r.centerX(), cy + size * 0.36f, size, shade(accent, 0.8f), Fx.bold)
            x += w + size * 0.5f
        }
    }

    data class End(val lead: String, val addr: String, val others: List<String>)

    fun parseEnd(s: String): End? {
        val lines = s.split("\n").map { it.trim() }
        val first = lines.firstOrNull() ?: return null
        if (!first.startsWith("Get it on ")) return null
        val others = lines.getOrNull(2)?.removePrefix("also on ")?.split("·")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        return End(first.removePrefix("Get it on ").trim(), lines.getOrNull(1) ?: "", others)
    }
}

object ShowcaseTheme : Theme("showcase", "Showcase", "Light store ad look in each game's own color, with a store end card") {
    override val introMs = 1800L
    override val screen = RectF(90f, 220f, 990f, 220f + 900f * 16 / 9)
    override val screenRadius = 44f
    override val hype = listOf("Clean", "Big move", "Nailed it", "Again", "Too easy", "Watch this")

    override fun videoRect(f: Frame): RectF {
        if (f.t < 1100) return RectF()
        val p = Fx.easeBack(Fx.prog(f.t, 1100, 1650))
        val s = Fx.lerp(0.55f, 1f, p)
        return Fx.scaleRect(screen, s, s)
    }

    private fun background(c: Canvas, accent: Int) {
        c.drawColor(R_PAPER)
        c.drawRect(0f, 0f, W, H, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H * 0.5f, Showcase.tint(accent, 0.2f), R_PAPER, Shader.TileMode.CLAMP)
        })
    }

    private fun header(c: Canvas, f: Frame) {
        val name = f.title.ifBlank { "Game" }
        Fx.text(c, name, W / 2, 140f, Fx.fitSize(name, W - 180, 92f, Fx.black), R_INK, Fx.black)
        c.drawRoundRect(RectF(W / 2 - 60, 166f, W / 2 + 60, 178f), 6f, 6f, Fx.fill(f.accent))
    }

    private fun footer(c: Canvas, f: Frame) {
        val e = Showcase.parseEnd(f.endText)
        if (e != null) Showcase.chips(c, listOf(e.lead) + e.others, W / 2, H - 46f, 34f, f.accent, W - 120)
        else if (f.tagline.isNotBlank()) Fx.text(c, f.tagline, W / 2, H - 46f, Fx.fitSize(f.tagline, W - 120, 36f, Fx.bold), R_MUTED, Fx.bold)
    }

    private fun pill(c: Canvas, s: String, cy: Float, size: Float, bg: Int, fg: Int, maxW: Int = 820) {
        val l = Fx.layout(s, maxW, size, fg, Fx.black)
        var wMax = 0f; for (i in 0 until l.lineCount) wMax = max(wMax, l.getLineWidth(i))
        val padX = size * 0.8f; val padY = size * 0.45f
        val r = RectF(W / 2 - wMax / 2 - padX, cy - l.height / 2f - padY, W / 2 + wMax / 2 + padX, cy + l.height / 2f + padY)
        c.drawRoundRect(RectF(r).apply { offset(0f, 8f) }, r.height() / 2, r.height() / 2, Fx.fill(0x33000000))
        c.drawRoundRect(r, min(r.height() / 2, 60f), min(r.height() / 2, 60f), Fx.fill(bg))
        Fx.drawLayout(c, l, W / 2 - maxW / 2f, cy - l.height / 2f)
    }

    private fun intro(c: Canvas, f: Frame) {
        val grow = Fx.easeOut(Fx.prog(f.t, 0, 650))
        val fade = 1 - Fx.prog(f.t, 1150, 1500)
        val r = Fx.lerp(40f, H * 1.1f, grow)
        c.drawCircle(W / 2, H * 0.45f, r, Fx.fill(Showcase.withAlpha(f.accent, fade)))
        if (fade > 0.02f) {
            c.save()
            val pop = Fx.easeBack(Fx.prog(f.t, 220, 620))
            c.scale(pop, pop, W / 2, H * 0.42f)
            val name = f.title.ifBlank { "Game" }
            Fx.text(c, name, W / 2, H * 0.43f, Fx.fitSize(name, W - 140, 170f, Fx.black), Showcase.withAlpha(Color.WHITE, fade), Fx.black)
            c.restore()
            if (f.tagline.isNotBlank()) {
                val tp = Fx.prog(f.t, 450, 800)
                val l = Fx.layout(f.tagline, 860, 50f, Showcase.withAlpha(Color.WHITE, tp * fade), Fx.bold)
                Fx.drawLayout(c, l, W / 2 - 430, H * 0.48f + (1 - Fx.easeOut(tp)) * 40)
            }
        }
    }

    private fun endCard(c: Canvas, f: Frame) {
        val p = Fx.easeOut(Fx.prog(f.t, f.endStart, f.endStart + 450))
        c.drawRoundRect(screen, screenRadius, screenRadius, Fx.fill(Showcase.withAlpha(Showcase.tint(f.accent, 0.12f), 0.94f * p)))
        val e = Showcase.parseEnd(f.endText)
        val cy = screen.centerY() + (1 - p) * 120
        c.save()
        val card = RectF(screen.left + 50, cy - 430, screen.right - 50, cy + 430)
        c.drawRoundRect(RectF(card).apply { offset(0f, 14f) }, 50f, 50f, Fx.fill(Showcase.withAlpha(Color.BLACK, 0.12f * p)))
        c.drawRoundRect(card, 50f, 50f, Fx.fill(Showcase.withAlpha(Color.WHITE, p)))
        if (e == null) {
            val l = Fx.layout(f.endText, (card.width() - 100).toInt(), 64f, Showcase.withAlpha(R_INK, p), Fx.black)
            Fx.drawLayout(c, l, card.left + 50, card.centerY() - l.height / 2f)
            c.restore(); return
        }
        Fx.text(c, "GET IT ON", W / 2, card.top + 130, 44f, Showcase.withAlpha(R_MUTED, p), Fx.bold)
        val bw = card.width() - 120
        val b = RectF(W / 2 - bw / 2, card.top + 175, W / 2 + bw / 2, card.top + 345)
        val sc = Fx.easeBack(Fx.prog(f.t, f.endStart + 200, f.endStart + 600))
        c.save(); c.scale(sc, sc, b.centerX(), b.centerY())
        c.drawRoundRect(RectF(b).apply { offset(0f, 10f) }, 85f, 85f, Fx.fill(Showcase.shade(f.accent, 0.7f)))
        c.drawRoundRect(b, 85f, 85f, Fx.fill(f.accent))
        Fx.text(c, e.lead, b.centerX(), b.centerY() + 32, Fx.fitSize(e.lead, bw - 80, 96f, Fx.black), Color.WHITE, Fx.black)
        c.restore()
        if (e.addr.isNotBlank()) Fx.text(c, e.addr, W / 2, b.bottom + 90, Fx.fitSize(e.addr, card.width() - 80, 44f, Fx.bold), Showcase.withAlpha(R_INK, p), Fx.bold)
        if (e.others.isNotEmpty()) {
            Fx.text(c, "also on", W / 2, b.bottom + 220, 38f, Showcase.withAlpha(R_MUTED, p), Fx.bold)
            Showcase.chips(c, e.others, W / 2, b.bottom + 300, 40f, f.accent, card.width() - 60)
        }
        c.restore()
    }

    override fun draw(c: Canvas, f: Frame) {
        background(c, f.accent)
        if (f.t < 1100) {
            header(c, f)
            intro(c, f)
            footer(c, f)
            return
        }
        header(c, f)
        val vr = videoRect(f)
        c.drawRoundRect(RectF(vr).apply { offset(0f, 18f) }, screenRadius, screenRadius, Fx.fill(0x2A000000))
        c.drawRoundRect(RectF(vr).apply { inset(-10f, -10f) }, screenRadius + 10, screenRadius + 10, Fx.fill(Color.WHITE))
        hole(c, vr)
        if (f.inIntro) intro(c, f)
        footer(c, f)
        if (f.showCaption) {
            val cy = if (f.captionStyle == "Bottom") screen.bottom - 120 else screen.top + 110
            pill(c, f.caption, cy, 50f, Showcase.withAlpha(Color.WHITE, 0.95f), R_INK)
        }
        if (f.rapid && f.cut > 0 && f.cutT < 200) {
            c.drawRoundRect(screen, screenRadius, screenRadius, Fx.fill(Color.argb((170 * (1 - f.cutT / 200f)).toInt(), 255, 255, 255)))
        }
        if (f.burst) {
            val p = Fx.easeBack(Fx.prog(f.cutT, 0, 260)) * (1 - Fx.prog(f.cutT, 520, 650))
            if (p > 0.01f) {
                c.save(); c.scale(p, p, W / 2, screen.centerY())
                pill(c, f.hype, screen.centerY(), 96f, f.accent, Color.WHITE)
                c.restore()
            }
        }
        if (f.inEnd) endCard(c, f)
    }

    override fun drawPopup(c: Canvas, f: Frame) {
        val p = popIn(f)
        if (p <= 0.01f) return
        val cy = screen.bottom - 220
        c.save(); c.scale(p, p, W / 2, cy)
        pill(c, f.popup, cy, 54f, f.accent, Color.WHITE)
        c.restore()
    }
}
