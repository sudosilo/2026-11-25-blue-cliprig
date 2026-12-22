@file:Suppress("PackageDirectoryMismatch")
package com.sudosilo.cliprig.desk

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.sudosilo.cliprig.Frame
import com.sudosilo.cliprig.H
import com.sudosilo.cliprig.Levels
import com.sudosilo.cliprig.Theme
import com.sudosilo.cliprig.W

/** The same moments the phone app's picture test draws, side by side. */
object Shots {
    fun sheet(theme: Theme): Bitmap {
        val lv = Levels(40, FloatArray(600) { kotlin.math.abs(kotlin.math.sin(it * 0.35f)) * (0.4f + 0.6f * (it % 12) / 12f) })
        val i0 = theme.introMs; val total = i0 + 15000
        val times = listOf(300L, i0 / 2 + 200, i0 - 250, i0 + 80, i0 + 3100, i0 + 7500, total - 900)
        val sheet = Bitmap.createBitmap((W / 4 * times.size).toInt(), (H / 4).toInt(), Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet)
        times.forEachIndexed { i, t ->
            val body = (t - i0).coerceAtLeast(0)
            val cut = if (t < i0) -1 else (body / 3000).toInt()
            val f = Frame(t, total, i0, cut, if (t < i0) t else body - cut * 3000, true, "this run was unreal", theme.hype[cut.coerceAtLeast(0) % theme.hype.size],
                "Ascend", "play it at\nsudosilo.itch.io", true, "Top", 1f, "Jump higher than your problems", if (i == 5) "Built on a phone in the desert" else "", 900, 2000, levels = lv)
            val bmp = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.MAGENTA)
            c.drawRect(theme.videoRect(f), Paint().apply { color = 0xFF33AA55.toInt() })
            val layer = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888)
            theme.draw(Canvas(layer), f)
            if (f.popup.isNotBlank()) theme.drawPopup(Canvas(layer), f)
            c.drawBitmap(layer, 0f, 0f, null)
            sc.drawInto(bmp, RectF(i * W / 4, 0f, (i + 1) * W / 4, H / 4))
        }
        return sheet
    }
}
