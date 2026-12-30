package com.sudosilo.cliprig

// GREEN PHONE EDIT: the ad list that feeds the rotating footer on every site.

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AdItem(
    var id: String = UUID.randomUUID().toString().take(8),
    var name: String = "",
    var tagline: String = "",
    var url: String = "",
    var icon: String = "",
    var color: String = "#1e6bff",
    var motion: String = "bounce",
    var cta: String = "Play",
    var off: Boolean = false,
    // PURPLE PHONE EDIT: the site this ad never shows on, extra lines to test, and the stores it can open.
    var site: String = "",
    var lines: List<String> = emptyList(),
    var links: Map<String, String> = emptyMap()
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
            .put("id", id).put("name", name).put("tagline", tagline).put("url", url)
            .put("icon", icon).put("color", color).put("motion", motion).put("cta", cta)
        if (off) o.put("off", true)
        if (site.isNotBlank()) o.put("site", site)
        if (lines.isNotEmpty()) o.put("lines", JSONArray(lines))
        if (links.isNotEmpty()) o.put("links", JSONObject().also { l -> links.forEach { (k, v) -> l.put(k, v) } })
        return o
    }

    companion object {
        fun fromJson(o: JSONObject) = AdItem(
            o.optString("id").ifBlank { UUID.randomUUID().toString().take(8) },
            o.optString("name"), o.optString("tagline"), o.optString("url"),
            o.optString("icon"), o.optString("color", "#1e6bff"), o.optString("motion", "bounce"),
            o.optString("cta", "Play"), o.optBoolean("off", false),
            o.optString("site"),
            o.optJSONArray("lines")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
            o.optJSONObject("links")?.let { l -> l.keys().asSequence().toList().associateWith { l.optString(it) } } ?: emptyMap()
        )
    }
}

// PURPLE PHONE EDIT: a campaign is a set of ads with a goal, dates, and a share of the ad turns.
data class Campaign(
    var id: String = UUID.randomUUID().toString().take(8),
    var name: String = "",
    var goal: String = "Sales",
    var start: String = "",
    var end: String = "",
    var share: Int = 50,
    var off: Boolean = false,
    var ads: MutableList<String> = mutableListOf()
) {
    // Dates are year-month-day text, so they compare in calendar order.
    fun runsOn(day: String) = !off && start.isNotBlank() && day >= start && (end.isBlank() || day <= end)

    fun state(today: String) = when {
        off -> "Paused"
        today < start -> "Starts $start"
        end.isNotBlank() && today > end -> "Ended $end"
        else -> "Running"
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("goal", goal).put("start", start)
        .put("end", end).put("share", share).put("ads", JSONArray(ads)).also { if (off) it.put("off", true) }

    companion object {
        val GOALS = listOf("Sales", "Launch", "Plays", "Donations")

        fun fromJson(o: JSONObject) = Campaign(
            o.optString("id").ifBlank { UUID.randomUUID().toString().take(8) },
            o.optString("name"), o.optString("goal", "Sales"), o.optString("start"), o.optString("end"),
            o.optInt("share", 50), o.optBoolean("off", false),
            (o.optJSONArray("ads") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) }.toMutableList() }
        )
    }
}

object AdBook {
    const val REPO = "sudosilo/2026-11-25-blue-cliprig"
    const val PATH = "ad-footer/ads.json"
    const val LIVE = "https://raw.githubusercontent.com/$REPO/main/$PATH"

    val MOTIONS = listOf("bounce", "spin", "pulse", "float", "wiggle", "marquee")
    val MOTION_LABELS = listOf("Bouncing icon", "Spinning icon", "Pulsing icon", "Floating card", "Wiggling icon", "Scrolling tagline")
    val COLORS = listOf("#2f9e44", "#1c7ed6", "#5b3fd6", "#d6336c", "#e8590c", "#b5651d", "#8d5524", "#0c8599", "#7a2e28", "#1e6bff")
    val COLOR_LABELS = listOf("Green", "Blue", "Purple", "Pink", "Orange", "Clay", "Coffee", "Teal", "Pajamastan red", "Clip blue")

    fun parse(text: String): MutableList<AdItem> {
        val t = text.trim()
        if (t.isEmpty()) return mutableListOf()
        val arr = if (t.startsWith("[")) JSONArray(t) else (JSONObject(t).optJSONArray("ads") ?: JSONArray())
        return (0 until arr.length()).map { AdItem.fromJson(arr.getJSONObject(it)) }.toMutableList()
    }

    fun ads(ctx: Context): MutableList<AdItem> {
        val saved = Store.adsJson
        if (saved.isNotBlank()) return runCatching { parse(saved) }.getOrDefault(mutableListOf())
        val seed = runCatching { ctx.assets.open("ads.json").bufferedReader().readText() }.getOrDefault("")
        val list = runCatching { parse(seed) }.getOrDefault(mutableListOf())
        save(list)
        return list
    }

