package com.sudosilo.cliprig

// GREEN PHONE EDIT: Ads tab. Keeps the footer ad list, previews the footer, and publishes it.

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class AdsScreen(private val act: AppCompatActivity) {

    private lateinit var web: WebView
    private lateinit var list: LinearLayout
    private var ads = mutableListOf<AdItem>()
    private var previewId = ""
    private val calendar = CampaignPanel(act) { publish() } // PURPLE PHONE EDIT

    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_LONG).show()

    @SuppressLint("SetJavaScriptEnabled")
    fun build(): View {
        val scroll = ScrollView(act)
        val c = act.column(16)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, act.dp(130))
        c.add(act.label("Footer preview, tap an ad below to see it", 13f, MUTED, true))
        web = WebView(act).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            setBackgroundColor(Color.WHITE)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }
            }
        }
        c.add(web, 6, act.dp(230))

        val r1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        r1.addView(act.blueButton("Add an ad") { edit(AdItem(), true) }.apply { textSize = 15f },
            LinearLayout.LayoutParams(0, act.dp(52), 1f).apply { rightMargin = act.dp(6) })
        r1.addView(act.blueButton("Publish to sites") { publish() }.apply { textSize = 15f },
            LinearLayout.LayoutParams(0, act.dp(52), 1f).apply { leftMargin = act.dp(6) })
        c.add(r1, 10)
        val r2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        r2.addView(act.blueButton("Show official seal", false) { previewId = ""; showPreview(null) }.apply { textSize = 14f },
            LinearLayout.LayoutParams(0, act.dp(48), 1f).apply { rightMargin = act.dp(6) })
        r2.addView(act.blueButton("Load live list", false) { pullLive() }.apply { textSize = 14f },
            LinearLayout.LayoutParams(0, act.dp(48), 1f).apply { leftMargin = act.dp(6) })
        c.add(r2, 8)
        c.add(act.label("Every site shows the official Pajamastan seal on its first visit each hour. Other visits show the next ad on this list, skipping the site's own ad.", 13f, MUTED), 10)

        // PURPLE PHONE EDIT: the campaign calendar sits above the ad list.
        c.add(calendar.build(), 18)
        c.add(act.label("Ads", 18f, INK, true), 22)

        list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        c.add(list, 10)

        c.add(act.label("GitHub key for publishing", 13f, MUTED, true), 20)
        val key = act.field("paste a GitHub key with repo write access", Store.githubKey).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            doAfterTextChanged { Store.githubKey = it?.toString()?.trim() ?: "" }
        }
        c.add(key, 6)
        scroll.addView(c)
        return scroll
    }

    fun refresh() {
        calendar.refresh() // PURPLE PHONE EDIT: first, because it adds the house ads to the list
        ads = AdBook.ads(act)
        val current = ads.firstOrNull { it.id == previewId }
        if (current == null && previewId.isNotEmpty()) previewId = ""
        showPreview(current ?: ads.firstOrNull { !it.off }?.also { previewId = it.id })
        drawList()
    }

    private fun showPreview(ad: AdItem?) {
        web.loadDataWithBaseURL("https://cliprig.preview/", AdBook.previewHtml(act, ad), "text/html", "utf-8", null)
    }

    private fun drawList() {
        list.removeAllViews()
        if (ads.isEmpty()) { list.addView(act.label("No ads yet. Tap Add an ad.", 15f, MUTED)); return }
        ads.forEachIndexed { i, ad ->
            val color = runCatching { Color.parseColor(ad.color) }.getOrDefault(BLUE)
            val selected = ad.id == previewId
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(if (selected) BLUE_SOFT else Color.WHITE, act.dp(14).toFloat(), act.dp(2), if (selected) BLUE else LINE)
                setPadding(act.dp(10), act.dp(8), act.dp(8), act.dp(8))
                alpha = if (ad.off) 0.5f else 1f
                setOnClickListener { previewId = ad.id; showPreview(ad); drawList() }
            }
            val badge = act.label(ad.icon.ifBlank { ad.name.take(1).uppercase() }, 18f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = rounded(color, act.dp(20).toFloat())
            }
            row.addView(badge, LinearLayout.LayoutParams(act.dp(40), act.dp(40)))
            val text = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(act.dp(12), 0, act.dp(6), 0) }
            text.addView(act.label(ad.name + if (ad.off) "  (hidden)" else "", 16f, INK, true).apply { maxLines = 1 })
            text.addView(act.label(ad.tagline, 13f, MUTED).apply { maxLines = 2 })
            row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(act.blueButton("▲", false) { move(i, -1) }.apply { textSize = 13f; setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(act.dp(40), act.dp(40)).apply { rightMargin = act.dp(4) })
            row.addView(act.blueButton("Edit") { edit(ad, false) }.apply { textSize = 14f; setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(act.dp(60), act.dp(40)))
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = act.dp(8) })
        }
    }

    private fun move(i: Int, by: Int) {
        val j = i + by
        if (j < 0 || j >= ads.size) return
        val t = ads[i]; ads[i] = ads[j]; ads[j] = t
        AdBook.save(ads); drawList()
    }

    private fun edit(ad: AdItem, isNew: Boolean) {
        val scroll = ScrollView(act)
        val c = act.column(20)
        c.add(act.label("App name", 13f, MUTED, true))
        val name = act.field("app name", ad.name).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS }
        c.add(name, 6)
        c.add(act.label("Tagline", 13f, MUTED, true), 12)
        val tag = act.field("one short line that sells it", ad.tagline).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        c.add(tag, 6)
        c.add(act.label("Address", 13f, MUTED, true), 12)
        val url = act.field("yourapp.vercel.app", ad.url)
        c.add(url, 6)
        c.add(act.label("Icon, one or two characters or an emoji", 13f, MUTED, true), 12)
        val icon = act.field("icon", ad.icon).apply { inputType = InputType.TYPE_CLASS_TEXT }
        c.add(icon, 6)
        c.add(act.label("Button word", 13f, MUTED, true), 12)
        val cta = act.field("Play", ad.cta).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS }
        c.add(cta, 6)
        var colorPick = AdBook.COLORS.indexOf(ad.color.lowercase()).let { if (it < 0) AdBook.COLORS.size else it }
        c.add(act.label("Color", 13f, MUTED, true), 12)
        val colorField = act.field("#1e6bff", ad.color)
        c.add(act.picker(AdBook.COLOR_LABELS + "My own color code", colorPick) {
            colorPick = it
            if (it < AdBook.COLORS.size) colorField.setText(AdBook.COLORS[it])
        }, 6)
        c.add(colorField, 6)
        var motionPick = AdBook.MOTIONS.indexOf(ad.motion).coerceAtLeast(0)
        c.add(act.label("Movement", 13f, MUTED, true), 12)
        c.add(act.picker(AdBook.MOTION_LABELS, motionPick) { motionPick = it }, 6)
        val show = CheckBox(act).apply { text = "Show this ad on the sites"; isChecked = !ad.off; setTextColor(INK) }
        c.add(show, 12)
        scroll.addView(c)

        val d = AlertDialog.Builder(act)
            .setTitle(if (isNew) "New ad" else "Edit ad")
            .setView(scroll)
            .setPositiveButton("Save", null)
            .setNegativeButton("Close", null)
        if (!isNew) d.setNeutralButton("Delete") { _, _ ->
            ads.removeAll { it.id == ad.id }; calendar.dropAd(ad.id); AdBook.save(ads); refresh()
        }
        val dlg = d.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            val u = url.text.toString().trim()
            if (n.isEmpty() || u.isEmpty()) { toast("An ad needs a name and an address"); return@setOnClickListener }
            val col = colorField.text.toString().trim().let { if (it.startsWith("#")) it else "#$it" }
            if (!Regex("^#[0-9a-fA-F]{6}$").matches(col)) { toast("Color code looks like #1e6bff"); return@setOnClickListener }
            ad.name = n
            // PURPLE PHONE EDIT: a new address replaces the store links, or the server would keep opening the old ones.
            val full = if (u.startsWith("http")) u else "https://$u"
            if (full != ad.url) ad.links = emptyMap()
            ad.url = full
            ad.tagline = tag.text.toString().trim()
            ad.icon = icon.text.toString().trim().take(4)
            ad.cta = cta.text.toString().trim().ifBlank { "Play" }
            ad.color = col.lowercase()
            ad.motion = AdBook.MOTIONS[motionPick]
            ad.off = !show.isChecked
            val i = ads.indexOfFirst { it.id == ad.id }
            if (i >= 0) ads[i] = ad else ads.add(ad)
            AdBook.save(ads)
            previewId = ad.id
            dlg.dismiss()
            refresh()
        }
    }

    private fun pullLive() {
        act.lifecycleScope.launch {
            val live = AdBook.pullLive()
            if (live == null) { toast("Could not load the live list"); return@launch }
            AlertDialog.Builder(act)
                .setMessage("The live list has ${AdBook.parse(live).size} ads and ${AdBook.parseCampaigns(live).size} campaigns. Replace the list and calendar on this phone with it?")
                .setPositiveButton("Replace") { _, _ -> AdBook.saveCampaigns(AdBook.parseCampaigns(live)); AdBook.save(AdBook.parse(live)); refresh() }
                .setNegativeButton("Keep mine", null).show()
        }
    }

    private fun publish() {
        AlertDialog.Builder(act)
            .setMessage("Publish these ${ads.count { !it.off }} ads and the calendar? The ad server picks them up within about ten minutes.")
            .setPositiveButton("Publish") { _, _ ->
                act.lifecycleScope.launch {
                    val err = AdBook.publish(ads)
                    toast(err ?: "Published. The ad server picks it up within about ten minutes.")
                }
            }
            .setNegativeButton("Not yet", null).show()
    }

    fun openLink(u: String) = runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
}
