@file:Suppress("PackageDirectoryMismatch")
package com.sudosilo.cliprig.desk

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.sudosilo.cliprig.AdKit
import com.sudosilo.cliprig.ClipRecord
import com.sudosilo.cliprig.GameProfile
import com.sudosilo.cliprig.Pipeline
import com.sudosilo.cliprig.Store
import com.sudosilo.cliprig.ThemeBook
import java.io.File
import kotlin.system.exitProcess

// BLUE PHONE EDIT: ClipRig from the command line on Ubuntu.

private val HELP = """
ClipRig for Ubuntu

  cliprig cut VIDEO [settings]            cut clips from a recording
  cliprig record GAME [settings]          play a game from your list, or any address, then cut clips from it
  cliprig video SONG --from "APP|APP"      a music video cut to the beat, from a song or a folder of songs
  cliprig library                         list the finished clips
  cliprig recut CLIP [settings]           cut that recording again
  cliprig restyle CLIP --look LOOK        put a different look on a clip
  cliprig caption CLIP                    same clip, new caption
  cliprig song CLIP --music FILE          same clip, new song
  cliprig stores CLIP                     one copy per store
  cliprig poster GAME                     store posters
  cliprig games [WORDS]                   search your games
  cliprig games add NAME ADDRESS          add one
  cliprig looks                           list the looks
  cliprig set NAME VALUE                  change a setting for good
  cliprig settings                        show the settings

Settings, for one run
  --game NAME        which game the video is
  --style STYLE      highlights, rapid, both, fast, demo, everything
  --look LOOK        a look from the looks list, or random
  --length SEC       length of each clip         --clips N       how many highlight clips
  --ad SEC           length of a rapid fire ad   --cut SEC       length of each cut in it
  --demo SEC         length of a demo            --speed X       highlight speed
  --music PATH       a song or a folder of songs, or off
  --music-start SEC  where the song starts       --music-volume N   --game-volume N
  --caption TEXT     --tagline TEXT  --end TEXT  --popups "A|B|C"   --shouts "A|B|C"
  --captions top, bottom or off      --framing top, fill or fit
  --no-intro   --no-cards   --no-beat            --out FOLDER

Settings for record
  --seconds N        how long to record          --play FILE     steps to play, one per line
  --bot FILE         a script run in the page    --wait SEC      settle time before recording
  --wide             hold the phone sideways     --no-dots       hide the touch dots
  --no-clips         only record                 --scale N       sharpness, two or three

Settings for video
  --from "A|B|C"     apps from your list, addresses, videos or folders of videos, mixed however you like
  --tall             for a phone screen, instead of wide      --seconds N   how long to film each app
  --every N          beats in each shot, instead of following the loudness
  --music-start SEC  start partway in            --length SEC  only make this much
  --plays FOLDER     steps for each app, in a file named after it, one step for each beat
  --no-taps          do not play the apps        --no-bars     no sound bars
  --no-names         no app names on the picture

Steps for --play:  tap X Y   hold X Y MS   drag X Y X Y MS   click WORDS   key NAME   wait MS   star   js CODE
A line that says record marks where recording starts. X and Y run from zero to one across the screen.
""".trimIndent()

private class Stop(m: String) : Exception(m)

private val FLAGS = setOf("no-intro", "no-cards", "no-beat", "wide", "no-dots", "no-clips", "tall", "no-taps", "no-bars", "no-names")
private val VALUES = setOf("game", "style", "look", "length", "clips", "ad", "cut", "demo", "speed", "music", "music-start", "music-volume", "game-volume",
    "caption", "tagline", "end", "popups", "shouts", "captions", "framing", "out", "seconds", "play", "bot", "wait", "scale", "from", "every", "plays")

private fun num(k: String, v: String, r: IntRange): Int = v.toIntOrNull()?.takeIf { it in r } ?: throw Stop("--$k needs a whole number from ${r.first} to ${r.last}")

