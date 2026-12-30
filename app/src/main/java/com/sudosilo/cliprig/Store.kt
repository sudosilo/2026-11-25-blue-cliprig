package com.sudosilo.cliprig

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class GameProfile(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "",
    var url: String = "",
    var captions: MutableList<String> = mutableListOf(),
    var endText: String = "",
    var hook: Boolean = false,
    var promoUrl: String = "",
    var tagline: String = "",
    var popups: MutableList<String> = mutableListOf(),
    var kind: String = "" // BLUE PHONE EDIT: music, tool or game, from the app list
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("url", url)
        .put("captions", JSONArray(captions)).put("endText", endText).put("hook", hook)
        .put("promoUrl", promoUrl).put("tagline", tagline).put("popups", JSONArray(popups)).put("kind", kind)

    companion object {
        fun fromJson(o: JSONObject): GameProfile {
            val caps = mutableListOf<String>()
            val a = o.optJSONArray("captions") ?: JSONArray()
            for (i in 0 until a.length()) caps.add(a.optString(i))
            val pops = mutableListOf<String>()
            val pa = o.optJSONArray("popups") ?: JSONArray()
            for (i in 0 until pa.length()) pops.add(pa.optString(i))
            return GameProfile(
                o.optString("id"), o.optString("name"), o.optString("url"),
                caps, o.optString("endText"), o.optBoolean("hook"),
                o.optString("promoUrl"), o.optString("tagline"), pops, o.optString("kind")
            )
        }
    }
}

data class Seg(val from: Long, val to: Long, val speed: Float = 1f) {
    val outMs: Long get() = ((to - from) / speed).toLong()
    fun encode() = "$from-$to@$speed"
    companion object {
        fun parse(s: String): Seg? {
            val sp = s.substringAfter('@', "1").toFloatOrNull() ?: 1f
            val a = s.substringBefore('@').split("-")
            if (a.size != 2) return null
            val f = a[0].toLongOrNull() ?: return null
            val t = a[1].toLongOrNull() ?: return null
            return Seg(f, t, sp)
        }
    }
}

data class ClipRecord(
    val id: String,
    val uri: String,
    val gameName: String,
    var caption: String,
    val source: String,
    val startMs: Long,
    val endMs: Long,
    val gameId: String,
    val createdAt: Long,
    val segments: String = "",
    val rapid: Boolean = false,
    val theme: String = "plain",
    val music: String = "",
    val store: String = "",
    val mode: String = "" // BLUE PHONE EDIT: "demo" keeps the app's own sound
) {
    fun segs(): List<Seg> = segments.split(";").mapNotNull { Seg.parse(it) }.ifEmpty { listOf(Seg(startMs, endMs)) }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("gameName", gameName).put("caption", caption)
        .put("source", source).put("startMs", startMs).put("endMs", endMs)
        .put("gameId", gameId).put("createdAt", createdAt)
        .put("segments", segments).put("rapid", rapid).put("theme", theme).put("music", music)
        .put("store", store).put("mode", mode)

    companion object {
        fun encode(r: List<Seg>) = r.joinToString(";") { it.encode() }
        fun fromJson(o: JSONObject) = ClipRecord(
            o.optString("id"), o.optString("uri"), o.optString("gameName"),
            o.optString("caption"), o.optString("source"), o.optLong("startMs"),
            o.optLong("endMs"), o.optString("gameId"), o.optLong("createdAt"),
            o.optString("segments"), o.optBoolean("rapid"), o.optString("theme", "plain"), o.optString("music"),
            o.optString("store"), o.optString("mode")
        )
    }
}

data class GameEvent(val ms: Long, val type: String)

