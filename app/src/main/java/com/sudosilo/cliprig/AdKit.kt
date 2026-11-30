package com.sudosilo.cliprig

// R_BLUE PHONE EDIT: ad kit. The seven store games, their store links, end card text,
// store blurbs, posters, and the hand off to games and footer ads.

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject

data class KitGame(
    var id: String,
    var name: String,
    var tagline: String,
    var play: String,
    var color: String,
    var icon: String,
    var popups: MutableList<String>,
    var links: MutableMap<String, String>
) {
    fun link(store: String): String = links[store]?.trim() ?: ""
    fun accent(): Int = runCatching { Color.parseColor(color) }.getOrDefault(R_BLUE)
    fun stores(): List<String> = AdKit.STORES.filter { link(it).isNotBlank() }

    fun toJson(): JSONObject {
        val l = JSONObject(); links.forEach { (k, v) -> l.put(k, v) }
        return JSONObject().put("id", id).put("name", name).put("tagline", tagline).put("play", play)
            .put("color", color).put("icon", icon).put("popups", JSONArray(popups)).put("links", l)
    }

    companion object {
        fun fromJson(o: JSONObject): KitGame {
            val pops = mutableListOf<String>()
            val pa = o.optJSONArray("popups") ?: JSONArray()
            for (i in 0 until pa.length()) pops.add(pa.optString(i))
            val links = mutableMapOf<String, String>()
            val lo = o.optJSONObject("links") ?: JSONObject()
            lo.keys().forEach { links[it] = lo.optString(it) }
            return KitGame(o.optString("id"), o.optString("name"), o.optString("tagline"), o.optString("play"),
                o.optString("color", "#1e6bff"), o.optString("icon"), pops, links)
        }
    }
}

object AdKit {
    val STORES = listOf("itch.io", "Gumroad", "Shopify", "Etsy", "CrazyGames")
    private const val ETSY = "mohavetech.etsy.com"
    private const val SHOP = "ia1hub-9v.myshopify.com/products/"

    private fun seedGame(id: String, name: String, tagline: String, play: String, color: String, icon: String,
                         itch: String, gum: String, shop: String, popups: List<String>) = KitGame(
        id, name, tagline, play, color, icon, popups.toMutableList(),
        mutableMapOf("itch.io" to itch, "Gumroad" to gum, "Shopify" to shop, "Etsy" to ETSY, "CrazyGames" to "")
    )

    fun seed(): MutableList<KitGame> = mutableListOf(
        seedGame("edmia", "EDMIA", "Match colors, clear squares, and every move becomes part of the song.",
            "edmia.vercel.app", "#d6336c", "♫",
            "sudosilo.itch.io/edmia", "silosurge.gumroad.com/l/vvqum", SHOP + "digital-product-6",
            listOf("Every match plays a note", "Clear the board, finish the song", "Puzzle game you can dance to")),
        seedGame("gladhand-dockyard", "Gladhand Dockyard", "Back big rigs into docks, haul loads, and wreck the yard doing it.",
            "gladhand-dockyard.vercel.app", "#e8590c", "⛟",
            "sudosilo.itch.io/gladhand-dockyard", "silosurge.gumroad.com/l/qyote", SHOP + "digital-product-5",
            listOf("Backing a trailer is harder than it looks", "Hit the dock, not the fence", "Wreck the yard, get paid anyway")),
        seedGame("mill-ionaire", "Mill-ionaire", "Cut metal letters on a knee mill, fill word orders, and grow a factory.",
            "mill-ionaire.vercel.app", "#0c8599", "⚙",
            "sudosilo.itch.io/mill-ionaire", "silosurge.gumroad.com/l/qepdes", SHOP + "digital-product-4",
            listOf("Cut letters out of solid metal", "Fill the order, grow the shop", "A real knee mill in your pocket")),
        seedGame("sky-flow", "Sky Flow", "Run a tower crane and stack crates as high as they will stand before time runs out.",
            "skyflow-orange.vercel.app", "#1c7ed6", "▲",
            "sudosilo.itch.io/skyflow-orange", "silosurge.gumroad.com/l/oiggd", SHOP + "digital-product-3",
            listOf("You run the tower crane", "Stack it high before the clock runs out", "One gust and it all comes down")),
        seedGame("packet-baron", "Packet Baron", "Squeeze condiment packets, build a packet tower, and invent packets that should not exist.",
            "2026-11-19-orange-packets.vercel.app", "#e4202a", "✚",
            "sudosilo.itch.io/packet-baron", "silosurge.gumroad.com/l/wqgjw", SHOP + "digital-product-1",
            listOf("Build a condiment empire", "Invent packets that should not exist", "Squeeze, stack, profit")),
        seedGame("tile-topia", "Tile-topia", "A tile placing game about building a map piece by piece.",
            "tile-topia.vercel.app", "#2f9e44", "▦",
            "sudosilo.itch.io/tile-topia", "silosurge.gumroad.com/l/vycfe", SHOP + "digital-product",
            listOf("Build the map one tile at a time", "Roads, cities, fields, forever", "One more tile. Then one more.")),
        seedGame("mobbyhill", "MobbyHill", "Wireframe off road climbing from the driver seat. Lean to keep all four wheels down.",
            "mobbyhill.vercel.app", "#7a5c2e", "⛰",
            "sudosilo.itch.io/mobbyhill", "silosurge.gumroad.com/l/xjwdxh", SHOP + "digital-product-2",
            listOf("Climb it from the driver seat", "Keep all four wheels down", "Lean into the hill"))
    )

