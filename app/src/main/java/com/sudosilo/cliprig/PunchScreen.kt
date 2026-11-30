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
        c.add(act.infoLabel("Captions", "The line across the top of a clip, for games with no captions of their own. One per line."), 16)
        caps = act.field("one caption per line", Store.defaultCaptions.joinToString("\n"), true).apply { minLines = 6 }
        c.add(caps, 6)
        c.add(act.infoLabel("Intro line", "The sentence on the opening screen, for games with no intro line of their own."), 16)
        tag = act.field("intro line", Store.defaultTagline)
        c.add(tag, 6)
        c.add(act.label("Each game's own captions, pop up lines and intro line are in Games, under Edit.", 13f, MUTED), 12)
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
