package com.sudosilo.cliprig

// BLUE PHONE EDIT: TV Wall look from the TV Wall app. The gameplay spans a wall of TV sets,
// old wood cabinets or thin modern panels, with a few sets off air on each cut.

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object TvWallTheme : Theme("tvwall", "TV Wall", "The gameplay spans a wall of TV sets, wood cabinets or modern panels") {
    override val screen = RectF(0f, 0f, W, H)
    override fun videoRect(f: Frame) = RectF(screen)

    private val wall = 0xFF2A2119.toInt()
    private val wood = 0xFF7A4E2A.toInt()
    private val woodDark = 0xFF4E301A.toInt()
    private val bars = intArrayOf(0xFFC0C0C0.toInt(), 0xFFC0C000.toInt(), 0xFF00C0C0.toInt(), 0xFF00C000.toInt(),
        0xFFC000C0.toInt(), 0xFFC00000.toInt(), 0xFF0000C0.toInt())

    private fun grid(): Pair<Int, Int> {
        val n = Store.tvWallSize.coerceIn(1, 400)
        val cols = max(1, sqrt(n * W * 3.0 / (H * 4.0)).roundToInt())
        val rows = max(1, ceil(n / cols.toDouble()).toInt())
        return cols to rows
    }

    private fun screens(): List<RectF> {
        val (cols, rows) = grid()
        val cw = W / cols; val ch = H / rows
        val modern = Store.tvWallStyle == "Modern"
        val out = ArrayList<RectF>(cols * rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val x = c * cw; val y = r * ch
            out.add(if (modern) RectF(x + cw * 0.035f, y + ch * 0.05f, x + cw * 0.965f, y + ch * 0.95f)
            else RectF(x + cw * 0.09f, y + ch * 0.11f, x + cw * 0.74f, y + ch * 0.86f))
        }
        return out
    }

    private fun cabinets(c: Canvas, list: List<RectF>) {
        val (cols, rows) = grid()
        val cw = W / cols; val ch = H / rows
        val modern = Store.tvWallStyle == "Modern"
        c.drawColor(wall)
        for (r in 0 until rows) for (col in 0 until cols) {
            val x = col * cw; val y = r * ch
            val box = RectF(x + cw * 0.02f, y + ch * 0.03f, x + cw * 0.98f, y + ch * 0.97f)
            val rad = min(cw, ch) * (if (modern) 0.02f else 0.08f)
            if (modern) {
                c.drawRoundRect(box, rad, rad, Fx.fill(0xFF0D0D10.toInt()))
            } else {
                c.drawRoundRect(box, rad, rad, Fx.fill(woodDark))
                c.drawRoundRect(RectF(box).apply { inset(cw * 0.015f, ch * 0.02f) }, rad, rad, Fx.fill(wood))
                val kx = x + cw * 0.86f
                val kr = min(cw, ch) * 0.055f
                c.drawCircle(kx, y + ch * 0.30f, kr, Fx.fill(0xFF2B2B2B.toInt()))
                c.drawCircle(kx, y + ch * 0.52f, kr, Fx.fill(0xFF2B2B2B.toInt()))
                for (i in 0 until 4) c.drawRect(kx - kr, y + ch * (0.66f + i * 0.045f), kx + kr, y + ch * (0.68f + i * 0.045f), Fx.fill(woodDark))
            }
        }
        val sr = if (modern) 2f else min(W / cols, H / rows) * 0.06f
        list.forEach { hole(c, it, sr) }
    }

    private fun scanlines(c: Canvas, list: List<RectF>) {
        if (Store.tvWallStyle == "Modern") return
        val p = Fx.fill(0x22000000)
        list.forEach { s -> var y = s.top; while (y < s.bottom) { c.drawRect(s.left, y, s.right, min(s.bottom, y + 2f), p); y += 6f } }
    }

    // A few sets go off air on each cut: color bars or one solid color.
    private fun offAir(c: Canvas, list: List<RectF>, cut: Int) {
        if (list.size < 4) return
        val k = max(1, list.size / 7)
        var seed = cut * 7919 + 17
        repeat(k) { n ->
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val s = list[seed % list.size]
            if ((seed shr 8) % 2 == 0) {
                val bw = s.width() / bars.size
                bars.forEachIndexed { i, col -> c.drawRect(s.left + i * bw, s.top, s.left + (i + 1) * bw + 1, s.bottom - s.height() * 0.28f, Fx.fill(col)) }
                c.drawRect(s.left, s.bottom - s.height() * 0.28f, s.right, s.bottom, Fx.fill(0xFF101010.toInt()))
            } else {
                c.drawRect(s, Fx.fill(Color.HSVToColor(floatArrayOf(((seed shr 4) % 360).toFloat(), 0.8f, 0.9f))))
            }
        }
    }

    private fun box(c: Canvas, s: String, size: Float, bg: Int, cy: Float) {
        val l = Fx.layout(s, 900, size, Color.WHITE, Fx.bold)
        var wMax = 0f; for (i in 0 until l.lineCount) wMax = max(wMax, l.getLineWidth(i))
        val pad = size * 0.45f
        val r = RectF(W / 2 - wMax / 2 - pad, cy - l.height / 2f - pad, W / 2 + wMax / 2 + pad, cy + l.height / 2f + pad)
        c.drawRoundRect(r, size * 0.4f, size * 0.4f, Fx.fill(bg))
        Fx.drawLayout(c, l, W / 2 - 450f, cy - l.height / 2f)
    }

    override fun draw(c: Canvas, f: Frame) {
        val list = screens()
        cabinets(c, list)
        scanlines(c, list)
        offAir(c, list, f.cut)
        when {
            f.cards && f.t < 1600 && f.title.isNotBlank() -> {
                box(c, f.title, 92f, 0xF02A2119.toInt(), H / 2)
                if (f.tagline.isNotBlank()) box(c, f.tagline, 52f, 0xF07A4E2A.toInt(), H / 2 + 190)
            }
            f.inEnd -> box(c, f.endText, 62f, 0xF02A2119.toInt(), H / 2)
            f.showCaption -> box(c, f.caption, 64f, 0xF07A4E2A.toInt(), if (f.captionStyle == "Bottom") H * 0.81f else H * 0.19f)
        }
        if (f.burst && f.rapid && (!f.cards || f.t >= 1600)) {
            val p = Fx.easeBack(Fx.prog(f.cutT, 0, 260))
            c.save(); c.scale(p, p, W / 2, H * 0.5f)
            Fx.text(c, f.hype, W / 2, H * 0.52f, 120f, Color.WHITE, Fx.black, outline = 0xFF7A4E2A.toInt(), outlineW = 22f)
            c.restore()
        }
    }
}