    fun games(): MutableList<KitGame> {
        val saved = Store.kitJson
        if (saved.isNotBlank()) {
            val list = runCatching {
                val a = JSONArray(saved)
                (0 until a.length()).map { KitGame.fromJson(a.getJSONObject(it)) }.toMutableList()
            }.getOrNull()
            if (!list.isNullOrEmpty()) return list
        }
        val s = seed(); save(s); return s
    }

    fun save(list: List<KitGame>) {
        val a = JSONArray(); list.forEach { a.put(it.toJson()) }
        Store.kitJson = a.toString()
    }

    fun update(g: KitGame) {
        val list = games()
        val i = list.indexOfFirst { it.id == g.id }
        if (i >= 0) list[i] = g else list.add(g)
        save(list)
    }

    private fun norm(s: String) = clean(s.lowercase()).substringBefore('/').removeSuffix(".vercel.app").replace(Regex("[^a-z0-9]"), "")

    // Matches a clip's game name, which can be the game name or the address it was played at.
    fun forName(name: String): KitGame? {
        val n = norm(name)
        if (n.isEmpty()) return null
        return games().firstOrNull { norm(it.name) == n || norm(it.id) == n || norm(it.play) == n }
    }

    fun clean(u: String): String = u.trim().removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')

    fun lead(g: KitGame, wanted: String): String = if (g.link(wanted).isNotBlank()) wanted else g.stores().firstOrNull() ?: wanted

    // End card text. Line one is the lead store, line two its address, line three the other stores.
    fun endText(g: KitGame, wanted: String): String {
        val lead = lead(g, wanted)
        val others = g.stores().filter { it != lead }
        val sb = StringBuilder("Get it on $lead\n${clean(g.link(lead))}")
        if (others.isNotEmpty()) sb.append("\nalso on ").append(others.joinToString(" · "))
        return sb.toString()
    }

    // Store description text that sends buyers on one store to all the others.
    fun blurb(g: KitGame, here: String): String {
        val sb = StringBuilder()
        sb.append(g.name).append("\n").append(g.tagline).append("\n\n")
        g.popups.take(3).forEach { sb.append(it).append(".\n") }
        val others = g.stores().filter { it != here }
        if (others.isNotEmpty()) {
            sb.append("\nAlso on\n")
            others.forEach { sb.append(it).append(": ").append(clean(g.link(it))).append("\n") }
        }
        if (g.play.isNotBlank()) sb.append("\nTry it in your browser: ").append(clean(g.play)).append("\n")
        return sb.toString().trimEnd() + "\n"
    }

    fun profileFor(g: KitGame, existing: GameProfile?): GameProfile {
        val p = existing ?: GameProfile()
        p.name = g.name
        if (p.url.isBlank()) p.url = "https://" + clean(g.play)
        p.tagline = g.tagline
        if (p.popups.isEmpty()) p.popups = g.popups.toMutableList()
        p.promoUrl = "https://" + clean(g.link(lead(g, Store.kitLead)))
        return p
    }

    // Puts the kit games into the Games list. Returns how many were added new.
    fun loadIntoGames(): Int {
        val list = Store.games()
        var added = 0
        games().forEach { g ->
            val ex = list.firstOrNull { norm(it.name) == norm(g.name) }
            val p = profileFor(g, ex)
            if (ex == null) { list.add(p); added++ }
        }
        Store.saveGames(list)
        return added
    }

    // Adds or refreshes the kit games in the footer ad list, pointing at the lead store.
    fun intoFooter(ctx: Context): Int {
        val ads = AdBook.ads(ctx)
        var n = 0
        games().forEach { g ->
            val url = "https://" + clean(g.link(lead(g, Store.kitLead)))
            val ex = ads.firstOrNull { it.id == "kit-" + g.id }
            val item = ex ?: AdItem(id = "kit-" + g.id).also { ads.add(it); n++ }
            item.name = g.name; item.tagline = g.tagline; item.url = url
            item.icon = g.icon; item.color = g.color.lowercase(); item.cta = "Get it"
        }
        AdBook.save(ads)
        return n
    }

