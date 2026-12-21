package com.sudosilo.cliprig

// BLUE PHONE EDIT: draws a soft dot under each finger while recording, so people watching the
// clip can see what is being tapped, turned and dragged.

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

class TouchDots(ctx: Context) : View(ctx) {
    private class Ring(val x: Float, val y: Float, val at: Long)
    private val fingers = HashMap<Int, FloatArray>()
    private val rings = ArrayList<Ring>()
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init { isClickable = false; isFocusable = false }

    fun feed(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                fingers[e.getPointerId(i)] = floatArrayOf(e.getX(i), e.getY(i))
                rings.add(Ring(e.getX(i), e.getY(i), SystemClock.uptimeMillis()))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) fingers[e.getPointerId(i)]?.let { it[0] = e.getX(i); it[1] = e.getY(i) }
            MotionEvent.ACTION_POINTER_UP -> fingers.remove(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> fingers.clear()
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        rings.removeAll { now - it.at > 420 }
        for (r in rings) {
            val p = (now - r.at) / 420f
            line.strokeWidth = 4 * d * (1 - p) + 1
            line.color = Color.argb((210 * (1 - p)).toInt(), 30, 107, 255)
            c.drawCircle(r.x, r.y, (18 + 34 * p) * d, line)
        }
        for (f in fingers.values) {
            fill.color = Color.argb(120, 255, 255, 255); c.drawCircle(f[0], f[1], 19 * d, fill)
            line.strokeWidth = 2.5f * d; line.color = Color.argb(230, 30, 107, 255); c.drawCircle(f[0], f[1], 19 * d, line)
        }
        if (rings.isNotEmpty()) postInvalidateOnAnimation()
    }
}

// BLUE PHONE EDIT: Android only hands the recorder a new picture when the screen changes. On an app
// that sits still, the recording dropped to a few frames a second and the clip looks stuttered.
// This speck changes every frame, so the recording stays smooth.
class Heartbeat(ctx: Context) : View(ctx) {
    private var odd = false
    override fun onDraw(c: Canvas) {
        odd = !odd
        c.drawColor(if (odd) 0x01000000 else 0x02000000)
        postInvalidateOnAnimation()
    }
}