    fun save(list: List<AdItem>) { Store.adsJson = fileText(list) }

    // PURPLE PHONE EDIT: campaigns. The house campaign ships with the app and joins the list already on the phone once.
    const val SERVER = "https://adserver-production-8746bd10.up.railway.app"

    fun parseCampaigns(text: String): MutableList<Campaign> {
        val arr = JSONObject(text).optJSONArray("campaigns") ?: JSONArray()
        return (0 until arr.length()).map { Campaign.fromJson(arr.getJSONObject(it)) }.toMutableList()
    }

    fun campaigns(ctx: Context): MutableList<Campaign> {
        val saved = Store.campaignsJson
        if (saved.isNotBlank()) return runCatching { parseCampaigns(saved) }.getOrDefault(mutableListOf())
        val seed = runCatching { ctx.assets.open("ads.json").bufferedReader().readText() }.getOrDefault("")
        val camps = runCatching { parseCampaigns(seed) }.getOrDefault(mutableListOf())
        if (camps.isEmpty()) return camps
        val wanted = camps.flatMap { it.ads }.toSet()
        val list = ads(ctx)
        parse(seed).filter { it.id in wanted }.forEach { house ->
            val mine = list.firstOrNull { it.id == house.id }
            if (mine == null) list.add(house)
            else {
                if (mine.site.isBlank()) mine.site = house.site
                if (mine.lines.isEmpty()) mine.lines = house.lines
                if (mine.links.isEmpty()) mine.links = house.links
            }
        }
        saveCampaigns(camps)
        save(list)
        return camps
    }

    fun saveCampaigns(list: List<Campaign>) { Store.campaignsJson = campaignText(list).toString() }

    private fun campaignText(list: List<Campaign>): JSONObject {
        val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }
        return JSONObject().put("campaigns", arr)
    }

    // Views and taps from the ad server, or null when it can not be reached.
    suspend fun results(): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$SERVER/campaigns").openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 10000
            if (c.responseCode != 200) null else JSONObject(c.inputStream.bufferedReader().readText())
        }.getOrNull()
    }

    fun fileText(list: List<AdItem>): String {
        val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val camps = runCatching { campaignText(parseCampaigns(Store.campaignsJson)).getJSONArray("campaigns") }.getOrDefault(JSONArray())
        return JSONObject().put("updated", day).put("ads", arr).put("campaigns", camps).toString(2) + "\n"
    }

    // The page the footer preview shows, using the same block every site runs.
    fun previewHtml(ctx: Context, ad: AdItem?): String {
        val block = runCatching { ctx.assets.open("ad-footer-block.html").bufferedReader().readText() }.getOrDefault("")
        val pick = if (ad == null) "\"seal\"" else ad.toJson().toString()
        return "<!doctype html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>" +
            "<body style=\"margin:0;background:#ffffff\">" +
            "<script>window.PJ_AD_PREVIEW=$pick;</script>" + block + "</body></html>"
    }

    // PURPLE PHONE EDIT: gives back the whole live file, so the calendar comes down with the ads.
    suspend fun pullLive(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(LIVE + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 10000
            if (c.responseCode != 200) return@runCatching null
            c.inputStream.bufferedReader().readText().also { parse(it) }
        }.getOrNull()
    }

    // Writes the list to the shared ad file on GitHub. Returns null when it worked, or a short reason.
    suspend fun publish(list: List<AdItem>): String? = withContext(Dispatchers.IO) {
        val key = Store.githubKey.trim()
        if (key.isEmpty()) return@withContext "Add your GitHub key at the bottom of this screen first."
        runCatching {
            val api = "https://api.github.com/repos/$REPO/contents/$PATH"
            var sha = ""
            val g = URL("$api?ref=main").openConnection() as HttpURLConnection
            g.setRequestProperty("Authorization", "Bearer $key")
            g.setRequestProperty("Accept", "application/vnd.github+json")
            g.connectTimeout = 10000; g.readTimeout = 10000
            if (g.responseCode == 200) sha = JSONObject(g.inputStream.bufferedReader().readText()).optString("sha")
            val body = JSONObject()
                .put("message", "Update footer ads from cliprig")
                .put("content", Base64.encodeToString(fileText(list).toByteArray(), Base64.NO_WRAP))
                .put("branch", "main")
            if (sha.isNotEmpty()) body.put("sha", sha)
            val p = URL(api).openConnection() as HttpURLConnection
            p.requestMethod = "PUT"
            p.doOutput = true
            p.setRequestProperty("Authorization", "Bearer $key")
            p.setRequestProperty("Accept", "application/vnd.github+json")
            p.setRequestProperty("Content-Type", "application/json")
            p.connectTimeout = 10000; p.readTimeout = 20000
            p.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = p.responseCode
            if (code in 200..299) null
            else "GitHub answered $code. " + (p.errorStream?.bufferedReader()?.readText()?.take(140) ?: "")
        }.getOrElse { "Could not reach GitHub. ${it.message ?: ""}" }
    }
}
