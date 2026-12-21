package com.sudosilo.cliprig

// GREEN PHONE EDIT: Radio tab. Writes a radio style promo script for one of the ads
// and voices it with ElevenLabs, then keeps the segments to play and share.

import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Eleven {
    private const val API = "https://api.elevenlabs.io/v1"

    data class Voice(val id: String, val name: String)

    // Stability, similarity, style for each delivery.
    val MOODS = listOf(
        Triple(0.75, 0.75, 0.1),
        Triple(0.4, 0.8, 0.55),
        Triple(0.2, 0.85, 0.9)
    )
    val MOOD_LABELS = listOf("Calm and clear", "Radio host energy", "Big and dramatic")

    suspend fun voices(key: String): List<Voice>? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$API/voices").openConnection() as HttpURLConnection
            c.setRequestProperty("xi-api-key", key)
            c.connectTimeout = 15000; c.readTimeout = 20000
            if (c.responseCode != 200) return@runCatching null
            val a = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("voices") ?: return@runCatching null
            (0 until a.length()).map { val o = a.getJSONObject(it); Voice(o.optString("voice_id"), o.optString("name")) }
                .filter { it.id.isNotEmpty() }
        }.getOrNull()
    }

    // Returns null when the file was written, or a short reason it failed.
    suspend fun speak(key: String, voiceId: String, text: String, mood: Int, out: File): String? = withContext(Dispatchers.IO) {
        runCatching {
            val m = MOODS[mood.coerceIn(0, MOODS.size - 1)]
            val body = JSONObject()
                .put("text", text)
                .put("model_id", "eleven_multilingual_v2")
                .put("voice_settings", JSONObject()
                    .put("stability", m.first).put("similarity_boost", m.second)
                    .put("style", m.third).put("use_speaker_boost", true))
            val c = URL("$API/text-to-speech/$voiceId?output_format=mp3_44100_128").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("xi-api-key", key)
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "audio/mpeg")
            c.connectTimeout = 15000; c.readTimeout = 120000
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code != 200) return@runCatching "ElevenLabs answered $code. " + (c.errorStream?.bufferedReader()?.readText()?.take(160) ?: "")
            c.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
            null
        }.getOrElse { "Could not reach ElevenLabs. ${it.message ?: ""}" }
    }
}

class RadioScreen(private val act: AppCompatActivity) {