data class Session(
    val id: String,
    val videoPath: String,
    val gameId: String,
    val gameName: String,
    val url: String,
    val createdAt: Long,
    val clipLenSec: Int,
    val taps: List<Long>,
    val marks: List<Long>,
    val events: List<GameEvent>,
    val quiet: List<Pair<Long, Long>> = emptyList() // BLUE PHONE EDIT: when the record buttons were on screen
) {
    fun toJson(): JSONObject {
        val ev = JSONArray()
        events.forEach { ev.put(JSONObject().put("ms", it.ms).put("type", it.type)) }
        return JSONObject()
            .put("id", id).put("videoPath", videoPath).put("gameId", gameId)
            .put("gameName", gameName).put("url", url).put("createdAt", createdAt)
            .put("clipLenSec", clipLenSec)
            .put("taps", JSONArray(taps)).put("marks", JSONArray(marks)).put("events", ev)
            .put("quiet", JSONArray(quiet.flatMap { listOf(it.first, it.second) }))
    }

    companion object {
        fun fromJson(o: JSONObject): Session {
            fun longs(a: JSONArray?): List<Long> {
                if (a == null) return emptyList()
                return (0 until a.length()).map { a.optLong(it) }
            }
            val evA = o.optJSONArray("events") ?: JSONArray()
            val ev = (0 until evA.length()).map {
                val e = evA.getJSONObject(it); GameEvent(e.optLong("ms"), e.optString("type"))
            }
            return Session(
                o.optString("id"), o.optString("videoPath"), o.optString("gameId"),
                o.optString("gameName"), o.optString("url"), o.optLong("createdAt"),
                o.optInt("clipLenSec", 15),
                longs(o.optJSONArray("taps")), longs(o.optJSONArray("marks")), ev,
                longs(o.optJSONArray("quiet")).chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }
            )
        }
    }
}

object Store {
    private lateinit var ctx: Context
    private val prefs by lazy { ctx.getSharedPreferences("cliprig_v1", Context.MODE_PRIVATE) }

    fun init(c: Context) { ctx = c.applicationContext }

    val rawDir: File get() = File(ctx.filesDir, "raw").apply { mkdirs() }
    val workDir: File get() = File(ctx.cacheDir, "work").apply { mkdirs() }

