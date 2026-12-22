package com.sudosilo.cliprig

// BLUE PHONE EDIT: the front camera in a round window while an app records, so clips show the
// player's reaction. Drag it anywhere, tap it to change its size. It is picture only, no microphone.

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class FaceCam(private val act: AppCompatActivity) : FrameLayout(act) {
    private val sizes = intArrayOf(112, 150, 196)
    private val preview = PreviewView(act).apply {
        // This mode draws like a normal view, so it can be cut round and moved around.
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }
    private fun side() = act.dp(sizes[Store.faceSize.coerceIn(0, 2)])

    init {
        contentDescription = "Player camera"
        setBackgroundColor(Color.BLACK)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height)
        }
        clipToOutline = true
        addView(preview, LayoutParams(-1, -1))
        foreground = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(act.dp(4), 0xFF1E6BFF.toInt()) }
        var dx = 0f; var dy = 0f; var sx = 0f; var sy = 0f; var moved = false
        setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = x; sy = y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx; val my = e.rawY - dy
                    if (moved || mx * mx + my * my > 400) { moved = true; place(sx + mx, sy + my) }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val cx = x + width / 2f; val cy = y + height / 2f
                        Store.faceSize = (Store.faceSize + 1) % sizes.size
                        layoutParams = layoutParams.apply { width = side(); height = side() }
                        place(cx - side() / 2f, cy - side() / 2f)
                    }
                    val r = room()
                    Store.faceX = if (r[0] > 0) x / r[0] else 0f
                    Store.faceY = if (r[1] > 0) y / r[1] else 0f
                }
            }
            true
        }
    }

    // How far the window can go. Clips keep the top of a tall screen, so it stays inside that part.
    private fun room(): FloatArray {
        val p = parent as? View ?: return floatArrayOf(0f, 0f)
        val kept = if (p.height > p.width && Store.framing != "Fit") minOf(p.height.toFloat(), p.width * 16f / 9f) else p.height.toFloat()
        return floatArrayOf((p.width - side()).toFloat().coerceAtLeast(0f), (kept - side()).coerceAtLeast(0f))
    }

    private fun place(nx: Float, ny: Float) {
        val r = room()
        x = nx.coerceIn(0f, r[0]); y = ny.coerceIn(0f, r[1])
    }

    fun attach(root: FrameLayout) {
        root.addView(this, LayoutParams(side(), side()))
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) room().let { place(Store.faceX * it[0], Store.faceY * it[1]) }
        }
        val wait = ProcessCameraProvider.getInstance(act)
        wait.addListener({
            runCatching {
                val p = wait.get()
                val picture = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
                p.unbindAll()
                p.bindToLifecycle(act, CameraSelector.DEFAULT_FRONT_CAMERA, picture)
            }.onFailure {
                android.util.Log.w("cliprig", "front camera did not open", it)
                visibility = View.GONE
                Toast.makeText(act, "The front camera did not open, recording without it", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(act))
    }

    fun covers(ev: MotionEvent): Boolean =
        visibility == View.VISIBLE && ev.x >= x && ev.x < x + width && ev.y >= y && ev.y < y + height
}