    private lateinit var adPick: Spinner
    private lateinit var voiceText: TextView
    private lateinit var script: android.widget.EditText
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var ads = listOf<AdItem>()
    private var adIndex = 0
    private var templateTurn = 0
    private var player: MediaPlayer? = null
    private var playing = ""
    private var busy = false

    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_LONG).show()

    fun build(): View {
        val scroll = ScrollView(act)
        val c = act.column(16)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, act.dp(130))
        c.add(act.label("App to promote", 13f, MUTED, true))
        adPick = act.picker(listOf("No ads yet"), 0) { adIndex = it }
        c.add(adPick, 6, act.dp(48))

        c.add(act.label("Voice", 13f, MUTED, true), 12)
        val vr = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
        voiceText = act.label(voiceName(), 15f, INK, true)
        vr.addView(voiceText, LinearLayout.LayoutParams(0, -2, 1.3f))
        vr.addView(act.blueButton("Pick voice", false) { pickVoice() }.apply { textSize = 14f; setPadding(0, 0, 0, 0) },
            LinearLayout.LayoutParams(0, act.dp(46), 1f))
        c.add(vr, 6)

        c.add(act.label("Delivery", 13f, MUTED, true), 12)
        c.add(act.picker(Eleven.MOOD_LABELS, Store.radioMood) { Store.radioMood = it }, 6, act.dp(48))

        c.add(act.label("Script", 13f, MUTED, true), 12)
        script = act.field("what the radio host says", Store.radioScript, true).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 9; maxLines = 14
            doAfterTextChanged { Store.radioScript = it?.toString() ?: "" }
        }
        c.add(script, 6)

        val r = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        r.addView(act.blueButton("Write a script", false) { writeScript() }.apply { textSize = 15f },
            LinearLayout.LayoutParams(0, act.dp(52), 1f).apply { rightMargin = act.dp(6) })
        r.addView(act.blueButton("Make segment") { make() }.apply { textSize = 15f },
            LinearLayout.LayoutParams(0, act.dp(52), 1f).apply { leftMargin = act.dp(6) })
        c.add(r, 10)
        status = act.label("", 13f, MUTED)
        c.add(status, 8)

        c.add(act.label("Your segments", 13f, MUTED, true), 16)
        list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        c.add(list, 6)

        c.add(act.label("ElevenLabs key", 13f, MUTED, true), 20)
        val key = act.field("paste your ElevenLabs API key", Store.elevenKey).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            doAfterTextChanged { Store.elevenKey = it?.toString()?.trim() ?: "" }
        }
        c.add(key, 6)
        scroll.addView(c)
        return scroll
    }

    fun refresh() {
        ads = AdBook.ads(act)
        val names = if (ads.isEmpty()) listOf("No ads yet") else ads.map { it.name }
        adIndex = adIndex.coerceIn(0, (names.size - 1).coerceAtLeast(0))
        adPick.adapter = android.widget.ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, names)
        adPick.setSelection(adIndex, false)
        voiceText.text = voiceName()
        drawList()
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null; playing = ""
    }

    private fun voiceName() = Store.elevenVoiceName.ifBlank { "No voice picked" }

    private fun pickVoice() {
        val key = Store.elevenKey
        if (key.isBlank()) { toast("Paste your ElevenLabs key at the bottom first"); return }
        status.text = "Loading your voices"
        act.lifecycleScope.launch {
            val v = Eleven.voices(key)
            status.text = ""
            if (v.isNullOrEmpty()) { toast("Could not load voices, check the key"); return@launch }
            AlertDialog.Builder(act).setTitle("Pick a voice")
                .setItems(v.map { it.name }.toTypedArray()) { _, i ->
                    Store.elevenVoiceId = v[i].id; Store.elevenVoiceName = v[i].name
                    voiceText.text = v[i].name
                }.show()
        }
    }

    private fun spoken(url: String) = url.removePrefix("https://").removePrefix("http://").trimEnd('/')
        .replace(".", " dot ").replace("/", " slash ").replace("-", " ")

    private fun writeScript() {
        val ad = ads.getOrNull(adIndex) ?: run { toast("Add an ad in the Ads tab first"); return }
        val name = ad.name
        val tag = ad.tagline.trim().let { if (it.isEmpty() || it.endsWith(".") || it.endsWith("!") || it.endsWith("?")) it else "$it." }
        val where = spoken(ad.url)
        val t = listOf(
            "You're tuned to Radio Pajamastan, broadcasting live from the comfiest micronation on the map. " +
                "Today's official export is $name. $tag No sign up, no store, no waiting. " +
                "Just open your browser and go to $where. That's $name, at $where. Radio Pajamastan. Stay comfy out there.",
            "Breaking news from the Ministry of Applied Science and Vibes. Citizens report an outbreak of fun, and the source has been identified. " +
                "It's called $name. $tag Officials urge you to see for yourself at $where. " +
                "Again, that's $where. This has been a public service message from Radio Pajamastan.",
            "Hey night owls, it's late, the desert is quiet, and you need something to do with your thumbs. " +
                "Try $name. $tag It runs right in your phone's browser. Head to $where. " +
                "One more time, $where. You're listening to Radio Pajamastan, where the pajamas never come off."
        )
        script.setText(t[templateTurn % t.size])
        templateTurn++
    }

    private fun make() {
        if (busy) return
        val key = Store.elevenKey
        val voice = Store.elevenVoiceId
        val text = script.text.toString().trim()
        when {
            key.isBlank() -> { toast("Paste your ElevenLabs key at the bottom first"); return }
            voice.isBlank() -> { toast("Pick a voice first"); return }
            text.isEmpty() -> { toast("Write a script first, or tap Write a script"); return }
        }
        val ad = ads.getOrNull(adIndex)
        val slug = (ad?.name ?: "promo").lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "promo" }
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
        val out = File(Store.radioDir, "radio-$slug-$stamp.mp3")
        busy = true
        status.text = "ElevenLabs is recording the segment"
        act.lifecycleScope.launch {
            val err = Eleven.speak(key, voice, text, Store.radioMood, out)
            busy = false
            if (err != null) { out.delete(); status.text = err; return@launch }
            status.text = "Segment ready"
            drawList()
            play(out)
        }
    }

    private fun drawList() {
        list.removeAllViews()
        val files = Store.radioDir.listFiles()?.filter { it.name.endsWith(".mp3") }?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) { list.addView(act.label("No segments yet.", 15f, MUTED)); return }
        for (f in files) {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(CARD, act.dp(14).toFloat(), act.dp(2), LINE)
                setPadding(act.dp(10), act.dp(6), act.dp(8), act.dp(6))
            }
            row.addView(act.label(f.nameWithoutExtension.removePrefix("radio-"), 14f, INK, true).apply { maxLines = 2 },
                LinearLayout.LayoutParams(0, -2, 1f))
            val on = playing == f.absolutePath
            row.addView(act.blueButton(if (on) "■" else "▶", !on) { if (on) { stop(); drawList() } else play(f) }.apply {
                textSize = 15f; setPadding(0, 0, 0, 0)
            }, LinearLayout.LayoutParams(act.dp(48), act.dp(42)).apply { rightMargin = act.dp(4) })
            row.addView(act.blueButton("Share", false) { share(f) }.apply { textSize = 13f; setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(act.dp(64), act.dp(42)).apply { rightMargin = act.dp(4) })
            row.addView(act.blueButton("✕", false) {
                AlertDialog.Builder(act).setMessage("Delete this segment?")
                    .setPositiveButton("Delete") { _, _ -> if (playing == f.absolutePath) stop(); f.delete(); drawList() }
                    .setNegativeButton("Keep", null).show()
            }.apply { textSize = 14f; setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(act.dp(42), act.dp(42)))
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = act.dp(8) })
        }
    }

    private fun play(f: File) {
        stop()
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stop(); drawList() }
                prepareAsync()
            }
            playing = f.absolutePath
        }
        drawList()
    }

    private fun share(f: File) {
        val uri = FileProvider.getUriForFile(act, "com.sudosilo.cliprig.files", f)
        val i = Intent(Intent.ACTION_SEND).setType("audio/mpeg")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        act.startActivity(Intent.createChooser(i, "Share radio segment"))
    }
}