    // A still frame from the newest clip of this game, for poster backgrounds.
    fun hero(ctx: Context, g: KitGame): Bitmap? {
        val clip = Store.clips().firstOrNull { forName(it.gameName)?.id == g.id } ?: return null
        val r = MediaMetadataRetriever()
        return runCatching {
            r.setDataSource(ctx, Uri.parse(clip.uri))
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            r.getFrameAtTime(dur * 400L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull().also { runCatching { r.release() } }
    }

    fun poster(g: KitGame, wanted: String, square: Boolean, hero: Bitmap?): Bitmap {
        val w = 1080f
        val h = if (square) 1080f else 1920f
        val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val accent = g.accent()
        val lead = lead(g, wanted)
        c.drawColor(R_PAPER)
        // soft accent wash at the top
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h * 0.6f, Showcase.tint(accent, 0.18f), R_PAPER, Shader.TileMode.CLAMP)
        })
        val pad = 70f
        val heroH = if (square) 440f else 780f
        val heroTop = if (square) 230f else 380f
        val card = RectF(pad, heroTop, w - pad, heroTop + heroH)
        c.drawRoundRect(RectF(card).apply { offset(0f, 14f) }, 46f, 46f, Fx.fill(0x22000000))
        if (hero != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val sh = BitmapShader(hero, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val s = maxOf(card.width() / hero.width, card.height() / hero.height)
            val m = Matrix()
            m.setScale(s, s)
            m.postTranslate(card.left + (card.width() - hero.width * s) / 2, card.top + (card.height() - hero.height * s) / 2)
            sh.setLocalMatrix(m); p.shader = sh
            c.drawRoundRect(card, 46f, 46f, p)
        } else {
            c.drawRoundRect(card, 46f, 46f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(card.left, card.top, card.right, card.bottom, accent, Showcase.tint(accent, 0.55f), Shader.TileMode.CLAMP)
            })
            Showcase.rings(c, card, Color.WHITE)
            val isz = if (square) 220f else 330f
            Fx.text(c, g.icon.ifBlank { g.name.take(1) }, card.centerX(), card.centerY() + isz * 0.36f, isz, Color.WHITE, Fx.black)
        }
        c.drawRoundRect(card, 46f, 46f, Fx.stroke(Color.WHITE, 10f))

        // title block
        val tSize = Fx.fitSize(g.name, w - pad * 2, if (square) 120f else 150f, Fx.black)
        val tY = if (square) 150f else 230f
        Fx.text(c, g.name, w / 2, tY, tSize, R_INK, Fx.black)
        c.drawRoundRect(RectF(w / 2 - 70, tY + 28, w / 2 + 70, tY + 40), 6f, 6f, Fx.fill(accent))
        var below = card.bottom + 60
        if (!square) {
            val l = Fx.layout(g.tagline, (w - pad * 2 - 40).toInt(), 46f, R_MUTED, Fx.bold)
            Fx.drawLayout(c, l, pad + 20, card.bottom + 44)
            below = card.bottom + 44 + l.height + 50
        }

        // lead store button
        val by = below
        val bw = 820f
        val b = RectF(w / 2 - bw / 2, by, w / 2 + bw / 2, by + (if (square) 130f else 160f))
        c.drawRoundRect(RectF(b).apply { offset(0f, 10f) }, 80f, 80f, Fx.fill(Showcase.shade(accent, 0.7f)))
        c.drawRoundRect(b, 80f, 80f, Fx.fill(accent))
        val bt = "Get it on $lead"
        Fx.text(c, bt, w / 2, b.centerY() + 22, Fx.fitSize(bt, bw - 80, if (square) 62f else 72f, Fx.black), Color.WHITE, Fx.black)
        val addr = clean(g.link(lead))
        Fx.text(c, addr, w / 2, b.bottom + (if (square) 64f else 80f), Fx.fitSize(addr, w - pad * 2, if (square) 38f else 44f, Fx.bold), R_INK, Fx.bold)

        // other stores as chips
        val others = g.stores().filter { it != lead }
        if (others.isNotEmpty()) {
            val cy = if (square) h - 80f else h - 170f
            if (!square) Fx.text(c, "also on", w / 2, cy - 80, 36f, R_MUTED, Fx.bold)
            Showcase.chips(c, others, w / 2, cy, if (square) 34f else 40f, accent, w - pad)
        }
        return bmp
    }

    fun savePoster(ctx: Context, bmp: Bitmap, g: KitGame, lead: String, square: Boolean): Uri? {
        val slug = (g.id + "-" + lead).lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val name = "2026-11-25-blue-cliprig-adkit-$slug-${if (square) "square" else "story"}-${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/cliprig-adkit")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        cr.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        cr.update(uri, values, null, null)
        return uri
    }
}