    var clipLenSec: Int
        get() = prefs.getInt("clipLenSec", 15)
        set(v) = prefs.edit().putInt("clipLenSec", v).apply()
    var clipCount: Int
        get() = prefs.getInt("clipCount2", 8)
        set(v) = prefs.edit().putInt("clipCount2", v).apply()
    var musicOn: Boolean
        get() = prefs.getBoolean("musicOn", true)
        set(v) = prefs.edit().putBoolean("musicOn", v).apply()
    var defaultPromo: String
        get() = prefs.getString("defaultPromo", "") ?: ""
        set(v) = prefs.edit().putString("defaultPromo", v).apply()
    var defaultTagline: String
        get() = prefs.getString("defaultTagline", "") ?: ""
        set(v) = prefs.edit().putString("defaultTagline", v).apply()
    var defaultPopups: List<String>
        get() = (prefs.getString("defaultPopups", "") ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = prefs.edit().putString("defaultPopups", v.joinToString("\n")).apply()
    var musicMode: String
        get() = prefs.getString("musicMode", if (prefs.getBoolean("musicOn", true)) "Random" else "Off") ?: "Random"
        set(v) = prefs.edit().putString("musicMode", v).apply()
    var musicQueue: List<String>
        get() = (prefs.getString("musicQueue", "") ?: "").split("\n").filter { it.isNotBlank() }
        set(v) = prefs.edit().putString("musicQueue", v.joinToString("\n")).apply()
    var queueIndex: Int
        get() = prefs.getInt("queueIndex", 0)
        set(v) = prefs.edit().putInt("queueIndex", v).apply()
    var musicStartSec: Int
        get() = prefs.getInt("musicStartSec", 0)
        set(v) = prefs.edit().putInt("musicStartSec", v).apply()
    var musicFolder: String
        get() = prefs.getString("musicFolder", "") ?: ""
        set(v) = prefs.edit().putString("musicFolder", v).apply()
    var musicVolume: Int
        get() = prefs.getInt("musicVolume", 70)
        set(v) = prefs.edit().putInt("musicVolume", v).apply()
    var gameVolume: Int
        get() = prefs.getInt("gameVolume2", 0)
        set(v) = prefs.edit().putInt("gameVolume2", v).apply()
    var captionStyle: String
        get() = prefs.getString("captionStyle", "Top") ?: "Top"
        set(v) = prefs.edit().putString("captionStyle", v).apply()
    var framing: String
        get() = prefs.getString("framing2", "Top") ?: "Top"
        set(v) = prefs.edit().putString("framing2", v).apply()
    var titleCards: Boolean
        get() = prefs.getBoolean("titleCards", true)
        set(v) = prefs.edit().putBoolean("titleCards", v).apply()
    var rawKeepDays: Int
        get() = prefs.getInt("rawKeepDays", 7)
        set(v) = prefs.edit().putInt("rawKeepDays", v).apply()
    var theme: String
        get() = prefs.getString("theme", "comic") ?: "comic"
        set(v) = prefs.edit().putString("theme", v).apply()
    var introOn: Boolean
        get() = prefs.getBoolean("introOn", true)
        set(v) = prefs.edit().putBoolean("introOn", v).apply()
    // BLUE PHONE EDIT: app demos and clean recording.
    var demoSec: Int
        get() = prefs.getInt("demoSec", 20)
        set(v) = prefs.edit().putInt("demoSec", v).apply()
    var demoTheme: String
        get() = prefs.getString("demoTheme", "pedal") ?: "pedal"
        set(v) = prefs.edit().putString("demoTheme", v).apply()
    var faceCam: Boolean // BLUE PHONE EDIT: front camera window while an app records
        get() = prefs.getBoolean("faceCam", false)
        set(v) = prefs.edit().putBoolean("faceCam", v).apply()
    var faceSize: Int
        get() = prefs.getInt("faceSize", 1)
        set(v) = prefs.edit().putInt("faceSize", v).apply()
    var faceX: Float
        get() = prefs.getFloat("faceX", 0.04f)
        set(v) = prefs.edit().putFloat("faceX", v).apply()
    var faceY: Float
        get() = prefs.getFloat("faceY", 0.05f)
        set(v) = prefs.edit().putFloat("faceY", v).apply()
    var touchDots: Boolean
        get() = prefs.getBoolean("touchDots", true)
        set(v) = prefs.edit().putBoolean("touchDots", v).apply()
    var hideButtons: Boolean
        get() = prefs.getBoolean("hideButtons", true)
        set(v) = prefs.edit().putBoolean("hideButtons", v).apply()
    var sideways: Boolean
        get() = prefs.getBoolean("sideways", false)
        set(v) = prefs.edit().putBoolean("sideways", v).apply()
    var beatCuts: Boolean
        get() = prefs.getBoolean("beatCuts", true)
        set(v) = prefs.edit().putBoolean("beatCuts", v).apply()
    /** What went wrong on the last job, in one line. Shown in the Library until it is dismissed. */
    var problem: String
        get() = prefs.getString("problem", "") ?: ""
        set(v) = prefs.edit().putString("problem", v).apply()
    // BLUE PHONE EDIT: ad montage length and the length of each cut inside it.
    var punchlines: List<String>
        get() = (prefs.getString("punchlines", "") ?: "").split("\n").filter { it.isNotBlank() }
        set(v) = prefs.edit().putString("punchlines", v.joinToString("\n")).apply()
    var shoutMode: String
        get() = prefs.getString("shoutMode", "Random") ?: "Random"
        set(v) = prefs.edit().putString("shoutMode", v).apply()
    var shoutCount: Int
        get() = prefs.getInt("shoutCount", 0)
        set(v) = prefs.edit().putInt("shoutCount", v).apply()
    var playOffline: Boolean
        get() = prefs.getBoolean("playLocalFirst", true)
        set(v) = prefs.edit().putBoolean("playLocalFirst", v).apply()
    var appsLoaded: Boolean
        get() = prefs.getBoolean("appsLoaded", false)
        set(v) = prefs.edit().putBoolean("appsLoaded", v).apply()
    var offlineBase: String
        get() = prefs.getString("offlineBase", "localhost:8000") ?: "localhost:8000"
        set(v) = prefs.edit().putString("offlineBase", v).apply()
    var look: String
        get() = prefs.getString("look", null) ?: if (darkMode) "Dark" else "Light"
        set(v) = prefs.edit().putString("look", v).apply()
    var darkMode: Boolean
        get() = prefs.getBoolean("darkMode", false)
        set(v) = prefs.edit().putBoolean("darkMode", v).apply()
    // BLUE PHONE EDIT: TV Wall look size and set style.
    var tvWallSize: Int
        get() = prefs.getInt("tvWallSize", 12)
        set(v) = prefs.edit().putInt("tvWallSize", v).apply()
    var tvWallStyle: String
        get() = prefs.getString("tvWallStyle", "Wood") ?: "Wood"
        set(v) = prefs.edit().putString("tvWallStyle", v).apply()
    var appsVersion: Int
        get() = prefs.getInt("appsVersion", 0)
        set(v) = prefs.edit().putInt("appsVersion", v).apply()
    var tvWallAdded: Boolean
        get() = prefs.getBoolean("tvWallAdded", false)
        set(v) = prefs.edit().putBoolean("tvWallAdded", v).apply()
    var adSec: Int
        get() = prefs.getInt("adSec", 30)
        set(v) = prefs.edit().putInt("adSec", v).apply()
    var cutSec: Int
        get() = prefs.getInt("cutSec", 3)
        set(v) = prefs.edit().putInt("cutSec", v).apply()
    var clipStyle: String
        get() = (prefs.getString("clipStyle", "Highlights and rapid fire") ?: "").let { if (it == "Both" || it.isEmpty()) "Highlights and rapid fire" else it }
        set(v) = prefs.edit().putString("clipStyle", v).apply()
    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit().putFloat("speed", v).apply()
    var source: String
        get() = prefs.getString("source", "Browser") ?: "Browser"
        set(v) = prefs.edit().putString("source", v).apply()
    var inboxFilter: String
        get() = prefs.getString("inboxFilter", "Screen") ?: "Screen"
        set(v) = prefs.edit().putString("inboxFilter", v).apply()
    var lastGameId: String
        get() = prefs.getString("lastGameId", "") ?: ""
        set(v) = prefs.edit().putString("lastGameId", v).apply()
    var lastUrl: String
        get() = prefs.getString("lastUrl", "") ?: ""
        set(v) = prefs.edit().putString("lastUrl", v).apply()
    var defaultCaptions: List<String>
        get() = (prefs.getString("defaultCaptions", null)
            ?: "wait for it\nthis run was unreal\nhow did that work\none more try\nnailed it\nclosest call yet")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = prefs.edit().putString("defaultCaptions", v.joinToString("\n")).apply()

    // GREEN PHONE EDIT: ad footer list, publish key, and radio promo settings.
    var adsJson: String
        get() = prefs.getString("adsJson", "") ?: ""
        set(v) = prefs.edit().putString("adsJson", v).apply()
    // PURPLE PHONE EDIT: the campaign calendar, kept beside the ad list.
    var campaignsJson: String
        get() = prefs.getString("campaignsJson", "") ?: ""
        set(v) = prefs.edit().putString("campaignsJson", v).apply()
    var githubKey: String
        get() = prefs.getString("githubKey", "") ?: ""
        set(v) = prefs.edit().putString("githubKey", v).apply()
    var elevenKey: String
        get() = prefs.getString("elevenKey", "") ?: ""
        set(v) = prefs.edit().putString("elevenKey", v).apply()
    var elevenVoiceId: String
        get() = prefs.getString("elevenVoiceId", "") ?: ""
        set(v) = prefs.edit().putString("elevenVoiceId", v).apply()
    var elevenVoiceName: String
        get() = prefs.getString("elevenVoiceName", "") ?: ""
        set(v) = prefs.edit().putString("elevenVoiceName", v).apply()
    var radioMood: Int
        get() = prefs.getInt("radioMood", 1)
        set(v) = prefs.edit().putInt("radioMood", v).apply()
    var radioScript: String
        get() = prefs.getString("radioScript", "") ?: ""
        set(v) = prefs.edit().putString("radioScript", v).apply()
    // BLUE PHONE EDIT: ad kit games, the store end cards lead with, and the look for store versions.
    var kitJson: String
        get() = prefs.getString("kitJson", "") ?: ""
        set(v) = prefs.edit().putString("kitJson", v).apply()
    var kitLead: String
        get() = prefs.getString("kitLead", "itch.io") ?: "itch.io"
        set(v) = prefs.edit().putString("kitLead", v).apply()
    var kitTheme: String
        get() = prefs.getString("kitTheme", "showcase") ?: "showcase"
        set(v) = prefs.edit().putString("kitTheme", v).apply()
    var kitCards: Boolean
        get() = prefs.getBoolean("kitCards", true)
        set(v) = prefs.edit().putBoolean("kitCards", v).apply()
    val radioDir: File get() = File(ctx.filesDir, "radio").apply { mkdirs() }

    fun games(): MutableList<GameProfile> {
        val a = JSONArray(prefs.getString("games", "[]"))
        return (0 until a.length()).map { GameProfile.fromJson(a.getJSONObject(it)) }.toMutableList()
    }

    fun saveGames(list: List<GameProfile>) {
        val a = JSONArray(); list.forEach { a.put(it.toJson()) }
        prefs.edit().putString("games", a.toString()).apply()
    }

    fun game(id: String): GameProfile? = games().firstOrNull { it.id == id }

    @Synchronized
    fun upsertGame(g: GameProfile) {
        val list = games()
        val i = list.indexOfFirst { it.id == g.id }
        if (i >= 0) list[i] = g else list.add(g)
        saveGames(list)
    }

    fun deleteGame(id: String) = saveGames(games().filter { it.id != id })

    fun clips(): MutableList<ClipRecord> {
        val a = JSONArray(prefs.getString("clips", "[]"))
        return (0 until a.length()).map { ClipRecord.fromJson(a.getJSONObject(it)) }.toMutableList()
    }

    @Synchronized
    fun saveClips(list: List<ClipRecord>) {
        val a = JSONArray(); list.forEach { a.put(it.toJson()) }
        prefs.edit().putString("clips", a.toString()).apply()
    }

    @Synchronized
    fun addClip(c: ClipRecord) { val l = clips(); l.add(0, c); saveClips(l) }

    @Synchronized
    fun replaceClip(c: ClipRecord) {
        val l = clips(); val i = l.indexOfFirst { it.id == c.id }
        if (i >= 0) l[i] = c else l.add(0, c)
        saveClips(l)
    }

    @Synchronized
    fun removeClip(id: String) = saveClips(clips().filter { it.id != id })

    fun doneInbox(): Set<String> = prefs.getStringSet("doneInbox", emptySet()) ?: emptySet()
    fun markInboxDone(uri: String) {
        val s = doneInbox().toMutableSet(); s.add(uri)
        prefs.edit().putStringSet("doneInbox", s).apply()
    }

    fun saveSession(s: Session) {
        File(rawDir, "${s.id}.json").writeText(s.toJson().toString())
    }

    fun loadSession(id: String): Session? {
        val f = File(rawDir, "$id.json")
        if (!f.exists()) return null
        return runCatching { Session.fromJson(JSONObject(f.readText())) }.getOrNull()
    }

    fun sessionForVideo(path: String): Session? =
        rawDir.listFiles()?.filter { it.name.endsWith(".json") }?.firstNotNullOfOrNull { f ->
            loadSession(f.name.removeSuffix(".json"))?.takeIf { it.videoPath == path }
        }

    // BLUE PHONE EDIT: tracks which recordings already had their clips cut.
    fun markSessionTry(id: String) {
        val f = File(rawDir, "$id.tries")
        val n = runCatching { f.readText().trim().toInt() }.getOrDefault(0)
        runCatching { f.writeText((n + 1).toString()) }
    }

    fun markSessionDone(id: String) { runCatching { File(rawDir, "$id.done").writeText("1") } }

    fun pendingSessions(): List<Session> {
        val firstRun = !prefs.getBoolean("resumeReady", false)
        val oldCutoff = System.currentTimeMillis() - 12 * 3_600_000L
        val used = clips().map { it.source }.toSet()
        val out = mutableListOf<Session>()
        rawDir.listFiles()?.filter { it.name.endsWith(".json") }?.forEach { f ->
            val id = f.name.removeSuffix(".json")
            if (File(rawDir, "$id.done").exists()) return@forEach
            val s = loadSession(id) ?: return@forEach
            val video = File(s.videoPath)
            val src = android.net.Uri.fromFile(video).toString()
            val tries = runCatching { File(rawDir, "$id.tries").readText().trim().toInt() }.getOrDefault(0)
            when {
                !video.exists() || video.length() == 0L -> markSessionDone(id)
                src in used && tries == 0 -> markSessionDone(id)
                firstRun && s.createdAt < oldCutoff -> markSessionDone(id)
                tries >= 2 -> markSessionDone(id)
                else -> out.add(s)
            }
        }
        prefs.edit().putBoolean("resumeReady", true).apply()
        return out.sortedBy { it.createdAt }
    }

    fun cleanupRaw() {
        val cutoff = System.currentTimeMillis() - rawKeepDays * 86_400_000L
        rawDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    }
}
