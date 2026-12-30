package com.sudosilo.cliprig

// PURPLE PHONE EDIT: the campaign calendar on the Footer ads page. Shows which campaigns run on each day,
// opens a day to start or change one, and shows views and taps from the ad server.

import android.app.DatePickerDialog
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

class CampaignPanel(private val act: AppCompatActivity, private val publish: () -> Unit) {

    private val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    private var camps = mutableListOf<Campaign>()
    private var month: YearMonth = YearMonth.now()
    private var results: JSONObject? = null
    private val shares = (1..10).map { it * 10 }

    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_LONG).show()
    private fun nice(day: String): String =
        runCatching { LocalDate.parse(day).format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)) }.getOrDefault(day)
    private fun color(i: Int) = Color.parseColor(COLORS[i % COLORS.size])
    private fun times(n: Int, w: String) = "$n $w" + if (n == 1) "" else "s"

    fun build(): View = box

    fun refresh() {
        camps = AdBook.campaigns(act)
        draw()
        loadResults(false)
    }

    fun dropAd(id: String) {
        camps.forEach { it.ads.remove(id) }
        AdBook.saveCampaigns(camps)
    }

    private fun save() {
        AdBook.saveCampaigns(camps)
        AdBook.save(AdBook.ads(act))
        draw()
    }

    private fun loadResults(say: Boolean) {
        act.lifecycleScope.launch {
            val r = AdBook.results()
            if (r != null) { results = r; draw() }
            if (say) if (r == null) toast("Could not reach the ad server") else showResults(r)
        }
    }

    private fun draw() {
        box.removeAllViews()
        box.add(act.infoLabel("Campaign calendar", "Colored bars show which campaigns run each day. Tap a day to start or change one, then tap Publish to sites."))
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isBaselineAligned = false }
        fun arrow(t: String, say: String, by: Long) = act.blueButton(t, false) { month = month.plusMonths(by); draw() }
            .apply { textSize = 16f; contentDescription = say; setPadding(0, 0, 0, 0) }
        head.addView(arrow("◀", "Month before", -1), LinearLayout.LayoutParams(act.dp(52), act.dp(48)))
        head.addView(act.label(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)), 18f, INK, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(arrow("▶", "Month after", 1), LinearLayout.LayoutParams(act.dp(52), act.dp(48)))
        box.add(head, 8)
        box.add(grid(), 8)
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        row.addView(act.blueButton("New campaign") { edit(Campaign(start = LocalDate.now().toString()), true) }.apply { textSize = 15f },
            LinearLayout.LayoutParams(0, act.dp(52), 1f).apply { rightMargin = act.dp(6) })
        row.addView(act.blueButton("Results", false) { loadResults(true) }.apply { textSize = 15f },
            LinearLayout.LayoutParams(0, act.dp(52), 1f).apply { leftMargin = act.dp(6) })
        box.add(row, 10)
        if (camps.isEmpty()) box.add(act.label("No campaigns yet. Tap New campaign or a day.", 15f, MUTED), 10)
        camps.forEachIndexed { i, c -> box.add(card(c, i), 8) }
    }

    private fun grid(): View {
        val g = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val names = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("S", "M", "T", "W", "T", "F", "S").forEach {
            names.addView(act.label(it, 12f, MUTED, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        g.addView(names)
        val today = LocalDate.now()
        var day = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        while (!day.isAfter(month.atEndOfMonth())) {
            val week = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
            repeat(7) {
                week.addView(cell(day, day == today), LinearLayout.LayoutParams(0, act.dp(54), 1f).apply { setMargins(act.dp(2), act.dp(2), act.dp(2), act.dp(2)) })
                day = day.plusDays(1)
            }
            g.addView(week)
        }
        return g
    }

    private fun cell(day: LocalDate, today: Boolean): View {
        val inMonth = YearMonth.from(day) == month
        val running = camps.withIndex().filter { it.value.runsOn(day.toString()) }
        val c = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(if (today) BLUE_SOFT else CARD, act.dp(8).toFloat(), act.dp(if (today) 2 else 1), if (today) BLUE else LINE)
            setPadding(act.dp(4), act.dp(4), act.dp(4), act.dp(4))
            alpha = if (inMonth) 1f else 0.35f
            contentDescription = nice(day.toString()) + ", " + if (running.isEmpty()) "no campaigns" else running.joinToString { it.value.name }
            setOnClickListener { openDay(day) }
        }
        c.addView(act.label(day.dayOfMonth.toString(), 13f, INK, today).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2))
        running.take(3).forEach { r ->
            c.addView(View(act).apply { background = rounded(color(r.index), act.dp(3).toFloat()) },
                LinearLayout.LayoutParams(-1, act.dp(5)).apply { topMargin = act.dp(3) })
        }
        return c
    }

    private fun card(c: Campaign, i: Int): View {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isBaselineAligned = false
            background = rounded(CARD, act.dp(14).toFloat(), act.dp(1), LINE)
            setPadding(act.dp(12), act.dp(10), act.dp(10), act.dp(10))
            setOnClickListener { edit(c, false) }
        }
        row.addView(View(act).apply { background = rounded(color(i), act.dp(4).toFloat()) }, LinearLayout.LayoutParams(act.dp(8), act.dp(52)))
        val t = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(act.dp(12), 0, act.dp(8), 0) }
        t.addView(act.label(c.name, 16f, INK, true))
        val dates = nice(c.start) + if (c.end.isBlank()) ", no end date" else " to " + nice(c.end)
        val state = c.state(LocalDate.now().toString()).let { s -> if (s == "Running" || s == "Paused") s else s.substringBefore(' ') }
        t.addView(act.label("$state. $dates", 13f, MUTED))
        t.addView(act.label("Goal ${c.goal.lowercase()}, ${times(c.ads.size, "ad")}, ${c.share}% of ad turns", 13f, MUTED))
        find(results?.optJSONArray("campaigns"), c.id)?.let { t.addView(act.label(counts(it), 13f, BLUE_DARK, true)) }
        row.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(act.blueButton("Edit") { edit(c, false) }.apply { textSize = 14f; setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(act.dp(60), act.dp(48)))
        return row
    }

    private fun find(a: JSONArray?, id: String): JSONObject? =
        (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.firstOrNull { it.optString("id") == id }

    private fun counts(o: JSONObject): String {
        val v = o.optInt("views"); val t = o.optInt("taps")
        return times(v, "view") + ", " + times(t, "tap") + if (v > 0) String.format(Locale.US, ", %.1f%% tap rate", t * 100.0 / v) else ""
    }

    private fun openDay(day: LocalDate) {
        val running = camps.filter { it.runsOn(day.toString()) }
        if (running.isEmpty()) { edit(Campaign(start = day.toString()), true); return }
        val names = running.map { "Edit " + it.name } + "New campaign starting this day"
        AlertDialog.Builder(act).setTitle(nice(day.toString()))
            .setItems(names.toTypedArray()) { _, i ->
                if (i < running.size) edit(running[i], false) else edit(Campaign(start = day.toString()), true)
            }.setNegativeButton("Close", null).show()
    }

    private fun showResults(r: JSONObject) {
        val c = act.column(20)
        fun part(title: String, key: String, name: String) {
            c.add(act.label(title, 15f, INK, true), 14)
            val a = r.optJSONArray(key) ?: JSONArray()
            val rows = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optInt("views") + it.optInt("taps") > 0 }
            if (rows.isEmpty()) c.add(act.label("Nothing counted yet", 14f, MUTED), 4)
            rows.take(12).forEach { c.add(act.label(it.optString(name) + "\n" + counts(it), 14f, INK), 6) }
        }
        part("Campaigns", "campaigns", "name")
        part("Best ads", "ads", "title")
        part("Stores", "stores", "store")
        part("Sites sending the taps", "from", "site")
        AlertDialog.Builder(act).setTitle("Results").setView(ScrollView(act).apply { addView(c) }).setPositiveButton("Close", null).show()
    }

    internal fun edit(c: Campaign, isNew: Boolean) {
        val col = act.column(20)
        col.add(act.label("Campaign name", 13f, MUTED, true))
        val name = act.field("campaign name", c.name).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        col.add(name, 6)
        var goal = Campaign.GOALS.indexOf(c.goal).coerceAtLeast(0)
        col.add(act.label("Goal", 13f, MUTED, true), 12)
        col.add(act.picker(Campaign.GOALS, goal) { goal = it }, 6)

        var start = c.start.ifBlank { LocalDate.now().toString() }
        var end = c.end
        col.add(act.label("First day", 13f, MUTED, true), 12)
        lateinit var startBtn: android.widget.TextView
        startBtn = act.blueButton(nice(start), false) { pickDay(start) { start = it; startBtn.text = nice(it) } }
        col.add(startBtn, 6)
        col.add(act.label("Last day", 13f, MUTED, true), 12)
        lateinit var endBtn: android.widget.TextView
        val forever = CheckBox(act).apply { text = "No end date"; isChecked = end.isBlank(); setTextColor(INK) }
        endBtn = act.blueButton(if (end.isBlank()) "Pick a last day" else nice(end), false) {
            pickDay(end.ifBlank { LocalDate.parse(start).plusDays(6).toString() }) { end = it; endBtn.text = nice(it); forever.isChecked = false }
        }
        forever.setOnCheckedChangeListener { _, on -> if (on) { end = ""; endBtn.text = "Pick a last day" } }
        col.add(endBtn, 6)
        col.add(forever, 4)

        var share = shares.indexOfFirst { it >= c.share }.let { if (it < 0) shares.size - 1 else it }
        col.add(act.infoLabel("Share of ad turns", "At 80%, four out of five ads shown come from this campaign. If campaigns on the same day add up to more than 100%, they split the turns by size."), 12)
        col.add(act.picker(shares.map { "$it%" }, share) { share = it }, 6)

        col.add(act.label("Ads in this campaign", 13f, MUTED, true), 14)
        val picked = c.ads.toMutableSet()
        val boxes = AdBook.ads(act).map { ad ->
            CheckBox(act).apply {
                text = ad.name + if (ad.links.isNotEmpty()) "\n" + ad.links.keys.joinToString(", ") else "\n" + ad.url.removePrefix("https://")
                isChecked = ad.id in picked; setTextColor(INK)
                setOnCheckedChangeListener { _, on -> if (on) picked.add(ad.id) else picked.remove(ad.id) }
            }
        }
        col.add(act.blueButton("Check or clear all", false) { val on = boxes.any { !it.isChecked }; boxes.forEach { it.isChecked = on } }.apply { textSize = 14f }, 6)
        boxes.forEach { col.add(it, 4) }
        val run = CheckBox(act).apply { text = "Campaign is on"; isChecked = !c.off; setTextColor(INK) }
        col.add(run, 14)

        val b = AlertDialog.Builder(act).setTitle(if (isNew) "New campaign" else "Edit campaign")
            .setView(ScrollView(act).apply { addView(col) }).setPositiveButton("Save", null).setNegativeButton("Close", null)
        if (!isNew) b.setNeutralButton("Delete") { _, _ -> camps.removeAll { it.id == c.id }; save() }
        val dlg = b.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            when {
                n.isEmpty() -> toast("Give the campaign a name")
                end.isNotBlank() && end < start -> toast("The last day is before the first day")
                picked.isEmpty() -> toast("Check at least one ad")
                else -> {
                    c.name = n; c.goal = Campaign.GOALS[goal]; c.start = start; c.end = end
                    c.share = shares[share]; c.off = !run.isChecked; c.ads = picked.toMutableList()
                    if (camps.none { it.id == c.id }) camps.add(c)
                    save()
                    dlg.dismiss()
                    AlertDialog.Builder(act).setMessage("Saved on this phone. Publish it to the ad server now?")
                        .setPositiveButton("Publish") { _, _ -> publish() }.setNegativeButton("Later", null).show()
                }
            }
        }
    }

    private fun pickDay(now: String, onPick: (String) -> Unit) {
        val d = runCatching { LocalDate.parse(now) }.getOrDefault(LocalDate.now())
        DatePickerDialog(act, { _, y, m, day -> onPick(LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    private companion object {
        val COLORS = listOf("#1c7ed6", "#e8590c", "#2f9e44", "#5b3fd6", "#d6336c", "#0c8599")
    }
}