private fun setting(k: String, v: String) {
    when (k) {
        "style" -> Store.clipStyle = mapOf("highlights" to "Highlights", "rapid" to "Rapid fire", "both" to "Highlights and rapid fire", "fast" to "Fast forward", "demo" to "Demo", "everything" to "Everything")[v.lowercase()]
            ?: throw Stop("--style can be highlights, rapid, both, fast, demo or everything")
        "look" -> { val id = look(v); Store.theme = id; Store.demoTheme = if (id == "random") "" else id; if (id != "random") Store.kitTheme = id }
        "length" -> Store.clipLenSec = num(k, v, 3..180)
        "clips" -> Store.clipCount = num(k, v, 1..40)
        "ad" -> Store.adSec = num(k, v, 5..180)
        "cut" -> Store.cutSec = num(k, v, 1..15)
        "demo" -> Store.demoSec = num(k, v, 5..180)
        "speed" -> Store.speed = v.toFloatOrNull()?.takeIf { it in 0.5f..16f } ?: throw Stop("--speed runs from 0.5 to 16")
        "music" -> if (v == "off") Store.musicMode = "Off" else {
            val f = File(v).absoluteFile
            if (!f.exists()) throw Stop("There is no song or folder at $f")
            Store.musicFolder = Uri.fromFile(f).toString(); Store.musicMode = "Random"
        }
        "music-start" -> Store.musicStartSec = num(k, v, 0..3600)
        "music-volume" -> Store.musicVolume = num(k, v, 0..100)
        "game-volume" -> Store.gameVolume = num(k, v, 0..100)
        "captions" -> Store.captionStyle = when (v.lowercase()) { "top" -> "Top"; "bottom" -> "Bottom"; "off" -> "Off"; else -> throw Stop("--captions can be top, bottom or off") }
        "framing" -> Store.framing = when (v.lowercase()) { "top" -> "Top"; "fill" -> "Fill"; "fit" -> "Fit"; else -> throw Stop("--framing can be top, fill or fit") }
        "shouts" -> { Store.punchlines = words(v); Store.shoutMode = "In order" }
        "no-intro" -> Store.introOn = false
        "no-cards" -> Store.titleCards = false
        "no-beat" -> Store.beatCuts = false
        "no-dots" -> Store.touchDots = false
        "intro" -> Store.introOn = v == "on"
        "cards" -> Store.titleCards = v == "on"
        "beat" -> Store.beatCuts = v == "on"
        "dots" -> Store.touchDots = v == "on"
        "tagline" -> Store.defaultTagline = v
        else -> throw Stop("There is no setting called $k")
    }
}

private fun words(v: String) = v.split("|").map { it.trim() }.filter { it.isNotEmpty() }
private fun look(v: String): String = if (v == "random") v else ThemeBook.all.firstOrNull { it.id == v.lowercase() || it.label.equals(v, true) }?.id
    ?: throw Stop("There is no look called $v. The looks are " + ThemeBook.all.joinToString(", ") { it.id })

private fun clip(q: String?): ClipRecord {
    val l = Store.clips()
    if (q == null) throw Stop("Say which clip, by its id from cliprig library")
    return (if (q == "last") l.firstOrNull() else l.firstOrNull { it.id == q }) ?: throw Stop("There is no clip called $q")
}

private fun work(ctx: Context, start: () -> Unit) {
    val before = Store.clips().associate { it.id to it.uri }
    Store.problem = ""
    var last = ""; val tty = System.console() != null && System.getenv("TERM") != null
    val seen = java.util.concurrent.atomic.AtomicBoolean(false)
    start()
    while (true) {
        val s = Pipeline.status
        if (s.running) seen.set(true)
        if (s.text.isNotBlank() && s.text != last) { println(s.text); last = s.text }
        else if (tty && s.running) print("\r${(s.progress * 100).toInt()} percent \r")
        if (seen.get() && !s.running) break
        Thread.sleep(40)
    }
    val made = Store.clips().filter { before[it.id] != it.uri }
    made.reversed().forEach { println("${it.id}  ${Uri.parse(it.uri).path}") }
    if (Store.problem.isNotBlank()) { System.err.println(Store.problem); if (made.isEmpty()) exitProcess(1) }
    else if (made.isEmpty()) { System.err.println(last.ifBlank { "Nothing was made" }); exitProcess(1) }
}

fun main(args: Array<String>) {
    val home = System.getProperty("user.home")
    val data = System.getenv("CLIPRIG_HOME")?.let { File(it) } ?: File(home, ".local/share/cliprig")
    val plain = ArrayList<String>(); val opts = LinkedHashMap<String, String>()
    try {
        var i = 0
        while (i < args.size) {
            val a = args[i++]
            if (!a.startsWith("--")) { plain.add(a); continue }
            val k = a.removePrefix("--").substringBefore('=')
            when {
                k == "help" -> { println(HELP); return }
                k in FLAGS -> opts[k] = ""
                k !in VALUES -> throw Stop("There is no setting called --$k")
                '=' in a -> opts[k] = a.substringAfter('=')
                i < args.size -> opts[k] = args[i++]
                else -> throw Stop("--$k needs something after it")
            }
        }
        val videos = File(opts["out"] ?: System.getenv("CLIPRIG_OUT") ?: "$home/Videos/cliprig").absoluteFile
        val ctx = Context(File(data, "files").apply { mkdirs() }, File(data, "cache").apply { mkdirs() }, videos)
        Store.init(ctx)
        // Old recordings clear out after the same number of days as on the phone. Clips stay.
        Store.cleanupRaw()
        if (Store.games().isEmpty() && plain.isNotEmpty()) Apps.load(ctx)
        run(ctx, plain, opts, videos)
    } catch (e: Stop) { System.err.println(e.message); exitProcess(2) }
    catch (e: Exception) { System.err.println(e.message ?: e.toString()); if (System.getenv("CLIPRIG_LOG") != null) e.printStackTrace(); exitProcess(1) }
    exitProcess(0)
}

