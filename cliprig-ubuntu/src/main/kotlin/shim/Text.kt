@file:Suppress("unused", "PackageDirectoryMismatch")
package android.text

// BLUE PHONE EDIT: Android's paragraph layout, wrapping words the same simple way.

import android.graphics.Canvas
import android.graphics.Paint

class TextPaint(flags: Int = 0) : Paint(flags)

abstract class Layout { enum class Alignment { ALIGN_NORMAL, ALIGN_CENTER } }

class StaticLayout private constructor(private val lines: List<Pair<String, Float>>, private val p: TextPaint, private val width: Int,
                                       private val align: Layout.Alignment, mult: Float) : Layout() {
    private val m = p.metrics()
    private val natural = m.descent - m.ascent
    private val step = natural * mult
    private val padTop = m.ascent - m.top
    val lineCount: Int get() = lines.size
    val height: Int = Math.round(padTop + step * (lines.size - 1) + natural + (m.bottom - m.descent))
    fun getLineWidth(i: Int) = lines[i].second

    fun draw(c: Canvas) {
        lines.forEachIndexed { i, (s, w) ->
            c.drawText(s, if (align == Layout.Alignment.ALIGN_CENTER) (width - w) / 2 else 0f, padTop - m.ascent + i * step, p)
        }
    }

    class Builder private constructor(private val s: String, private val p: TextPaint, private val w: Int) {
        private var a = Layout.Alignment.ALIGN_NORMAL
        private var mult = 1f
        fun setAlignment(x: Layout.Alignment) = apply { a = x }
        fun setLineSpacing(add: Float, m: Float) = apply { mult = m }

        fun build(): StaticLayout {
            val out = ArrayList<Pair<String, Float>>()
            for (para in s.split("\n")) {
                var line = ""
                fun push() { val t = line.trimEnd(); out.add(t to p.measureText(t)); line = "" }
                for (word in para.split(" ")) {
                    val next = if (line.isEmpty()) word else "$line $word"
                    if (p.measureText(next) <= w) { line = next; continue }
                    if (line.isNotEmpty()) push()
                    // A word wider than the box breaks wherever it has to.
                    var rest = word
                    while (rest.length > 1 && p.measureText(rest) > w) {
                        var n = rest.length - 1
                        while (n > 1 && p.measureText(rest.take(n)) > w) n--
                        line = rest.take(n); push(); rest = rest.drop(n)
                    }
                    line = rest
                }
                push()
            }
            return StaticLayout(out, p, w, a, mult)
        }

        companion object {
            @JvmStatic fun obtain(s: CharSequence, from: Int, to: Int, p: TextPaint, w: Int) = Builder(s.substring(from, to), p, w)
        }
    }
}
