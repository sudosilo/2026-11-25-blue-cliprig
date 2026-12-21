package com.sudosilo.cliprig

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView

// Fixed colors used inside rendered clips and posters.
const val R_BLUE = 0xFF1E6BFF.toInt()
const val R_BLUE_DARK = 0xFF0F4FCC.toInt()
const val R_BLUE_SOFT = 0xFFE8F0FF.toInt()
const val R_INK = 0xFF1A2233.toInt()
const val R_MUTED = 0xFF5B6478.toInt()
const val R_PAPER = 0xFFF7F9FC.toInt()

// BLUE PHONE EDIT: app screen colors follow the Look setting: Light, Dark or Neon.
object UiMode {
    @JvmStatic var look = "Light"
    val dark: Boolean get() = look != "Light"
    val neon: Boolean get() = look == "Neon"
}
private fun pick(light: Long, dark: Long, neon: Long): Int = (if (UiMode.neon) neon else if (UiMode.dark) dark else light).toInt()
val BLUE: Int get() = pick(0xFF5E86C6, 0xFF6F9BEA, 0xFF00E5FF)
val BLUE_DARK: Int get() = pick(0xFF3F64A3, 0xFF9DBDF5, 0xFF7CF9FF)
val BLUE_SOFT: Int get() = pick(0xFFE3EAF4, 0xFF1C2740, 0xFF062030)
val INK: Int get() = pick(0xFF263247, 0xFFE8ECF5, 0xFFCFFAFF)
val MUTED: Int get() = pick(0xFF6B778C, 0xFF9AA4B8, 0xFF5FA3B5)
val PAPER: Int get() = pick(0xFFEEF2F7, 0xFF0E1320, 0xFF05070D)
val CARD: Int get() = pick(0xFFFAFBFD, 0xFF172033, 0xFF090E1A)
val LINE: Int get() = pick(0xFFD5DEE9, 0xFF2A3550, 0xFF00B8D4)
val ON_BLUE: Int get() = if (UiMode.neon) 0xFF00E5FF.toInt() else Color.WHITE

private fun TextView.neonize(bold: Boolean) {
    if (!UiMode.neon) return
    setTypeface(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color); cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun Context.label(t: String, size: Float = 14f, color: Int = MUTED, bold: Boolean = false) = TextView(this).apply {
    text = t; textSize = size; setTextColor(color)
    if (bold) setTypeface(typeface, Typeface.BOLD)
    neonize(bold)
}

fun Context.blueButton(t: String, filled: Boolean = true, onClick: () -> Unit) = TextView(this).apply {
    text = t
    textSize = 16f
    gravity = Gravity.CENTER
    setTypeface(typeface, Typeface.BOLD)
    setTextColor(if (filled) ON_BLUE else BLUE)
    background = if (UiMode.neon) rounded(if (filled) 0x2200E5FF else CARD, dp(10).toFloat(), dp(2), BLUE)
    else if (filled) rounded(BLUE, dp(14).toFloat())
    else rounded(CARD, dp(14).toFloat(), dp(2), BLUE)
    if (UiMode.neon) setShadowLayer(14f, 0f, 0f, BLUE)
    neonize(true)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    isClickable = true
    setOnClickListener { onClick() }
}

fun Context.field(hint: String, value: String = "", multi: Boolean = false) = EditText(this).apply {
    this.hint = hint
    setText(value)
    textSize = 16f
    setTextColor(INK)
    background = rounded(CARD, dp(12).toFloat(), dp(1), LINE)
    setHintTextColor(MUTED)
    neonize(false)
    setPadding(dp(14), dp(12), dp(14), dp(12))
    if (multi) {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        gravity = Gravity.TOP or Gravity.START
        minLines = 5; maxLines = 5
        isVerticalScrollBarEnabled = true
    } else {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        isSingleLine = true
    }
}

// BLUE PHONE EDIT: a drop down now shows an arrow, so it looks like something you can tap.
private class PickerBox(private val box: GradientDrawable, color: Int, private val d: Float) : android.graphics.drawable.Drawable() {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = android.graphics.Paint.Style.STROKE; strokeWidth = 2.2f * d
        strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    override fun onBoundsChange(b: android.graphics.Rect) { box.bounds = b }
    override fun draw(c: android.graphics.Canvas) {
        box.draw(c)
        val x = bounds.right - 18 * d; val y = bounds.exactCenterY()
        c.drawLine(x - 5 * d, y - 2.5f * d, x, y + 2.5f * d, p); c.drawLine(x, y + 2.5f * d, x + 5 * d, y - 2.5f * d, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

fun Context.picker(options: List<String>, selected: Int, onPick: (Int) -> Unit): Spinner {
    val sp = Spinner(this)
    sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
    sp.background = PickerBox(rounded(CARD, dp(12).toFloat(), dp(1), LINE), MUTED, dp(1).toFloat())
    sp.setPadding(dp(4), 0, dp(22), 0)
    sp.minimumHeight = dp(48)
    if (selected in options.indices) sp.setSelection(selected, false)
    sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = onPick(pos)
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }
    return sp
}

fun Context.column(pad: Int = 16) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

fun ViewGroup.add(v: View, topGap: Int = 0, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT): View {
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
    lp.topMargin = (topGap * resources.displayMetrics.density).toInt()
    addView(v, lp)
    return v
}

// BLUE PHONE EDIT: a field label with an i button. Tapping i opens a short plain answer under it.
fun Context.infoLabel(t: String, info: String): android.widget.LinearLayout {
    val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
    val top = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.HORIZONTAL; isBaselineAligned = false
        gravity = android.view.Gravity.CENTER_VERTICAL
    }
    top.addView(label(t, 13f, MUTED, true), android.widget.LinearLayout.LayoutParams(0, -2, 1f))
    val answer = label(info, 14f, INK).apply {
        background = rounded(BLUE_SOFT, dp(12).toFloat())
        setPadding(dp(12), dp(10), dp(12), dp(10))
        visibility = android.view.View.GONE
    }
    val i = label("i", 11f, ON_BLUE, true).apply {
        gravity = android.view.Gravity.CENTER
        background = if (UiMode.neon) rounded(CARD, dp(10).toFloat(), dp(1), BLUE) else rounded(BLUE, dp(10).toFloat())
        setOnClickListener { answer.visibility = if (answer.visibility == android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE }
    }
    top.addView(i, android.widget.LinearLayout.LayoutParams(dp(20), dp(20)))
    box.addView(top)
    box.addView(answer, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    return box
}
