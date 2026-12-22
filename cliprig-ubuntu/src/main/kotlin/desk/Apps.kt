@file:Suppress("PackageDirectoryMismatch")
package com.sudosilo.cliprig.desk

import android.content.Context
import com.sudosilo.cliprig.GameProfile
import com.sudosilo.cliprig.Store
import org.json.JSONArray

/** The games list, filled from the software catalog the way the phone app fills it. */
object Apps {
    const val CATALOG = "https://raw.githubusercontent.com/sudosilo/mohave-wtf/main/mohave-wtf-v1-catalog.js"

    private fun callLines(blurb: String): List<String> {
        val out = mutableListOf<String>()
        for (s in blurb.split(Regex("(?<=[.!?])\\s+")).map { it.trim().trimEnd('.') }) {
            val parts = s.split(Regex(",\\s+")).map { it.removePrefix("and ").trim() }
            if (s.length > 48 && parts.size >= 3 && parts.all { it.split(" ").size in 2..9 }) out.addAll(parts.map { it.replaceFirstChar(Char::uppercase) })
            else out.add(s)
        }
        return out.filter { it.length in 6..64 }.ifEmpty { out.filter { it.length in 6..90 } }.take(5)
    }

    fun load(ctx: Context): Int {
        val live = runCatching {
            val c = java.net.URI(CATALOG).toURL().openConnection().apply { connectTimeout = 5000; readTimeout = 8000 }
            val t = c.getInputStream().bufferedReader().use { it.readText() }
            JSONArray(t.substring(t.indexOf('['), t.lastIndexOf(']') + 1))
        }.getOrNull()
        val a = live ?: JSONArray(ctx.assets.open("2026-11-30-blue-cliprig-apps.json").bufferedReader().readText())
        val list = Store.games()
        if (list.none { it.url == TVWALL }) list.add(0, GameProfile(name = "TV Wall", url = TVWALL,
            tagline = "A wall of TVs that reacts to sound and pictures", promoUrl = "https://sudosilo.github.io/2026-12-19-orange-tvwall/"))
        val byUrl = list.associateBy { it.url.trimEnd('/').lowercase() }.toMutableMap()
        var added = 0
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val url = o.optString("url").trimEnd('/')
            if (url.isBlank()) continue
            val kind = when (o.optString("line")) { "Multimedia and Audio" -> "music"; "Entertainment Software" -> "game"; "" -> ""; else -> "tool" }
            val lines = callLines(o.optString("blurb"))
            val old = byUrl[url.lowercase()]
            if (old == null) {
                val g = GameProfile(name = o.optString("title").ifBlank { o.optString("id") }, url = url, tagline = o.optString("tag"), popups = lines.toMutableList(), kind = kind)
                list.add(g); byUrl[url.lowercase()] = g; added++
            } else {
                if (old.kind.isBlank()) old.kind = kind
                if (old.tagline.isBlank()) old.tagline = o.optString("tag")
                if (old.popups.isEmpty()) old.popups = lines.toMutableList()
            }
        }
        Store.saveGames(list)
        return added
    }

    const val TVWALL = "https://appassets.androidplatform.net/tvwall/index.html"

    /** Finds a game by its name, part of its name, or its address. */
    fun find(q: String, exact: Boolean = false): GameProfile? {
        fun n(s: String) = s.lowercase().removePrefix("https://").removePrefix("http://").replace(Regex("[^a-z0-9]"), "")
        val k = n(q); if (k.isEmpty()) return null
        val l = Store.games()
        val same = l.firstOrNull { n(it.name) == k || n(it.url) == k }
        return if (exact) same else same ?: l.firstOrNull { n(it.name).startsWith(k) } ?: l.firstOrNull { k in n(it.name) || k in n(it.url) }
    }
}
