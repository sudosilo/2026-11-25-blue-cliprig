package com.sudosilo.cliprig

// BLUE PHONE EDIT: every line ClipRig writes on a clip, editable in one place.
// The montage drops these lines onto the cuts on its own.

import android.view.View
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PunchScreen(private val act: AppCompatActivity) {
    private lateinit var punch: android.widget.EditText
    private lateinit var caps: android.widget.EditText
    private lateinit var tag: android.widget.EditText

    fun build(): View {
        val scroll = ScrollView(act)
        val c = act.column(16)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, act.dp(130))
        c.add(act.infoLabel("Punchlines", "The big shout on each cut, like Wow that was close. One per line. ClipRig picks where each one lands. Leave it empty to use the look's built in shouts."))
        punch = act.field("one punchline per line", Store.punchlines.joinToString("\n"), true).apply { minLines = 8 }
        c.add(punch, 6)
        c.add(act.infoLabel("Shout order", "Random bucket mixes your punchlines with the game's pop up lines and drops them anywhere. In order uses your punchlines top to bottom, one per shout."), 16)
        val modes = listOf("Random", "In order")
        c.add(act.picker(listOf("Random bucket", "In order, top to bottom"), modes.indexOf(Store.shoutMode).coerceAtLeast(0)) { Store.shoutMode = modes[it] }, 6)
        c.add(act.infoLabel("Shouts per ad", "How many cuts get a shout. Every cut means one shout on each cut. A lower number spreads them out evenly."), 16)
        val row = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = android.view.Gravity.CENTER_VERTICAL }
        val count = act.label("", 18f, INK, true).apply { gravity = android.view.Gravity.CENTER }
        fun show() { count.text = if (Store.shoutCount <= 0) "Every cut" else "${Store.shoutCount} shouts" }
        show()
        row.addView(act.blueButton("-", false) { Store.shoutCount = (Store.shoutCount - 1).coerceAtLeast(0); show() }, android.widget.LinearLayout.LayoutParams(act.dp(64), act.dp(52)))
        row.addView(count, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(act.blueButton("+") { Store.shoutCount = (Store.shoutCount + 1).coerceAtMost(30); show() }, android.widget.LinearLayout.LayoutParams(act.dp(64), act.dp(52)))
        c.add(row, 6)
        c.add(act.infoLabel("Captions", "The line across the top of a clip, for games with no captions of their own. One per line."), 16)
        caps = act.field("one caption per line", Store.defaultCaptions.joinToString("\n"), true).apply { minLines = 6 }
        c.add(caps, 6)
        c.add(act.infoLabel("Intro line", "The sentence on the opening screen, for games with no intro line of their own."), 16)
        tag = act.field("intro line", Store.defaultTagline)
        c.add(tag, 6)
        c.add(act.label("Each game's own lines are under More, Games and apps. Tap a name to change them.", 13f, MUTED), 12)
        c.add(act.blueButton("Save") {
            Store.punchlines = punch.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            Store.defaultCaptions = caps.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            Store.defaultTagline = tag.text.toString().trim()
            Toast.makeText(act, "Saved. New clips use these lines.", Toast.LENGTH_LONG).show()
        }, 16, act.dp(56))
        scroll.addView(c)
        return scroll
    }

    fun refresh() {
        if (!::punch.isInitialized) return
        punch.setText(Store.punchlines.joinToString("\n"))
        caps.setText(Store.defaultCaptions.joinToString("\n"))
        tag.setText(Store.defaultTagline)
    }
}