private fun run(ctx: Context, a: List<String>, o: Map<String, String>, videos: File) {
    // Words given for one run go on a borrowed copy of the game, so the saved one keeps its own.
    fun dress(g: GameProfile): GameProfile {
        o["caption"]?.let { g.captions = mutableListOf(it) }
        o["tagline"]?.let { g.tagline = it }
        o["end"]?.let { g.endText = it.replace("\\n", "\n") }
        o["popups"]?.let { g.popups = words(it).toMutableList() }
        if (Store.game(g.id) != null || o.keys.any { it in setOf("caption", "tagline", "end", "popups") } || g.name.isNotBlank()) Store.upsertGame(g)
        return g
    }
    fun once() { ctx.prefs.temporary = true; o.forEach { (k, v) -> if (k !in setOf("game", "caption", "tagline", "end", "popups", "out", "seconds", "play", "bot", "wait", "wide", "no-clips", "scale")) setting(k, v) } }

    // Finished clips have to be written down for good even while one run settings are in force.
    fun keep(f: () -> Unit) { f(); val clips = Store.clips(); ctx.prefs.temporary = false; Store.saveClips(clips) }

    when (a.firstOrNull()) {
        null, "help" -> println(HELP)
        "cut" -> {
            val f = File(a.getOrNull(1) ?: throw Stop("Say which video to cut")).absoluteFile
            if (!f.exists()) throw Stop("There is no video at $f")
            if (Ff.probe(f.path).width == 0) throw Stop("That file has no picture in it")
            once()
            val g = dress(o["game"]?.let { q -> Apps.find(q, true) ?: GameProfile(name = q) } ?: GameProfile(name = ""))
            keep { work(ctx) { Pipeline.fromUri(ctx, Uri.fromFile(f), g.id, false) } }
        }
        "record" -> {
            val q = a.getOrNull(1) ?: throw Stop("Say which game to record")
            val isLink = "://" in q || File(q).exists()
            once()
            val g = dress(Apps.find(o["game"] ?: q, isLink) ?: if (isLink) GameProfile(name = o["game"] ?: "", url = q) else throw Stop("There is no game called $q. Try cliprig games"))
            fun file(k: String) = o[k]?.let { File(it).also { f -> if (!f.exists()) throw Stop("There is no file at $f") } }
            val p = Recorder.Plan(if (isLink) q else g.url, g.id, g.name, num("seconds", o["seconds"] ?: "45", 3..1800), file("play"), file("bot"),
                num("wait", o["wait"] ?: "2", 0..120) * 1000L, "wide" in o, num("scale", o["scale"] ?: "2", 1..3))
            println("Recording ${g.name.ifBlank { p.url }}")
            val s = Recorder.record(p) { n -> ctx.assets.open(n).use { it.readBytes() } }
            println("Recorded ${s.videoPath}")
            if ("no-clips" in o) { ctx.prefs.temporary = false; return }
            keep { work(ctx) { Pipeline.fromSession(ctx, s) } }
        }
        // BLUE PHONE EDIT: music videos cut to the beat.
        "video" -> {
            val f = File(a.getOrNull(1) ?: throw Stop("Say which song")).absoluteFile
            if (!f.exists()) throw Stop("There is no song or folder at $f")
            val songs = if (f.isDirectory) f.listFiles()!!.filter { it.extension.lowercase() in setOf("mp3", "wav", "m4a", "flac", "ogg", "opus", "aac") }.sorted() else listOf(f)
            if (songs.isEmpty()) throw Stop("There are no songs in $f")
            songs.forEach { if (!Ff.probe(it.path).hasSound) throw Stop("${it.name} has no sound in it") }
            val from = words(o["from"] ?: throw Stop("Say what to film, with --from"))
            val plays = o["plays"]?.let { File(it).also { d -> if (!d.isDirectory) throw Stop("There is no folder at $d") } }
            ctx.prefs.temporary = true
            if ("no-dots" in o) Store.touchDots = false
            var bad = 0
            for (s in songs) try {
                println(SongVideo.make(SongVideo.Plan(s, from, plays, "tall" in o, num("seconds", o["seconds"] ?: "40", 5..600), num("every", o["every"] ?: "0", 0..64), num("music-start", o["music-start"] ?: "0", 0..86400) * 1000L,
                    num("length", o["length"] ?: "0", 0..86400) * 1000L, "no-bars" !in o, "no-names" !in o, "no-taps" !in o, num("wait", o["wait"] ?: "3", 0..120) * 1000L, videos)) { n -> ctx.assets.open(n).use { it.readBytes() } }.path)
            } catch (e: Stop) { throw e } catch (e: Exception) { if (songs.size == 1) throw e; bad++; System.err.println("${s.name} did not work. ${e.message}") }
            if (bad > 0) exitProcess(1)
        }
        "recut" -> { val c = clip(a.getOrNull(1)); once(); Store.game(c.gameId)?.let { dress(it) }; keep { work(ctx) { Pipeline.recut(ctx, c) } } }
        "restyle" -> { val c = clip(a.getOrNull(1)); if ("look" !in o) throw Stop("Say which look, with --look"); once(); keep { work(ctx) { Pipeline.restyle(ctx, c) } } }
        "caption" -> { val c = clip(a.getOrNull(1)); once(); keep { work(ctx) { Pipeline.regenerate(ctx, c) } } }
        "song" -> { val c = clip(a.getOrNull(1)); once(); keep { work(ctx) { Pipeline.newMusic(ctx, c) } } }
        "stores" -> { val c = clip(a.getOrNull(1)); once(); keep { work(ctx) { Pipeline.storeVersions(ctx, c) } } }
        "poster" -> {
            val g = AdKit.forName(a.getOrNull(1) ?: throw Stop("Say which game")) ?: throw Stop("That game is not in the ad kit. The kit has " + AdKit.games().joinToString(", ") { it.name })
            val hero = AdKit.hero(ctx, g)
            for (sq in listOf(false, true)) println(AdKit.savePoster(ctx, AdKit.poster(g, Store.kitLead, sq, hero), g, Store.kitLead, sq)?.path)
        }
        "library" -> Store.clips().ifEmpty { println("No clips yet"); null }?.forEach { println("${it.id}  ${it.gameName}  ${it.theme}  ${Uri.parse(it.uri).path}") }
        "looks" -> ThemeBook.all.forEach { println("${it.id.padEnd(12)}${it.label}. ${it.blurb}") }
        "games" -> when (a.getOrNull(1)) {
            "add" -> { Store.upsertGame(GameProfile(name = a.getOrNull(2) ?: throw Stop("Say its name"), url = a.getOrNull(3) ?: throw Stop("Say its address"))); println("Added ${a[2]}") }
            "refresh" -> println("Added ${Apps.load(ctx)} apps")
            else -> { val w = a.drop(1).joinToString(" ").lowercase(); Store.games().filter { w in "${it.name} ${it.url} ${it.kind}".lowercase() }.forEach { println("${it.name}  ${it.url}") } }
        }
        "set" -> { setting(a.getOrNull(1) ?: throw Stop("Say which setting"), a.drop(2).joinToString(" ").ifBlank { throw Stop("Say what to set it to") }); println("Saved") }
        "settings" -> listOf("style" to Store.clipStyle, "look" to Store.theme, "length" to Store.clipLenSec, "clips" to Store.clipCount, "ad" to Store.adSec, "cut" to Store.cutSec, "demo" to Store.demoSec,
            "speed" to Store.speed, "music" to Store.musicFolder.ifBlank { "none" }, "music-start" to Store.musicStartSec, "music-volume" to Store.musicVolume, "game-volume" to Store.gameVolume,
            "captions" to Store.captionStyle, "framing" to Store.framing, "intro" to Store.introOn, "cards" to Store.titleCards, "beat" to Store.beatCuts, "dots" to Store.touchDots).forEach { (k, v) -> println("${k.padEnd(14)}$v") }
        "shots" -> { // one sheet per look, for checking them
            val out = File(a.getOrNull(1) ?: "cliprig-shots").apply { mkdirs() }
            ThemeBook.all.forEach { t -> Shots.sheet(t).let { b -> File(out, "${t.id}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
            println(out.absolutePath)
        }
        else -> throw Stop("I do not know the command ${a[0]}. Try cliprig help")
    }
}
