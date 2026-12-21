package com.sudosilo.cliprig

// BLUE PHONE EDIT: Ad kit tab. The seven store games with their store links, poster preview
// and export, store text for each listing, and one tap hand off to Games and Footer ads.

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdKitScreen(private val act: AppCompatActivity) {

    private lateinit var preview: ImageView
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var sizeButton: TextView
    private var games = mutableListOf<KitGame>()
    private var selectedId = ""
    private var square = false
    private var busy = false
    private val heroes = mutableMapOf<String, Bitmap?>()

    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_LONG).show()

    fun copy(text: String, msg: String) {
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("store text", text))
        toast(msg)
    }

    private fun row(vararg pairs: Pair<String, () -> Unit>, filled: Boolean = true): LinearLayout {
        val r = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        pairs.forEachIndexed { i, (t, fn) ->
            r.addView(act.blueButton(t, filled && i == 0) { fn() }.apply { textSize = 14f },
                LinearLayout.LayoutParams(0, act.dp(50), 1f).apply {
                    if (i > 0) leftMargin = act.dp(6)
                    if (i < pairs.size - 1) rightMargin = act.dp(6)
                })
        }
        return r
    }

    fun build(): View {
        val scroll = ScrollView(act)
        val c = act.column(16)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, act.dp(130))

        c.add(act.label("Poster preview, tap a game below to switch", 13f, MUTED, true))
        preview = ImageView(act).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(CARD, act.dp(16).toFloat(), act.dp(1), LINE)
            setPadding(act.dp(8), act.dp(8), act.dp(8), act.dp(8))
        }
        c.add(preview, 6, act.dp(380))
        val r0 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        sizeButton = act.blueButton("Show square", false) { square = !square; showPreview() }.apply { textSize = 14f }
        r0.addView(sizeButton, LinearLayout.LayoutParams(0, act.dp(50), 1f).apply { rightMargin = act.dp(6) })
        r0.addView(act.blueButton("Save this poster") { saveOne() }.apply { textSize = 14f },
            LinearLayout.LayoutParams(0, act.dp(50), 1f).apply { leftMargin = act.dp(6) })
        c.add(r0, 8)

        c.add(act.label("Lead store on end cards and posters", 13f, MUTED, true), 18)
        c.add(act.picker(AdKit.STORES, AdKit.STORES.indexOf(Store.kitLead).coerceAtLeast(0)) {
            Store.kitLead = AdKit.STORES[it]; showPreview()
        }, 6)
        c.add(act.label("Look for store versions", 13f, MUTED, true), 14)
        val looks = ThemeBook.all
        c.add(act.picker(looks.map { it.label }, looks.indexOfFirst { it.id == Store.kitTheme }.coerceAtLeast(0)) {
            Store.kitTheme = looks[it].id
        }, 6)
        val cards = CheckBox(act).apply {
            text = "New clips of these games end on a store card"
            isChecked = Store.kitCards; setTextColor(INK)
            setOnCheckedChangeListener { _, v -> Store.kitCards = v }
        }
        c.add(cards, 10)

        c.add(row("Make every poster" to { makeAll() }), 10)
        c.add(row("Load into Games" to { loadGames() }, "Add to footer ads" to { toFooter() }, filled = false), 8)
        status = act.label("", 14f, BLUE_DARK, true).apply { visibility = View.GONE }
        c.add(status, 8)
        c.add(act.label("Open any clip of these games in the Library and tap Make store versions to get one copy per store.", 13f, MUTED), 10)

        list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        c.add(list, 12)
        scroll.addView(c)
        return scroll
    }

    fun refresh() {
        games = AdKit.games()
        if (games.none { it.id == selectedId }) selectedId = games.firstOrNull()?.id ?: ""
        drawList()
        showPreview()
    }

    private fun selected(): KitGame? = games.firstOrNull { it.id == selectedId }

    private suspend fun heroFor(g: KitGame): Bitmap? {
        if (heroes.containsKey(g.id)) return heroes[g.id]
        val b = withContext(Dispatchers.IO) { AdKit.hero(act, g) }
        heroes[g.id] = b
        return b
    }

    private fun showPreview() {
        sizeButton.text = if (square) "Show story size" else "Show square"
        val g = selected() ?: return
        val lead = Store.kitLead
        val sq = square
        act.lifecycleScope.launch {
            val hero = heroFor(g)
            val bmp = withContext(Dispatchers.Default) { AdKit.poster(g, lead, sq, hero) }
            preview.setImageBitmap(bmp)
        }
    }

    private fun setStatus(t: String) {
        status.visibility = if (t.isBlank()) View.GONE else View.VISIBLE
        status.text = t
    }

    private fun saveOne() {
        val g = selected() ?: return
        val lead = AdKit.lead(g, Store.kitLead)
        val sq = square
        act.lifecycleScope.launch {
            val hero = heroFor(g)
            val uri = withContext(Dispatchers.IO) { AdKit.savePoster(act, AdKit.poster(g, lead, sq, hero), g, lead, sq) }
            toast(if (uri != null) "Saved to Pictures, cliprig-adkit" else "Could not save the poster")
        }
    }

    private fun makeAll() {
        if (busy) return
        val total = games.sumOf { it.stores().size } * 2
        AlertDialog.Builder(act)
            .setMessage("Make $total posters? That is every game, once per store, in story and square sizes. They go to Pictures, cliprig-adkit.")
            .setPositiveButton("Make them") { _, _ ->
                busy = true
                act.lifecycleScope.launch {
                    var done = 0
                    for (g in games) {
                        val hero = heroFor(g)
                        for (lead in g.stores()) for (sq in listOf(false, true)) {
                            setStatus("Making posters, $done of $total")
                            withContext(Dispatchers.IO) { AdKit.savePoster(act, AdKit.poster(g, lead, sq, hero), g, lead, sq) }
                            done++
                        }
                    }
                    busy = false
                    setStatus("Done, $done posters in Pictures, cliprig-adkit")
                }
            }
            .setNegativeButton("Not now", null).show()
    }

    private fun loadGames() {
        val n = AdKit.loadIntoGames()
        toast(if (n > 0) "Added $n games to Games" else "All ${games.size} games were already in Games, store links refreshed")
    }

    private fun toFooter() {
        val n = AdKit.intoFooter(act)
        toast("Footer ads updated, $n new. Open Footer ads and tap Publish to send them to the sites.")
    }

    private fun drawList() {
        list.removeAllViews()
        games.forEach { g ->
            val sel = g.id == selectedId
            val card = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(if (sel) BLUE_SOFT else Color.WHITE, act.dp(16).toFloat(), act.dp(2), if (sel) g.accent() else LINE)
                setPadding(act.dp(12), act.dp(10), act.dp(12), act.dp(12))
            }
            val top = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { selectedId = g.id; drawList(); showPreview() }
            }
            val badge = act.label(g.icon.ifBlank { g.name.take(1) }, 20f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = rounded(g.accent(), act.dp(22).toFloat())
            }
            top.addView(badge, LinearLayout.LayoutParams(act.dp(44), act.dp(44)))
            val text = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(act.dp(12), 0, 0, 0) }
            text.addView(act.label(g.name, 17f, INK, true))
            text.addView(act.label(g.tagline, 13f, MUTED).apply { maxLines = 2 })
            top.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(top)
            val missing = AdKit.STORES.filter { g.link(it).isBlank() }
            val line = "On " + g.stores().joinToString(", ") + if (missing.isNotEmpty()) ".  Needs a link: " + missing.joinToString(", ") else ""
            card.addView(act.label(line, 13f, if (missing.isEmpty()) BLUE_DARK else MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = act.dp(8) })
            card.addView(row("Store text" to { blurbs(g) }, "Edit" to { edit(g) }, filled = false),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = act.dp(8) })
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = act.dp(10) })
        }
    }

    private fun blurbs(g: KitGame) {
        val c = act.column(20)
        var pick = AdKit.STORES.indexOf(AdKit.lead(g, Store.kitLead)).coerceAtLeast(0)
        val body = act.field("", AdKit.blurb(g, AdKit.STORES[pick]), true).apply { minLines = 10; maxLines = 14 }
        c.add(act.label("Store this text goes on. It links every other store.", 13f, MUTED, true))
        c.add(act.picker(AdKit.STORES, pick) { pick = it; body.setText(AdKit.blurb(g, AdKit.STORES[it])) }, 6)
        c.add(body, 10)
        val scroll = ScrollView(act); scroll.addView(c)
        AlertDialog.Builder(act).setTitle(g.name).setView(scroll)
            .setPositiveButton("Copy") { _, _ -> copy(body.text.toString(), "${AdKit.STORES[pick]} store text copied") }
            .setNegativeButton("Close", null).show()
    }

    private fun edit(g: KitGame) {
        val scroll = ScrollView(act)
        val c = act.column(20)
        fun f(label: String, value: String, caps: Boolean = false): android.widget.EditText {
            c.add(act.label(label, 13f, MUTED, true), 12)
            val e = act.field(label, value)
            if (caps) e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            c.add(e, 6)
            return e
        }
        val name = f("Game name", g.name, true)
        val tag = f("Tagline", g.tagline, true)
        val play = f("Play address", g.play)
        val color = f("Color code", g.color)
        val icon = f("Icon", g.icon)
        c.add(act.label("Pop up lines, one per line", 13f, MUTED, true), 12)
        val pops = act.field("", g.popups.joinToString("\n"), true)
        c.add(pops, 6)
        val links = AdKit.STORES.associateWith { f("$it link", g.link(it)) }
        scroll.addView(c)
        val dlg = AlertDialog.Builder(act).setTitle("Edit ${g.name}").setView(scroll)
            .setPositiveButton("Save", null).setNegativeButton("Close", null).show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val col = color.text.toString().trim().let { if (it.startsWith("#")) it else "#$it" }
            if (!Regex("^#[0-9a-fA-F]{6}$").matches(col)) { toast("Color code looks like #1e6bff"); return@setOnClickListener }
            if (name.text.isBlank()) { toast("The game needs a name"); return@setOnClickListener }
            g.name = name.text.toString().trim()
            g.tagline = tag.text.toString().trim()
            g.play = AdKit.clean(play.text.toString())
            g.color = col.lowercase()
            g.icon = icon.text.toString().trim().take(4)
            g.popups = pops.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
            links.forEach { (store, e) -> g.links[store] = AdKit.clean(e.text.toString()) }
            AdKit.update(g)
            heroes.remove(g.id)
            dlg.dismiss()
            refresh()
        }
    }
}
