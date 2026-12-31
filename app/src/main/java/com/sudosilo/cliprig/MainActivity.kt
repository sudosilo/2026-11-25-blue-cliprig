package com.sudosilo.cliprig

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.format.DateFormat
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class MainActivity : AppCompatActivity() {

    // BLUE PHONE EDIT: tabs along the bottom instead of a side menu.
    private lateinit var tabBar: LinearLayout
    private val tabKeys = listOf("launch" to ("\u25CF" to "Record"), "library" to ("\u25A6" to "Library"), "themes" to ("\u25D0" to "Looks"), "music" to ("\u266A" to "Music"), "more" to ("\u2261" to "More"))
    private lateinit var backArrow: TextView
    private lateinit var titleText: TextView
    private val screens = mutableMapOf<String, View>()
    private var current = "launch"

    private lateinit var progressCard: LinearLayout
    private lateinit var progressText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var overlayHost: FrameLayout

    private lateinit var gameSpinner: Spinner
    private lateinit var addressField: android.widget.EditText
    private var launchGames = listOf<GameProfile>()
    private var launchLen = 15
    private lateinit var startButton: TextView
    private var pendingCamera = false
    private lateinit var preview: ThemePreviewView
    private lateinit var themeList: LinearLayout
    private lateinit var musicModePick: Spinner
    private lateinit var musicList: LinearLayout
    private lateinit var musicInfo: TextView
    private var player: android.media.MediaPlayer? = null
    private var playingUri = ""

    private lateinit var inboxList: RecyclerView
    private lateinit var inboxGate: View
    private lateinit var inboxGameSpinner: Spinner
    private var inboxGameId = ""

    private lateinit var libraryList: RecyclerView
    private lateinit var libraryFilter: Spinner
    private var libraryFilterName = "All games"
    private lateinit var libraryEmpty: TextView

    private lateinit var gamesList: RecyclerView
    private lateinit var updateItem: TextView
    private lateinit var updatePill: TextView
    private var lastCheck = 0L
    private var pendingRelease: Updater.Release? = null

    private val thumbs = LruCache<String, Bitmap>(80)
    private val lenOptions = listOf(3, 5, 10, 15, 20, 30)

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (pendingCamera) {
            if (it[Manifest.permission.CAMERA] == true || ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera()
            else toast("cliprig needs the camera permission for live camera")
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            // BLUE PHONE EDIT: no camera permission still records, just without the player.
            if (it[Manifest.permission.CAMERA] == false) toast("No camera permission, recording without the player")
            askProjection()
        }
        else toast("cliprig needs the audio permission to record game sound")
    }
    private val videoPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshInbox()
    }
    private var pendingLaunch: Triple<String, String, String>? = null
    private val pickVideo = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { Pipeline.fromUri(this, uri, inboxGameId, true); show("library") }
    }
    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val p = pendingLaunch ?: return@registerForActivityResult
        if (r.resultCode != Activity.RESULT_OK || r.data == null) { toast("Recording was not approved"); return@registerForActivityResult }
        SessionLog.reset(p.first, p.second, p.third, launchLen)
        RecordService.start(this, r.resultCode, r.data!!)
        startActivity(Intent(this, PlayActivity::class.java).putExtra(PlayActivity.EXTRA_URL, p.third))
    }
    private val folderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Store.musicFolder = uri.toString()
            musicFolderText?.text = folderName()
            if (current == "music") refreshMusic()
        }
    }
    private var musicFolderText: TextView? = null
    // GREEN PHONE EDIT: footer ads and radio promo tabs.
    private val adsScreen by lazy { AdsScreen(this) }
    private val radioScreen by lazy { RadioScreen(this) }
    private val kitScreen by lazy { AdKitScreen(this) } // BLUE PHONE EDIT
    private val punchScreen by lazy { PunchScreen(this) } // BLUE PHONE EDIT
    // PURPLE PHONE EDIT: 67 Idea Generator lives in ClipRig now.
    private val micLauncher: androidx.activity.result.ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok: Boolean -> ideaScreen.micResult(ok) }
    private val ideaScreen: IdeaScreen by lazy { IdeaScreen(this) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) } }
    // PURPLE PHONE EDIT: Techno, the mascot who introduces the apps.
    private val technoPick: androidx.activity.result.ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> technoScreen.picked(if (r.resultCode == Activity.RESULT_OK) r.data?.data else null) }
    private val technoScreen: TechnoScreen by lazy { TechnoScreen(this) { technoPick.launch(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        UiMode.look = Store.look
        if (UiMode.dark) setTheme(R.style.Theme_Cliprig_Dark)
        super.onCreate(savedInstanceState)
        // BLUE PHONE EDIT: if the last run crashed, show what broke before building anything.
        val crash = java.io.File(filesDir, "last-crash.txt")
        if (crash.exists()) { crashScreen(crash); return }
        buildUi()
        Pipeline.listener = { showStatus(it) }
        Pipeline.onClipAdded = { refreshLibrary() }
        showStatus(Pipeline.status)
        handleIntent(intent)
        runCatching { Pipeline.resumePending(this) } // BLUE PHONE EDIT

    }

    private fun crashScreen(f: java.io.File) {
        val text = runCatching { f.readText() }.getOrDefault("")
        f.delete()
        val c = column(20)
        c.setBackgroundColor(0xFFFFFFFF.toInt())
        c.add(label("cliprig crashed last time", 22f, 0xFF1A2233.toInt(), true))
        c.add(label("Tap Copy and paste it to Claude, or tap Open cliprig.", 15f, 0xFF5B6478.toInt()), 8)
        c.add(blueButton("Copy what broke") {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
            toast("Copied")
        }, 16, dp(54))
        c.add(blueButton("Open cliprig", false) { recreate() }, 10, dp(54))
        c.add(label(text, 12f, 0xFF1A2233.toInt()).apply { setTextIsSelectable(true) }, 16)
        val sv = ScrollView(this); sv.setBackgroundColor(0xFFFFFFFF.toInt()); sv.addView(c); sv.fitsSystemWindows = true
        setContentView(sv)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!::gameSpinner.isInitialized) return
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!::gameSpinner.isInitialized) return
        if (System.currentTimeMillis() - lastCheck > 60_000) { lastCheck = System.currentTimeMillis(); checkUpdate(false) }
        refreshLaunchGames()
        if (current == "inbox") refreshInbox()
        if (current == "library") refreshLibrary()
    }

    override fun onDestroy() {
        Pipeline.listener = null
        Pipeline.onClipAdded = null
        super.onDestroy()
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        if (i.getStringExtra("screen") == "library") show("library")
        if (i.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            val uri: Uri? = i.getParcelableExtra(Intent.EXTRA_STREAM)
            i.action = null
            if (uri != null) chooseGame("Which game is this recording?") { gid ->
                Pipeline.fromUri(this, uri, gid, true)
                show("library")
            }
        }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    // UI construction

    private fun buildUi() {
        val content = FrameLayout(this).apply { setBackgroundColor(PAPER) }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(CARD)
            elevation = dp(3).toFloat()
        }
        backArrow = TextView(this).apply {
            text = "\u2039"; textSize = 32f; setTextColor(BLUE); gravity = Gravity.CENTER
            contentDescription = "Back"
            setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        }
        bar.addView(backArrow, LinearLayout.LayoutParams(dp(52), dp(56)))
        titleText = label("Record", 20f, INK, true).apply { setPadding(dp(6), 0, 0, 0) }
        bar.addView(titleText, LinearLayout.LayoutParams(0, -2, 1f))
        updatePill = TextView(this).apply {
            text = "Update app"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = rounded(BLUE, dp(18).toFloat())
            visibility = View.INVISIBLE
            setOnClickListener { installUpdate() }
        }
        bar.addView(updatePill, LinearLayout.LayoutParams(dp(120), dp(38)).apply { rightMargin = dp(12) })

        val screenHost = FrameLayout(this)
        screens["launch"] = buildLaunch()
        screens["inbox"] = buildInbox()
        screens["library"] = buildLibrary()
        screens["games"] = buildGames()
        screens["themes"] = buildThemes()
        screens["music"] = buildMusic()
        screens["ads"] = adsScreen.build() // GREEN PHONE EDIT
        screens["radio"] = radioScreen.build() // GREEN PHONE EDIT
        screens["kit"] = kitScreen.build() // BLUE PHONE EDIT
        screens["punch"] = punchScreen.build() // BLUE PHONE EDIT
        screens["idea67"] = ideaScreen.build() // PURPLE PHONE EDIT
        screens["techno"] = technoScreen.build() // PURPLE PHONE EDIT
        screens["more"] = buildMore()
        screens["settings"] = buildSettingsScreen()
        screens.values.forEach { screenHost.addView(it, FrameLayout.LayoutParams(-1, -1)); it.visibility = View.GONE }

        val stack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        stack.addView(bar, LinearLayout.LayoutParams(-1, dp(56)))
        stack.addView(screenHost, LinearLayout.LayoutParams(-1, 0, 1f))
        tabBar = buildTabs()
        stack.addView(tabBar, LinearLayout.LayoutParams(-1, dp(62)))
        content.addView(stack, FrameLayout.LayoutParams(-1, -1))

        progressCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, dp(16).toFloat(), dp(2), BLUE)
            elevation = dp(8).toFloat()
            setPadding(dp(16), dp(12), dp(16), dp(14))
            visibility = View.GONE
        }
        progressText = label("", 15f, INK, true)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(BLUE)
        }
        progressCard.addView(progressText)
        progressCard.addView(progressBar, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(8) })
        content.addView(progressCard, FrameLayout.LayoutParams(-1, -2).apply {
            gravity = Gravity.BOTTOM; leftMargin = dp(16); rightMargin = dp(16); bottomMargin = dp(140)
        })

        overlayHost = FrameLayout(this).apply { visibility = View.GONE; isClickable = true }
        content.addView(overlayHost, FrameLayout.LayoutParams(-1, -1))

        setContentView(content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val s = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            // The keyboard pushes the screen up, so the box you type in stays in sight.
            content.setPadding(s.left, s.top, s.right, maxOf(s.bottom, ime.bottom))
            tabBar.visibility = if (ime.bottom > s.bottom) View.GONE else View.VISIBLE
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    overlayHost.visibility == View.VISIBLE -> closeOverlay()
                    picked.isNotEmpty() -> { picked.clear(); refreshLibrary() }
                    current == "library" && libraryFilterName != "All games" -> { libraryFilterName = "All games"; refreshLibrary() }
                    current == "idea67" && ideaScreen.goBack() -> {} // PURPLE PHONE EDIT
                    tabKeys.none { it.first == current } -> show(if (current == "inbox") "launch" else "more")
                    current != "launch" -> show("launch")
                    else -> finish()
                }
            }
        })
        show("launch")
    }

    private fun show(name: String) {
        current = name
        screens.forEach { (k, v) -> v.visibility = if (k == name) View.VISIBLE else View.GONE }
        titleText.text = when (name) {
            "inbox" -> "Videos on this phone"; "library" -> "Library"; "games" -> "Games and apps"; "themes" -> "Looks"; "music" -> "Music"
            "more" -> "More"; "settings" -> "Settings"
            "ads" -> "Footer ads"; "radio" -> "Radio promo" // GREEN PHONE EDIT
            "kit" -> "Ad kit" // BLUE PHONE EDIT
            "punch" -> "Punchlines" // BLUE PHONE EDIT
            "idea67" -> "67 Idea Generator" // PURPLE PHONE EDIT
            "techno" -> "Techno" // PURPLE PHONE EDIT
            else -> "Record"
        }
        val home = tabKeys.any { it.first == name }
        backArrow.visibility = if (home) View.GONE else View.VISIBLE
        titleText.setPadding(if (home) dp(20) else dp(2), 0, 0, 0)
        paintTabs()
        if (name != "library") picked.clear()
        when (name) {
            "inbox" -> refreshInbox()
            "library" -> refreshLibrary()
            "games" -> refreshGames()
            "launch" -> refreshLaunchGames()
            "themes" -> refreshThemes()
            "music" -> refreshMusic()
            "ads" -> adsScreen.refresh() // GREEN PHONE EDIT
            "radio" -> radioScreen.refresh() // GREEN PHONE EDIT
            "kit" -> kitScreen.refresh() // BLUE PHONE EDIT
            "punch" -> punchScreen.refresh() // BLUE PHONE EDIT
            "idea67" -> ideaScreen.refresh() // PURPLE PHONE EDIT
            "techno" -> technoScreen.refresh() // PURPLE PHONE EDIT
        }
        if (name != "music") stopPreview()
        if (name != "radio") radioScreen.stop() // GREEN PHONE EDIT
        if (name != "techno") technoScreen.stop() // PURPLE PHONE EDIT
    }

    private fun buildTabs(): LinearLayout {
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; setBackgroundColor(CARD); elevation = dp(10).toFloat() }
        for ((key, look) in tabKeys) {
            val t = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                contentDescription = "Tab " + look.second
                setOnClickListener {
                    if (overlayHost.visibility == View.VISIBLE) closeOverlay()
                    if (key == "library" && current == "library") libraryFilterName = "All games"
                    show(key)
                }
            }
            t.addView(label(look.first, 20f, MUTED, true).apply { gravity = Gravity.CENTER; includeFontPadding = false }, LinearLayout.LayoutParams(-1, dp(26)))
            t.addView(label(look.second, 12f, MUTED, true).apply { gravity = Gravity.CENTER })
            bar.addView(t, LinearLayout.LayoutParams(0, -1, 1f))
        }
        return bar
    }

    private fun paintTabs() {
        val on = when { tabKeys.any { it.first == current } -> current; current == "inbox" -> "launch"; else -> "more" }
        tabKeys.forEachIndexed { i, (key, _) ->
            val t = tabBar.getChildAt(i) as LinearLayout
            val col = if (key == on) BLUE else MUTED
            for (k in 0..1) (t.getChildAt(k) as TextView).setTextColor(col)
            t.setBackgroundColor(if (key == on) BLUE_SOFT else CARD)
        }
    }

    private fun buildMore(): View {
        val scroll = ScrollView(this)
        val c = column(16)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, dp(130))
        fun go(name: String, about: String, onTap: () -> Unit): LinearLayout {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(CARD, dp(14).toFloat(), dp(1), LINE)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setOnClickListener { onTap() }
            }
            r.addView(label(name, 17f, INK, true)); r.addView(label(about, 13f, MUTED))
            c.add(r, 8)
            return r
        }
        c.add(label("Your stuff", 13f, MUTED, true))
        go("Games and apps", "Names, links, captions and call out lines") { show("games") }
        go("Videos on this phone", "Cut clips from recordings you already have") { show("inbox") }
        go("Punchlines", "The big shouts, captions and intro line") { show("punch") }
        c.add(label("Promote", 13f, MUTED, true), 18)
        go("Techno", "Your stuffed bear mascot makes short videos about your apps") { show("techno") } // PURPLE PHONE EDIT
        go("Ad kit", "Store links, store text and posters") { show("kit") }
        go("Footer ads", "The ads that run at the bottom of your apps") { show("ads") }
        go("Radio promo", "Voice spots for your games") { show("radio") }
        go("67 Idea Generator", "Sixty second pitch takes for each project, with transcripts and voices") { show("idea67") } // PURPLE PHONE EDIT
        c.add(label("This app", 13f, MUTED, true), 18)
        go("Settings", "Sound, captions, framing, app colors and storage") { show("settings") }
        val up = go("Update app", "You have ${BuildConfig.VERSION_NAME}") { checkUpdate(true) }
        updateItem = up.getChildAt(1) as TextView
        scroll.addView(c)
        return scroll
    }

    private fun buildSettingsScreen(): View {
        val scroll = ScrollView(this)
        val c = column(20)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, dp(130))
        buildSettings(c)
        scroll.addView(c)
        return scroll
    }

    private fun check(t: String, on: Boolean, onSet: (Boolean) -> Unit) = CheckBox(this).apply {
        text = t; isChecked = on; setTextColor(INK); textSize = 15f
        setOnCheckedChangeListener { _, v -> onSet(v) }
    }

    private fun buildSettings(s: LinearLayout) {
        fun row(name: String, options: List<String>, sel: Int, onPick: (Int) -> Unit) {
            s.add(label(name, 13f, MUTED, true), 10)
            s.add(picker(options, sel, onPick), 4)
        }
        val speeds = listOf(1f, 1.5f, 2f, 3f, 4f)
        row("Highlight speed", listOf("Normal", "1.5x fast forward", "2x fast forward", "3x fast forward", "4x fast forward"), speeds.indexOf(Store.speed).coerceAtLeast(0)) {
            Store.speed = speeds[it]
        }
        val modes = listOf("Queue", "Random", "Off")
        row("Music", listOf("Play my queue in order", "Random from folder", "No music"), modes.indexOf(Store.musicMode).coerceAtLeast(0)) {
            Store.musicMode = modes[it]; if (::musicModePick.isInitialized) musicModePick.setSelection(it, false)
        }
        s.add(label("Music folder", 13f, MUTED, true), 10)
        musicFolderText = label(folderName(), 14f, INK)
        s.add(musicFolderText!!, 4)
        s.add(blueButton("Pick music folder", false) { folderLauncher.launch(null) }, 6)
        val vols = (1..10).map { it * 10 }
        row("Music volume", vols.map { "$it percent" }, vols.indexOf(Store.musicVolume).coerceAtLeast(0)) { Store.musicVolume = vols[it] }
        // BLUE PHONE EDIT: game sound is muted under ClipRig music unless you turn it up here.
        val gvols = listOf(0) + vols
        row("Game sound under music", gvols.map { if (it == 0) "Muted" else "$it percent" }, gvols.indexOf(Store.gameVolume).coerceAtLeast(0)) { Store.gameVolume = gvols[it] }
        val styles = listOf("Top", "Bottom", "Off")
        row("Caption spot", styles, styles.indexOf(Store.captionStyle).coerceAtLeast(0)) { Store.captionStyle = styles[it] }
        val frames = listOf("Top", "Fill", "Fit")
        val looks = listOf("Light", "Dark", "Neon")
        row("App colors", listOf("Light blue gray", "Dark", "Neon lines"), looks.indexOf(Store.look).coerceAtLeast(0)) {
            val l = looks[it]
            if (l != Store.look) { Store.look = l; UiMode.look = l; recreate() }
        }
        val tvSizes = listOf(4, 6, 9, 12, 16, 25, 48, 100, 200, 400)
        row("TV Wall look, sets", tvSizes.map { "$it TVs" }, tvSizes.indexOf(Store.tvWallSize).coerceAtLeast(0)) { Store.tvWallSize = tvSizes[it] }
        val tvStyles = listOf("Wood", "Modern")
        row("TV Wall look, style", listOf("Wood cabinets", "Modern panels"), tvStyles.indexOf(Store.tvWallStyle).coerceAtLeast(0)) { Store.tvWallStyle = tvStyles[it] }
        row("Framing", listOf("Fill, keep the top of the game", "Fill, keep the middle", "Fit with bars"), frames.indexOf(Store.framing).coerceAtLeast(0)) { Store.framing = frames[it] }
        row("Title and end cards", listOf("On", "Off"), if (Store.titleCards) 0 else 1) { Store.titleCards = it == 0 }
        val keeps = listOf(1, 3, 7, 30)
        row("Keep raw recordings", keeps.map { if (it == 1) "1 day" else "$it days" }, keeps.indexOf(Store.rawKeepDays).coerceAtLeast(0)) { Store.rawKeepDays = keeps[it] }
        s.add(label("While recording", 13f, MUTED, true), 14)
        s.add(check("Show a dot under each finger", Store.touchDots) { Store.touchDots = it }, 2)
        s.add(check("Hide the record buttons so they stay out of clips", Store.hideButtons) { Store.hideButtons = it }, 2)
        s.add(check("Cut ads on the beat of the song", Store.beatCuts) { Store.beatCuts = it }, 2)
        s.add(label("Default text", 13f, MUTED, true), 14)
        s.add(blueButton("Edit default text", false) { editDefaultCaptions() }, 4)
    }

    private fun folderName(): String {
        val f = Store.musicFolder
        if (f.isEmpty()) return "No folder picked"
        return runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(f)).substringAfter(':').ifEmpty { "Phone storage" } }
            .getOrDefault("Picked")
    }

    // Launch

    private val OTHER_GAME = "My own link, typed below"
    private lateinit var linkLabel: View

    private val styleKeys = listOf("Demo", "Rapid fire", "Highlights", "Highlights and rapid fire", "Fast forward", "Everything")
    private val styleNames = listOf("App demo", "Game ad", "Best moments", "Best moments and a game ad", "Fast forward recap", "Everything")
    private val styleAbout = listOf(
        "One smooth take with the app's own sound. Best for music apps.",
        "Quick cuts with big shouts and your music.",
        "Separate clips of the biggest moments.",
        "Several clips plus one ad.",
        "The whole session, sped up.",
        "Every kind at once."
    )
    private lateinit var gameName: TextView
    private lateinit var gameLink: TextView
    private lateinit var styleBox: LinearLayout
    private lateinit var faceCheck: CheckBox
    private lateinit var sizeBox: LinearLayout
    private var moreStyles = false

    private fun buildLaunch(): View {
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        val c = column(16)
        // Where the footage comes from
        val from = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        val fromParts = listOf("Browser" to "App or game", "Camera" to "Camera", "Video" to "Saved video")
        fun paintFrom() {
            for (i in 0 until from.childCount) {
                val on = fromParts[i].first == Store.source
                (from.getChildAt(i) as TextView).apply {
                    setTextColor(if (on) ON_BLUE else BLUE)
                    background = rounded(if (on) (if (UiMode.neon) 0x2200E5FF else BLUE) else CARD, dp(12).toFloat(), dp(1), if (on) BLUE else LINE)
                }
            }
            if (::faceCheck.isInitialized) faceCheck.visibility = if (Store.source == "Camera") View.GONE else View.VISIBLE
            if (::startButton.isInitialized) startButton.text = if (Store.source == "Camera") "Start camera" else "Start recording"
        }
        fromParts.forEachIndexed { i, (key, name) ->
            from.addView(blueButton(name, false) {
                if (key == "Video") show("inbox") else { Store.source = key; paintFrom() }
            }.apply { textSize = 14f; setPadding(dp(4), 0, dp(4), 0) }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (i > 0) leftMargin = dp(8) })
        }
        c.add(from)
        // The app being recorded
        gameSpinner = picker(listOf(OTHER_GAME), 0) {}
        gameSpinner.visibility = View.GONE
        c.addView(gameSpinner, LinearLayout.LayoutParams(1, 1))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            background = rounded(CARD, dp(16).toFloat(), dp(2), BLUE)
            setPadding(dp(16), dp(12), dp(14), dp(12))
            setOnClickListener { openGameChooser() }
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        gameName = label("", 20f, INK, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        gameLink = label("", 13f, MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        words.addView(gameName); words.addView(gameLink)
        card.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(label("Change", 15f, BLUE, true))
        c.add(card, 12)
        linkLabel = infoLabel("Test link", "The address ClipRig opens so you can play. Only you use it. Nobody sees it in the clips.")
        c.add(linkLabel, 12)
        addressField = field("like mobbyhill.vercel.app", Store.lastUrl)
        c.add(addressField, 6)
        // BLUE PHONE EDIT: the player's reaction, from the front camera
        faceCheck = check("Show the player with the front camera", Store.faceCam) { Store.faceCam = it }
        c.add(faceCheck, 8)
        // What comes out
        c.add(label("What to make", 13f, MUTED, true), 16)
        styleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.add(styleBox, 2)
        sizeBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.add(sizeBox, 6)
        // Things most runs never need
        val extra = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val extraHead = label("More choices \u25BE", 15f, BLUE, true).apply { setPadding(0, dp(10), 0, dp(10)) }
        extraHead.setOnClickListener {
            val open = extra.visibility != View.VISIBLE
            extra.visibility = if (open) View.VISIBLE else View.GONE
            extraHead.text = if (open) "More choices \u25B4" else "More choices \u25BE"
        }
        c.add(extraHead, 8)
        extra.add(check("This app plays sideways", Store.sideways) { Store.sideways = it })
        extra.add(infoLabel("Offline", "ClipRig looks for the game on the server running on this phone and plays that copy. No copy there, it plays the web version. The box below is the server address."), 10)
        extra.add(check("Use the copy on this phone when it is there", Store.playOffline) { Store.playOffline = it }, 2)
        val baseField = field("localhost:8000", Store.offlineBase)
        baseField.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { Store.offlineBase = e?.toString()?.trim().orEmpty().ifBlank { "localhost:8000" } }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
        })
        extra.add(baseField, 6)
        c.add(extra)
        c.add(label(
            "Volume down marks a moment you want in a clip. Press back to bring up the star and stop buttons, press back again to stop.",
            14f, MUTED
        ).apply {
            background = rounded(BLUE_SOFT, dp(14).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }, 8)
        c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, dp(24))
        scroll.addView(c)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        // The start button never scrolls away.
        startButton = blueButton("Start recording") { startRun() }.apply { textSize = 18f }
        outer.addView(startButton, LinearLayout.LayoutParams(-1, dp(58)).apply { setMargins(dp(16), dp(8), dp(16), dp(10)) })
        paintFrom()
        paintStyles()
        return outer
    }

    private fun paintStyles() {
        styleBox.removeAllViews()
        val sel = styleKeys.indexOf(Store.clipStyle).coerceAtLeast(0)
        val shown = if (moreStyles) styleKeys.indices.toList() else listOf(0, 1, 2, sel).distinct()
        for (i in shown) {
            val on = i == sel
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(if (on) BLUE_SOFT else CARD, dp(14).toFloat(), dp(if (on) 2 else 1), if (on) BLUE else LINE)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setOnClickListener { Store.clipStyle = styleKeys[i]; paintStyles() }
            }
            r.addView(label((if (on) "\u25C9  " else "\u25CB  ") + styleNames[i], 16f, if (on) BLUE_DARK else INK, true))
            r.addView(label(styleAbout[i], 13f, MUTED))
            styleBox.add(r, 6)
        }
        if (!moreStyles) styleBox.add(label("Show more kinds", 14f, BLUE, true).apply {
            setPadding(dp(4), dp(10), dp(4), dp(4)); setOnClickListener { moreStyles = true; paintStyles() }
        })
        paintSizes()
    }

    // Only the choices that matter for the picked kind.
    private fun paintSizes() {
        sizeBox.removeAllViews()
        val st = Store.clipStyle
        val all = st == "Everything"
        fun two(a: String, aOpts: List<String>, aSel: Int, aPick: (Int) -> Unit, b: String, bOpts: List<String>, bSel: Int, bPick: (Int) -> Unit) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
            fun one(n: String, o: List<String>, s: Int, p: (Int) -> Unit) = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(n, 13f, MUTED, true)); add(picker(o, s, p), 4, dp(48))
            }
            row.addView(one(a, aOpts, aSel, aPick), LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
            row.addView(one(b, bOpts, bSel, bPick), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(5) })
            sizeBox.add(row, 10)
        }
        val lookIds = ThemeBook.all.map { it.id } + "random"
        val lookNames = ThemeBook.all.map { it.label } + "Surprise me"
        if (st == "Demo" || all) {
            val lens = listOf(10, 15, 20, 30, 45, 60)
            two("Demo length", lens.map { "$it seconds" }, lens.indexOf(Store.demoSec).coerceAtLeast(0), { Store.demoSec = lens[it] },
                "Demo look", lookNames, lookIds.indexOf(Store.demoTheme).coerceAtLeast(0), { Store.demoTheme = lookIds[it] })
        }
        if (st.contains("apid fire") || all) {
            val ads = listOf(15, 20, 30, 45, 60)
            val cuts = listOf(2, 3, 4, 5)
            two("Ad length", ads.map { "$it seconds" }, ads.indexOf(Store.adSec).coerceAtLeast(0), { Store.adSec = ads[it] },
                "Each cut", cuts.map { "$it seconds" }, cuts.indexOf(Store.cutSec).coerceAtLeast(0), { Store.cutSec = cuts[it] })
        }
        if (st.contains("Highlights") || st == "Fast forward" || all) {
            val counts = listOf(1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 20)
            launchLen = Store.clipLenSec
            two("Clip length", lenOptions.map { "$it seconds" }, lenOptions.indexOf(launchLen).coerceAtLeast(0), { launchLen = lenOptions[it]; Store.clipLenSec = launchLen },
                "How many clips", counts.map { "Up to $it" }, counts.indexOf(Store.clipCount).coerceAtLeast(0), { Store.clipCount = counts[it] })
        }
        if (st != "Demo") {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
                background = rounded(CARD, dp(12).toFloat(), dp(1), LINE); setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener { show("themes") }
            }
            r.addView(label("Look", 13f, MUTED, true), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(label(lookNames[lookIds.indexOf(Store.theme).coerceAtLeast(0)] + "  \u203A", 16f, BLUE, true))
            sizeBox.add(r, 12, dp(48))
        }
    }

    private fun showGame(g: GameProfile?) {
        gameName.text = g?.name?.ifBlank { g.url } ?: "My own link"
        gameLink.text = g?.url?.removePrefix("https://") ?: "Type it below, or tap here to pick an app"
        val vis = if (g != null) View.GONE else View.VISIBLE
        linkLabel.visibility = vis; addressField.visibility = vis
    }

    private fun openGameChooser() {
        val names = listOf(OTHER_GAME) + launchGames.map { it.name.ifBlank { it.url } }
        val box = column(16)
        val search = field("type to search, like gladhand", "")
        box.add(search)
        val shown = names.indices.toMutableList()
        val adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_1, shown.map { names[it] }.toMutableList())
        val list = android.widget.ListView(this).apply { this.adapter = adapter }
        box.add(list, 8, dp(420))
        val dlg = AlertDialog.Builder(this).setTitle("What are you recording?").setView(box).setNegativeButton("Close", null).create()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) {
                val q = e?.toString()?.trim()?.lowercase().orEmpty()
                shown.clear(); shown.addAll(names.indices.filter { q.isEmpty() || it == 0 || names[it].lowercase().contains(q) })
                adapter.clear(); adapter.addAll(shown.map { names[it] })
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
        })
        list.setOnItemClickListener { _, _, pos, _ ->
            gameSpinner.setSelection(shown[pos])
            val g = launchGames.getOrNull(shown[pos] - 1)
            Store.lastGameId = g?.id ?: ""
            showGame(g)
            // Music apps start as a demo with their own sound.
            if (g?.kind == "music" && Store.clipStyle != "Demo") { Store.clipStyle = "Demo"; paintStyles() }
            if (shown[pos] == 0) addressField.requestFocus()
            dlg.dismiss()
        }
        dlg.show()
    }

    private fun refreshLaunchGames() {
        if (!::gameSpinner.isInitialized) return
        if (Store.appsVersion < BuildConfig.VERSION_CODE && ::gamesList.isInitialized) { Store.appsVersion = BuildConfig.VERSION_CODE; loadAllApps() }
        launchGames = Store.games()
        val names = listOf(OTHER_GAME) + launchGames.map { it.name.ifBlank { it.url } }
        val selIndex = launchGames.indexOfFirst { it.id == Store.lastGameId }.let { if (it >= 0) it + 1 else 0 }
        gameSpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        gameSpinner.setSelection(selIndex, false)
        showGame(launchGames.getOrNull(selIndex - 1))
        paintSizes()
        gameSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                Store.lastGameId = if (pos > 0) launchGames[pos - 1].id else ""
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
    }

    private fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("file:")) return t
        // BLUE PHONE EDIT: sites served from the phone itself load over plain http.
        val host = t.substringBefore('/').substringBefore(':').lowercase()
        return if (host == "localhost" || host == "127.0.0.1") "http://$t" else "https://$t"
    }

    private fun startRun(gameOverride: GameProfile? = null) {
        if (RecordService.instance != null) { toast("A recording is already running"); return }
        val g = gameOverride ?: launchGames.getOrNull(gameSpinner.selectedItemPosition - 1)
        if (gameOverride == null && Store.source == "Camera") {
            pendingCamera = true
            pendingLaunch = Triple(g?.id ?: "", g?.name ?: "Camera", "camera")
            val need = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            val missing = need.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) openCamera() else permLauncher.launch(missing.toTypedArray())
            return
        }
        pendingCamera = false
        val online = normalizeUrl(gameOverride?.url ?: g?.url ?: addressField.text.toString())
        if (online.isEmpty()) { toast("Type the test link first"); return }
        // BLUE PHONE EDIT: use the copy on this phone's server when it has one, otherwise the web.
        lifecycleScope.launch {
            val local = if (g != null && Store.playOffline && !online.contains("appassets.androidplatform.net")) withContext(Dispatchers.IO) { findLocal(g) } else null
            if (local != null) toast("Playing the copy on this phone")
            continueRun(g, local ?: online)
        }
    }

    private fun matchLocal(url: String): GameProfile? {
        val folder = url.removePrefix("http://").removePrefix("https://").substringAfter('/', "").substringBefore('/')
        if (folder.isBlank()) return null
        fun n(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")
        val f = n(java.net.URLDecoder.decode(folder, "UTF-8"))
        if (f.length < 3) return null
        val games = Store.games()
        fun host(g: GameProfile) = n(g.url.removePrefix("https://").removePrefix("http://").substringBefore('/').removeSuffix(".vercel.app"))
        return games.firstOrNull { host(it) == f || n(it.name) == f }
            ?: games.firstOrNull { val h = host(it); h.length >= 5 && (h.contains(f) || f.contains(h)) }
    }

    // BLUE PHONE EDIT: long press a Library folder to move all its clips to the right game.
    private fun moveFolder(from: String) {
        val games = Store.games().filter { it.name.isNotBlank() }.sortedBy { it.name.lowercase() }
        val box = column(16)
        val search = field("type to search, like gladhand", "")
        box.add(search)
        val shown = games.toMutableList()
        val adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_1, shown.map { it.name }.toMutableList())
        val list = android.widget.ListView(this).apply { this.adapter = adapter }
        box.add(list, 8, dp(420))
        val dlg = AlertDialog.Builder(this).setTitle("Move the $from clips to").setView(box).setNegativeButton("Close", null).create()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) {
                val q = e?.toString()?.trim()?.lowercase().orEmpty()
                shown.clear(); shown.addAll(games.filter { q.isEmpty() || it.name.lowercase().contains(q) })
                adapter.clear(); adapter.addAll(shown.map { it.name })
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
        })
        list.setOnItemClickListener { _, _, pos, _ ->
            val target = shown[pos]
            dlg.dismiss()
            lifecycleScope.launch(Dispatchers.IO) {
                val all = Store.clips()
                var n = 0
                val out = all.map { c ->
                    if (folderOf(c) != from) c else {
                        n++
                        runCatching {
                            val v = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Video.Media.RELATIVE_PATH,
                                    "Movies/cliprig/" + target.name.replace(Regex("[^A-Za-z0-9 _.-]+"), " ").trim().take(60))
                            }
                            contentResolver.update(Uri.parse(c.uri), v, null, null)
                        }
                        c.copy(gameName = target.name, gameId = target.id)
                    }
                }
                Store.saveClips(out)
                withContext(Dispatchers.Main) {
                    libraryFilterName = "All games"; refreshLibrary()
                    toast("Moved $n clips to ${target.name}")
                }
            }
        }
        dlg.show()
    }

    private fun findLocal(g: GameProfile): String? {
        val base = "http://" + Store.offlineBase.trim().removePrefix("http://").trimEnd('/')
        val listing = runCatching {
            val c = java.net.URL("$base/").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 700; c.readTimeout = 1500
            c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
        }.getOrNull() ?: return null
        val folders = Regex("href=\"([^\"?#]+)/\"").findAll(listing)
            .map { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") }.filter { !it.startsWith(".") && !it.contains("/") }.toList()
        fun n(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")
        val host = g.url.removePrefix("https://").removePrefix("http://").substringBefore('/').removeSuffix(".vercel.app")
        val keys = listOf(n(host), n(g.name)).filter { it.length >= 3 }
        val hit = folders.firstOrNull { f -> keys.any { it == n(f) } }
            ?: folders.firstOrNull { f -> val nf = n(f); nf.length >= 5 && keys.any { it.contains(nf) || nf.contains(it) } }
            ?: return null
        return "$base/" + java.net.URLEncoder.encode(hit, "UTF-8").replace("+", "%20") + "/"
    }

    private fun continueRun(g0: GameProfile?, url: String) {
        if (g0 == null) Store.lastUrl = url
        // BLUE PHONE EDIT: a typed localhost link is matched to its game by folder name, so clips
        // get the game's name and its public link, never localhost.
        val g = g0 ?: if (Pipeline.isLocal(url)) matchLocal(url) else null
        val name = g?.name ?: url.removePrefix("https://").removePrefix("http://").substringBefore('/')
        pendingLaunch = Triple(g?.id ?: "", name, url)
        val need = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (Store.faceCam) need.add(Manifest.permission.CAMERA)
        val missing = need.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) askProjection() else permLauncher.launch(missing.toTypedArray())
    }

    private fun openCamera() {
        val p = pendingLaunch ?: return
        SessionLog.reset(p.first, p.second, "camera", launchLen)
        startActivity(Intent(this, CameraActivity::class.java))
    }

    private fun askProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else mpm.createScreenCaptureIntent()
        projectionLauncher.launch(intent)
    }

    // Inbox

    data class Recording(val uri: Uri, val name: String, val durationMs: Long, val added: Long)

    private fun buildInbox(): View {
        val c = column(16)
        c.add(label("Clips from these recordings go to", 13f, MUTED, true))
        inboxGameSpinner = picker(listOf("No game"), 0) {}
        c.add(inboxGameSpinner, 6)
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        val filters = listOf("Screen", "Camera", "All")
        filterRow.addView(picker(listOf("Screen recordings", "Camera videos", "All videos"), filters.indexOf(Store.inboxFilter).coerceAtLeast(0)) {
            if (Store.inboxFilter != filters[it]) { Store.inboxFilter = filters[it]; refreshInbox() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(6) })
        filterRow.addView(blueButton("Pick a video", false) {
            pickVideo.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }.apply { textSize = 14f; setPadding(dp(8), 0, dp(8), 0) }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6) })
        c.add(filterRow, 10)
        val frame = FrameLayout(this)
        inboxList = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@MainActivity); clipToPadding = false; setPadding(0, 0, 0, dp(130)) }
        frame.addView(inboxList, FrameLayout.LayoutParams(-1, -1))
        val gate = column(8).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(PAPER)
        }
        gate.add(label("cliprig needs to see your screen recordings to list them here.", 15f, INK))
        gate.add(blueButton("Allow access to recordings") {
            val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
            videoPermLauncher.launch(p)
        }, 12)
        inboxGate = gate
        frame.addView(gate, FrameLayout.LayoutParams(-1, -2))
        c.add(frame, 12, 0)
        (frame.layoutParams as LinearLayout.LayoutParams).weight = 1f
        frame.layoutParams.height = 0
        return c
    }

    private fun hasVideoPerm(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    }

    private fun refreshInbox() {
        val games = Store.games()
        val names = listOf("No game") + games.map { it.name.ifBlank { it.url } }
        inboxGameSpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        val sel = games.indexOfFirst { it.id == inboxGameId }.let { if (it >= 0) it + 1 else 0 }
        inboxGameSpinner.setSelection(sel, false)
        inboxGameSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                inboxGameId = if (pos > 0) games[pos - 1].id else ""
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        if (!hasVideoPerm()) { inboxGate.visibility = View.VISIBLE; inboxList.adapter = null; return }
        inboxGate.visibility = View.GONE
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { queryRecordings() }
            val done = Store.doneInbox()
            inboxList.adapter = InboxAdapter(list, done)
        }
    }

    private fun queryRecordings(): List<Recording> {
        val out = mutableListOf<Recording>()
        val proj = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.DATE_ADDED
        )
        runCatching {
            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj,
                when (Store.inboxFilter) {
                    "Screen" -> "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                    "Camera" -> "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                    else -> "${MediaStore.Video.Media.RELATIVE_PATH} NOT LIKE ?"
                },
                when (Store.inboxFilter) {
                    "Screen" -> arrayOf("%Screen recordings%")
                    "Camera" -> arrayOf("DCIM/Camera%")
                    else -> arrayOf("%Movies/cliprig%")
                },
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < 40) {
                    val id = c.getLong(0)
                    out.add(
                        Recording(
                            ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                            c.getString(1) ?: "", c.getLong(2), c.getLong(3) * 1000
                        )
                    )
                }
            }
        }
        return out
    }

    private fun loadThumb(uri: Uri, into: ImageView) {
        val key = uri.toString()
        into.tag = key
        thumbs.get(key)?.let { into.setImageBitmap(it); return }
        into.setImageDrawable(null)
        lifecycleScope.launch {
            val b = withContext(Dispatchers.IO) { runCatching { contentResolver.loadThumbnail(uri, Size(270, 480), null) }.getOrNull() }
            if (b != null) { thumbs.put(key, b); if (into.tag == key) into.setImageBitmap(b) }
        }
    }

    private fun fmtDuration(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    inner class InboxAdapter(private val items: List<Recording>, private val done: Set<String>) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = if (items.isEmpty()) 1 else items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(CARD, dp(14).toFloat())
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = RecyclerView.LayoutParams(-1, dp(112)).apply { bottomMargin = dp(10) }
            }
            return object : RecyclerView.ViewHolder(row) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val row = h.itemView as LinearLayout
            row.removeAllViews()
            if (items.isEmpty()) {
                row.addView(label("No videos found here yet. Record with the Samsung screen recorder or the camera, or tap Pick a video.", 15f, MUTED))
                return
            }
            val r = items[pos]
            val img = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(BLUE_SOFT, dp(8).toFloat())
                clipToOutline = true
            }
            row.addView(img, LinearLayout.LayoutParams(dp(52), dp(92)))
            loadThumb(r.uri, img)
            val info = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
            info.addView(label(DateFormat.format("EEE MMM d, h:mm a", r.added).toString(), 15f, INK, true))
            info.addView(label(fmtDuration(r.durationMs) + if (done.contains(r.uri.toString())) "   clipped" else "", 13f, MUTED))
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(blueButton("Clip it") {
                Pipeline.fromUri(this@MainActivity, r.uri, inboxGameId, false)
                show("library")
            }.apply { textSize = 14f }, LinearLayout.LayoutParams(dp(96), dp(48)))
        }
    }

    // Library

    sealed class LibItem {
        data class Header(val name: String) : LibItem()
        data class Clip(val c: ClipRecord) : LibItem()
        data class Folder(val name: String, val count: Int, val newest: ClipRecord) : LibItem()
    }

    // BLUE PHONE EDIT: hold a clip to pick several, then share or delete them together.
    private val picked = linkedSetOf<String>()
    private lateinit var pickBar: LinearLayout
    private lateinit var problemCard: LinearLayout

    private fun paintPickBar() {
        pickBar.removeAllViews()
        pickBar.visibility = if (picked.isEmpty()) View.GONE else View.VISIBLE
        if (picked.isEmpty()) return
        val chosen = Store.clips().filter { it.id in picked }
        fun put(v: View) = pickBar.addView(v, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        put(blueButton("Share ${picked.size}") {
            val i = Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/mp4")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(chosen.map { Uri.parse(it.uri) }))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i, "Share clips"))
        }.apply { textSize = 14f; setPadding(0, 0, 0, 0) })
        put(blueButton("Delete ${picked.size}", false) {
            AlertDialog.Builder(this).setMessage("Delete these ${picked.size} clips?").setPositiveButton("Delete") { _, _ ->
                chosen.forEach { runCatching { contentResolver.delete(Uri.parse(it.uri), null, null) }; Store.removeClip(it.id) }
                picked.clear(); refreshLibrary()
            }.setNegativeButton("Keep", null).show()
        }.apply { textSize = 14f; setPadding(0, 0, 0, 0) })
        put(blueButton("Cancel", false) { picked.clear(); refreshLibrary() }.apply { textSize = 14f; setPadding(0, 0, 0, 0) })
    }

    private fun paintProblem() {
        problemCard.removeAllViews()
        problemCard.visibility = if (Store.problem.isBlank()) View.GONE else View.VISIBLE
        if (Store.problem.isBlank()) return
        problemCard.addView(label(Store.problem, 14f, INK), LinearLayout.LayoutParams(0, -2, 1f))
        problemCard.addView(label("OK", 16f, BLUE, true).apply { setPadding(dp(14), dp(8), dp(4), dp(8)); setOnClickListener { Store.problem = ""; paintProblem() } })
    }

    private fun buildLibrary(): View {
        val c = column(16)
        problemCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            background = rounded(BLUE_SOFT, dp(14).toFloat(), dp(1), BLUE); setPadding(dp(14), dp(10), dp(10), dp(10))
        }
        c.add(problemCard)
        pickBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; visibility = View.GONE }
        c.add(pickBar)
        libraryFilter = picker(listOf("All games"), 0) {}
        c.add(libraryFilter, 6)
        val frame = FrameLayout(this)
        libraryList = RecyclerView(this).apply { clipToPadding = false; setPadding(0, 0, 0, dp(130)) }
        frame.addView(libraryList, FrameLayout.LayoutParams(-1, -1))
        libraryEmpty = label("No clips yet. Record an app or cut a saved video, and the clips land here.", 15f, MUTED).apply {
            visibility = View.GONE
        }
        frame.addView(libraryEmpty, FrameLayout.LayoutParams(-1, -2))
        c.add(frame, 12, 0)
        (frame.layoutParams as LinearLayout.LayoutParams).weight = 1f
        return c
    }

    // BLUE PHONE EDIT: clips of the same app land in one folder, whether saved by name or web address.
    private fun folderOf(c: ClipRecord): String {
        AdKit.forName(c.gameName)?.let { return it.name }
        val g = Store.game(c.gameId)
        if (g != null && g.name.isNotBlank()) return g.name
        return c.gameName.ifBlank { "Other" }
    }

    private fun refreshLibrary() {
        if (!::libraryList.isInitialized) return
        paintPickBar(); paintProblem()
        val all = Store.clips()
        if (libraryFilterName != "All games" && all.none { folderOf(it) == libraryFilterName }) libraryFilterName = "All games"
        val names = listOf("All games") + all.map { folderOf(it) }.distinct().sorted()
        libraryFilter.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        libraryFilter.setSelection(names.indexOf(libraryFilterName).coerceAtLeast(0), false)
        libraryFilter.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (names[pos] != libraryFilterName) { libraryFilterName = names[pos]; refreshLibrary() }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        // BLUE PHONE EDIT: All games shows one folder per app with its clip count. Tap a folder to open it.
        val items = mutableListOf<LibItem>()
        if (libraryFilterName == "All games") {
            all.groupBy { folderOf(it) }.toSortedMap().forEach { (g, list) ->
                items.add(LibItem.Folder(g, list.size, list.maxByOrNull { it.createdAt }!!))
            }
        } else {
            val list = all.filter { folderOf(it) == libraryFilterName }
            items.add(LibItem.Header("${list.size} clip${if (list.size == 1) "" else "s"}. Hold one to pick several."))
            list.sortedByDescending { it.createdAt }.forEach { items.add(LibItem.Clip(it)) }
        }
        libraryFilter.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        libraryEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        val glm = GridLayoutManager(this, 3)
        glm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (items[position] is LibItem.Clip) 1 else 3
        }
        // Stay at the same spot in the list when a new clip arrives.
        val spot = libraryList.layoutManager?.onSaveInstanceState()
        libraryList.layoutManager = glm
        libraryList.adapter = LibraryAdapter(items)
        if (spot != null) glm.onRestoreInstanceState(spot)
    }

    inner class LibraryAdapter(private val items: List<LibItem>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size
        override fun getItemViewType(position: Int) = when (items[position]) { is LibItem.Header -> 0; is LibItem.Folder -> 2; else -> 1 }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == 2) {
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(CARD, dp(14).toFloat(), dp(1), LINE)
                    setPadding(dp(10), dp(10), dp(14), dp(10))
                    layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(5), dp(4), dp(5)) }
                }
                row.addView(ImageView(parent.context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = rounded(BLUE_SOFT, dp(10).toFloat()); clipToOutline = true
                }, LinearLayout.LayoutParams(dp(54), dp(96)))
                val text = LinearLayout(parent.context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
                text.addView(label("", 17f, INK, true))
                text.addView(label("", 14f, MUTED))
                row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(label("›", 28f, BLUE, true))
                return object : RecyclerView.ViewHolder(row) {}
            }
            val v: View = if (viewType == 0) label("", 16f, BLUE_DARK, true).apply {
                setPadding(dp(4), dp(14), dp(4), dp(6))
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            } else ImageView(parent.context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(BLUE_SOFT, dp(10).toFloat())
                clipToOutline = true
                val w = (parent.width - dp(24)) / 3
                layoutParams = RecyclerView.LayoutParams(-1, (w * 16 / 9).coerceAtLeast(dp(150))).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            return object : RecyclerView.ViewHolder(v) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            when (val it = items[pos]) {
                is LibItem.Header -> (h.itemView as TextView).text = it.name
                is LibItem.Folder -> {
                    val row = h.itemView as LinearLayout
                    loadThumb(Uri.parse(it.newest.uri), row.getChildAt(0) as ImageView)
                    val text = row.getChildAt(1) as LinearLayout
                    (text.getChildAt(0) as TextView).text = it.name
                    (text.getChildAt(1) as TextView).text = "${it.count} clip${if (it.count == 1) "" else "s"}, newest ${android.text.format.DateUtils.getRelativeTimeSpanString(it.newest.createdAt)}"
                    row.setOnClickListener { _ -> libraryFilterName = it.name; refreshLibrary() }
                    row.setOnLongClickListener { _ -> moveFolder(it.name); true }
                }
                is LibItem.Clip -> {
                    val img = h.itemView as ImageView
                    loadThumb(Uri.parse(it.c.uri), img)
                    img.alpha = if (picked.isNotEmpty() && it.c.id !in picked) 0.45f else 1f
                    img.foreground = if (it.c.id in picked) rounded(0x331E6BFF, dp(10).toFloat(), dp(4), BLUE) else null
                    fun toggle() { if (!picked.remove(it.c.id)) picked.add(it.c.id); paintPickBar(); notifyDataSetChanged() }
                    img.setOnClickListener { _ -> if (picked.isEmpty()) openPlayer(it.c) else toggle() }
                    img.setOnLongClickListener { _ -> toggle(); true }
                }
            }
        }
    }

    private fun openOverlay(v: View) {
        overlayHost.removeAllViews()
        overlayHost.addView(v, FrameLayout.LayoutParams(-1, -1))
        overlayHost.visibility = View.VISIBLE
    }

    private fun closeOverlay() {
        overlayHost.removeAllViews()
        overlayHost.visibility = View.GONE
    }

    private fun openPlayer(clip: ClipRecord) {
        val root = FrameLayout(this).apply { setBackgroundColor(0xF20A1020.toInt()) }
        val video = VideoView(this)
        // BLUE PHONE EDIT: size the player to the clip's own shape and center it in the space
        // above the buttons, so the top of the clip never gets cut off.
        root.addView(video, FrameLayout.LayoutParams(1, 1).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL })
        fun fit(vw: Int, vh: Int) {
            val availW = root.width - dp(24)
            val availH = root.height - dp(236) - dp(24)
            if (availW <= 0 || availH <= 0 || vw <= 0 || vh <= 0) return
            val s = minOf(availW.toFloat() / vw, availH.toFloat() / vh)
            val w = (vw * s).toInt(); val h = (vh * s).toInt()
            video.layoutParams = FrameLayout.LayoutParams(w, h).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(12) + (availH - h) / 2
            }
        }
        root.post { fit(9, 16) }
        video.setVideoURI(Uri.parse(clip.uri))
        video.setOnPreparedListener { it.isLooping = true; fit(it.videoWidth, it.videoHeight); video.start() }
        video.setOnErrorListener { _, _, _ -> toast("That clip file is gone"); true }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }
        bar.addView(label(clip.caption + if (clip.store.isNotBlank()) "   ·   ${clip.store} version" else "", 14f, 0xFFD6E4FF.toInt()).apply { maxLines = 1 })
        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        fun put(row: LinearLayout, v: View) {
            (v as? TextView)?.apply {
                maxLines = 1; setPadding(dp(4), 0, dp(4), 0)
                setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            row.addView(v, LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        put(r1, blueButton("Share") { share(Uri.parse(clip.uri)) })
        put(r1, blueButton("New caption") { Pipeline.regenerate(this, clip); closeOverlay() })
        put(r1, blueButton("Restyle") { Pipeline.restyle(this, clip); closeOverlay() })
        put(r2, blueButton("New music", false) { Pipeline.newMusic(this, clip); closeOverlay() })
        put(r2, blueButton("Delete", false) {
            AlertDialog.Builder(this).setMessage("Delete this clip?")
                .setPositiveButton("Delete") { _, _ ->
                    runCatching { contentResolver.delete(Uri.parse(clip.uri), null, null) }
                    Store.removeClip(clip.id); closeOverlay(); refreshLibrary()
                }.setNegativeButton("Keep", null).show()
        })
        put(r2, blueButton("Close", false) { closeOverlay() })
        bar.addView(r1); bar.addView(r2)
        // BLUE PHONE EDIT: ad kit actions for the store games.
        val kit = AdKit.forName(clip.gameName)
        val r3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        if (kit != null) {
            put(r3, blueButton("Make store versions") {
                AlertDialog.Builder(this)
                    .setMessage("Make ${kit.stores().size} copies of this clip, one leading with each store: ${kit.stores().joinToString(", ")}?")
                    .setPositiveButton("Make them") { _, _ -> Pipeline.storeVersions(this, clip); closeOverlay(); toast("Making store versions") }
                    .setNegativeButton("Not now", null).show()
            })
            put(r3, blueButton("Copy store text", false) {
                val here = AdKit.lead(kit, clip.store.ifBlank { Store.kitLead })
                kitScreen.copy(AdKit.blurb(kit, here), "$here store text copied")
            })
        } else {
            put(r3, blueButton("Ad kit", false) { closeOverlay(); show("kit") })
        }
        // BLUE PHONE EDIT: one recording can become a demo, an ad and single clips.
        put(r3, blueButton("Cut again", false) {
            val names = styleNames.toTypedArray()
            AlertDialog.Builder(this).setTitle("Make from the same recording").setItems(names) { _, i ->
                Store.clipStyle = styleKeys[i]; paintStyles()
                Pipeline.recut(this, clip); closeOverlay()
            }.show()
        })
        bar.addView(r3)
        root.addView(bar, FrameLayout.LayoutParams(-1, dp(236)).apply { gravity = Gravity.BOTTOM })
        openOverlay(root)
    }

    private fun share(uri: Uri) {
        val i = Intent(Intent.ACTION_SEND).setType("video/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Share clip"))
    }

    // Themes

    private fun buildThemes(): View {
        val c = column(12)
        preview = ThemePreviewView(this).apply { background = rounded(0xFF0A1020.toInt(), dp(16).toFloat()) }
        c.add(preview, 0, dp(330))
        val opts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        val introPick = picker(listOf("Intro on", "Intro off"), if (Store.introOn) 0 else 1) {
            Store.introOn = it == 0; preview.intro = Store.introOn; preview.theme = preview.theme
        }
        val modePick = picker(listOf("Preview a game ad", "Preview one take"), 0) {
            preview.rapid = it == 0; preview.theme = preview.theme
        }
        opts.addView(introPick, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(6) })
        opts.addView(modePick, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6) })
        c.add(opts, 10)
        val scroll = ScrollView(this)
        themeList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(130)) }
        scroll.addView(themeList)
        scroll.clipToPadding = false
        c.add(scroll, 10, 0)
        (scroll.layoutParams as LinearLayout.LayoutParams).weight = 1f
        return c
    }

    private fun refreshThemes() {
        preview.intro = Store.introOn
        val g = Store.game(Store.lastGameId)
        preview.title = g?.name?.ifBlank { null } ?: "Your Game"
        val link = g?.promoUrl?.ifBlank { null } ?: Store.defaultPromo.ifBlank { null } ?: g?.url ?: ""
        preview.endText = g?.endText?.ifBlank { null } ?: ("play it at\n" + (link.removePrefix("https://").removePrefix("http://").trimEnd('/').ifBlank { "yourgame.site" }))
        preview.tagline = g?.tagline?.ifBlank { null } ?: Store.defaultTagline
        preview.popups = g?.popups?.takeIf { it.isNotEmpty() } ?: Store.defaultPopups
        preview.caption = (g?.captions?.firstOrNull() ?: Store.defaultCaptions.firstOrNull() ?: "this run was unreal")
        preview.theme = if (Store.theme == "random") ComicTheme else ThemeBook.byId(Store.theme)
        themeList.removeAllViews()
        val entries = ThemeBook.all.map { Triple(it.id, it.label, it.blurb) } +
            Triple("random", "Surprise Me", "A different theme on every clip")
        for ((id, name, blurb) in entries) {
            val selected = Store.theme == id
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(if (selected) BLUE_SOFT else CARD, dp(14).toFloat(), dp(2), if (selected) BLUE else LINE)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setOnClickListener {
                    Store.theme = id
                    refreshThemes()
                }
            }
            row.addView(label((if (selected) "\u25C9  " else "\u25CB  ") + name, 17f, if (selected) BLUE_DARK else INK, true))
            row.addView(label(blurb, 13f, MUTED))
            themeList.addView(row, LinearLayout.LayoutParams(-1, dp(78)).apply { bottomMargin = dp(8) })
        }
    }

    // Music

    private fun buildMusic(): View {
        val c = column(16)
        c.add(label("Music on clips", 13f, MUTED, true))
        val modes = listOf("Queue", "Random", "Off")
        musicModePick = picker(listOf("Play my queue in order", "Random from folder", "No music"), modes.indexOf(Store.musicMode).coerceAtLeast(0)) {
            Store.musicMode = modes[it]
        }
        c.add(musicModePick, 6)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        val starts = listOf(0, 15, 30, 45, 60)
        row.addView(picker(listOf("Songs start at the top", "Start 15 seconds in", "Start 30 seconds in", "Start 45 seconds in", "Start a minute in"),
            starts.indexOf(Store.musicStartSec).coerceAtLeast(0)) { Store.musicStartSec = starts[it] },
            LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { rightMargin = dp(6) })
        row.addView(blueButton("Pick folder", false) { folderLauncher.launch(null) }.apply { textSize = 14f; setPadding(dp(6), 0, dp(6), 0) },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6) })
        c.add(row, 10)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
        musicInfo = label("", 13f, MUTED).apply { maxLines = 2 }
        row2.addView(musicInfo, LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { rightMargin = dp(6) })
        row2.addView(blueButton("Clear queue", false) {
            Store.musicQueue = emptyList(); Store.queueIndex = 0; refreshMusic()
        }.apply { textSize = 14f; setPadding(dp(6), 0, dp(6), 0) }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6) })
        c.add(row2, 10)
        val scroll = ScrollView(this).apply { clipToPadding = false }
        musicList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(130)) }
        scroll.addView(musicList)
        c.add(scroll, 10, 0)
        (scroll.layoutParams as LinearLayout.LayoutParams).weight = 1f
        return c
    }

    private fun refreshMusic() {
        musicModePick.setSelection(listOf("Queue", "Random", "Off").indexOf(Store.musicMode).coerceAtLeast(0), false)
        musicList.removeAllViews()
        lifecycleScope.launch {
            val tracks = withContext(Dispatchers.IO) { ClipEditor.musicList(this@MainActivity) }
            val queue = Store.musicQueue
            musicInfo.text = if (Store.musicFolder.isEmpty()) "Pick a folder with your songs first."
            else "Tap a song to add it to the queue, tap again to take it out. Next up is spot ${if (queue.isEmpty()) "one" else (Store.queueIndex % queue.size + 1).toString()}."
            musicList.removeAllViews()
            if (tracks.isEmpty()) {
                musicList.addView(label(if (Store.musicFolder.isEmpty()) "No music folder picked yet." else "No songs found in that folder.", 15f, MUTED))
                return@launch
            }
            for ((uri, name) in tracks) {
                val pos = queue.indexOf(uri.toString())
                val r = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(if (pos >= 0) BLUE_SOFT else CARD, dp(14).toFloat(), dp(2), if (pos >= 0) BLUE else LINE)
                    setPadding(dp(10), dp(6), dp(8), dp(6))
                }
                val badge = label(if (pos >= 0) (pos + 1).toString() else "+", 16f, if (pos >= 0) Color.WHITE else BLUE, true).apply {
                    gravity = Gravity.CENTER
                    background = rounded(if (pos >= 0) BLUE else BLUE_SOFT, dp(18).toFloat())
                }
                r.addView(badge, LinearLayout.LayoutParams(dp(36), dp(36)))
                r.addView(label(name, 15f, INK, true).apply { maxLines = 2; setPadding(dp(12), 0, dp(8), 0) }, LinearLayout.LayoutParams(0, -2, 1f))
                val playing = playingUri == uri.toString()
                r.addView(blueButton(if (playing) "\u25A0" else "\u25B6", !playing) { togglePreview(uri) }.apply {
                    textSize = 16f; setPadding(0, 0, 0, 0)
                }, LinearLayout.LayoutParams(dp(56), dp(44)))
                r.setOnClickListener {
                    val q = Store.musicQueue.toMutableList()
                    if (!q.remove(uri.toString())) q.add(uri.toString())
                    Store.musicQueue = q
                    if (Store.musicMode != "Off" && q.isNotEmpty()) Store.musicMode = "Queue"
                    refreshMusic()
                }
                musicList.addView(r, LinearLayout.LayoutParams(-1, dp(64)).apply { bottomMargin = dp(8) })
            }
        }
    }

    private fun togglePreview(uri: Uri) {
        val was = playingUri
        stopPreview()
        if (was != uri.toString()) {
            runCatching {
                player = android.media.MediaPlayer().apply {
                    setDataSource(this@MainActivity, uri)
                    setOnPreparedListener { it.seekTo(Store.musicStartSec * 1000); it.start() }
                    setOnCompletionListener { stopPreview(); if (current == "music") refreshMusic() }
                    prepareAsync()
                }
                playingUri = uri.toString()
            }
        }
        if (current == "music") refreshMusic()
    }

    private fun stopPreview() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingUri = ""
    }

    override fun onPause() {
        super.onPause()
        if (playingUri.isNotEmpty()) { stopPreview(); if (current == "music") refreshMusic() }
        radioScreen.stop() // GREEN PHONE EDIT
    }

    // Games

    private fun buildGames(): View {
        val c = column(16)
        c.add(blueButton("Add a game") { editGame(GameProfile()) }, 0, dp(56))
        // BLUE PHONE EDIT: one tap loads every app on the project list with its test link.
        c.add(blueButton("Load all my apps", false) { loadAllApps() }, 8, dp(52))
        val find = field("search your games and apps", "")
        find.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { gamesFind = e?.toString()?.trim()?.lowercase().orEmpty(); refreshGames() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
        })
        c.add(find, 8)
        gamesList = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@MainActivity); clipToPadding = false; setPadding(0, 0, 0, dp(130)) }
        c.add(gamesList, 12, 0)
        (gamesList.layoutParams as LinearLayout.LayoutParams).weight = 1f
        return c
    }

    // BLUE PHONE EDIT: the list comes fresh from the software catalog when there is internet, and from
    // the copy inside the app when there is not. Call out lines come from each app's own blurb.
    private fun loadAllApps() {
        toast("Loading your apps")
        lifecycleScope.launch {
            val live = withContext(Dispatchers.IO) { runCatching {
                val c = java.net.URL("https://raw.githubusercontent.com/sudosilo/mohave-wtf/main/mohave-wtf-v1-catalog.js").openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 5000; c.readTimeout = 8000
                val t = c.inputStream.bufferedReader().use { it.readText() }
                org.json.JSONArray(t.substring(t.indexOf('['), t.lastIndexOf(']') + 1))
            }.getOrNull() }
            val a = live ?: runCatching { org.json.JSONArray(assets.open("2026-11-30-blue-cliprig-apps.json").bufferedReader().readText()) }.getOrNull() ?: org.json.JSONArray()
            val added = mergeApps(a)
            refreshGames(); refreshLaunchGames()
            toast(if (added > 0) "Added $added apps" else "All your apps are already here")
        }
    }

    // Turns a blurb into short call outs. "Pick a beat, tap a sound and bend it" becomes two lines.
    private fun callLines(blurb: String): List<String> {
        val out = mutableListOf<String>()
        for (s in blurb.split(Regex("(?<=[.!?])\\s+")).map { it.trim().trimEnd('.') }) {
            val parts = s.split(Regex(",\\s+")).map { it.removePrefix("and ").trim() }
            if (s.length > 48 && parts.size >= 3 && parts.all { it.split(" ").size in 2..9 }) out.addAll(parts.map { it.replaceFirstChar(Char::uppercase) })
            else out.add(s)
        }
        return out.filter { it.length in 6..64 }.ifEmpty { out.filter { it.length in 6..90 } }.take(5)
    }

    private fun mergeApps(a: org.json.JSONArray): Int {
        val list = Store.games()
        if (list.none { it.url.contains("appassets.androidplatform.net/tvwall") }) {
            list.add(0, GameProfile(name = "TV Wall", url = "https://appassets.androidplatform.net/tvwall/index.html",
                tagline = "A wall of TVs that reacts to sound and pictures", promoUrl = "https://sudosilo.github.io/2026-12-19-orange-tvwall/"))
        }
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
                // Never write over words you typed yourself.
                if (old.kind.isBlank()) old.kind = kind
                if (old.tagline.isBlank()) old.tagline = o.optString("tag")
                if (old.popups.isEmpty()) old.popups = lines.toMutableList()
            }
        }
        Store.saveGames(list)
        return added
    }

    // BLUE PHONE EDIT: offline play opens the same game from the server running on this phone.
    private fun offlineUrl(url: String): String {
        val host = url.removePrefix("https://").removePrefix("http://").substringBefore('/')
        val folder = host.removeSuffix(".vercel.app")
        val base = Store.offlineBase.trim().removePrefix("http://").trimEnd('/')
        return "http://$base/$folder/"
    }

    private var gamesFind = ""

    private fun refreshGames() {
        if (!::gamesList.isInitialized) return
        val list = Store.games().filter { gamesFind.isEmpty() || it.name.lowercase().contains(gamesFind) || it.url.lowercase().contains(gamesFind) }
        gamesList.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = if (list.isEmpty()) 1 else list.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(CARD, dp(14).toFloat())
                    setPadding(dp(14), dp(10), dp(10), dp(10))
                    layoutParams = RecyclerView.LayoutParams(-1, dp(84)).apply { bottomMargin = dp(10) }
                }
                return object : RecyclerView.ViewHolder(row) {}
            }
            override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
                val row = h.itemView as LinearLayout
                row.removeAllViews()
                if (list.isEmpty()) {
                    row.addView(label(if (gamesFind.isNotEmpty()) "Nothing matches that." else "No games saved yet. Add your games so clips get the right title, captions and end card.", 15f, MUTED))
                    return
                }
                val g = list[pos]
                val info = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                info.addView(label(g.name.ifBlank { "Untitled" }, 16f, INK, true).apply { maxLines = 1 })
                info.addView(label(g.url.removePrefix("https://"), 13f, MUTED).apply { maxLines = 1 })
                info.setOnClickListener { editGame(g) }
                row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(blueButton("Record") { startRun(g) }.apply { textSize = 14f }, LinearLayout.LayoutParams(dp(96), dp(48)))
            }
        }
    }

    private fun editGame(g: GameProfile) {
        val scroll = ScrollView(this).apply { setBackgroundColor(PAPER) }
        val c = column(20)
        c.add(label(if (g.name.isBlank()) "New game" else "Edit game", 22f, INK, true))
        c.add(infoLabel("Name", "The game name shown on the clips."), 16)
        val name = field("game name", g.name); c.add(name, 6)
        c.add(infoLabel("Test link", "The address ClipRig opens so you can play. Only you use it."), 14)
        val url = field("like mobbyhill.vercel.app", g.url); c.add(url, 6)
        c.add(infoLabel("Captions", "Text across the top of clips. One per line, one picked per clip."), 14)
        val caps = field("caption lines", g.captions.joinToString("\n"), true); c.add(caps, 6)
        c.add(infoLabel("Ad link", "The address viewers see at the end of the clip, like your itch.io page. Leave it blank to use the one in Settings."), 14)
        val promo = field("like sudosilo.itch.io/mobbyhill", g.promoUrl); c.add(promo, 6)
        c.add(infoLabel("Intro line", "One sentence shown at the start of each clip."), 14)
        val tag = field("intro line", g.tagline).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        c.add(tag, 6)
        c.add(infoLabel("Pop up lines", "Short lines that pop up during the clip. One per line."), 14)
        val pops = field("pop up lines", g.popups.joinToString("\n"), true); c.add(pops, 6)
        c.add(infoLabel("End card text", "Words on the last screen of the clip. Leave it blank to show the ad link."), 14)
        val end = field("end card text", g.endText); c.add(end, 6)
        val hook = CheckBox(this).apply { text = "Event hook installed in this game"; isChecked = g.hook; setTextColor(INK) }
        c.add(hook, 14)
        c.add(label("Games can call cliprig.mark('highscore') from their code when something big happens.", 13f, MUTED), 4)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        fun put(v: View) = row.addView(v, LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        put(blueButton("Save") {
            g.name = name.text.toString().trim()
            g.url = normalizeUrl(url.text.toString())
            g.captions = caps.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
            g.endText = end.text.toString().trim()
            g.promoUrl = promo.text.toString().trim()
            g.tagline = tag.text.toString().trim()
            g.popups = pops.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
            g.hook = hook.isChecked
            Store.upsertGame(g); closeOverlay(); refreshGames(); refreshLaunchGames()
        })
        put(blueButton("Delete", false) {
            Store.deleteGame(g.id); closeOverlay(); refreshGames(); refreshLaunchGames()
        })
        put(blueButton("Close", false) { closeOverlay() })
        c.add(row, 20)
        scroll.addView(c)
        openOverlay(scroll)
    }

    private fun editDefaultCaptions() {
        val scroll = ScrollView(this).apply { setBackgroundColor(PAPER) }
        val c = column(20)
        c.add(label("Default text", 22f, INK, true))
        c.add(label("Used for any game that leaves these blank.", 13f, MUTED), 6)
        c.add(label("Link to advertise", 13f, MUTED, true), 14)
        val promo = field("link to advertise", Store.defaultPromo); c.add(promo, 6)
        c.add(label("Intro line", 13f, MUTED, true), 14)
        val tag = field("intro line", Store.defaultTagline).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        c.add(tag, 6)
        c.add(label("Captions, one per line", 13f, MUTED, true), 14)
        val f = field("caption lines", Store.defaultCaptions.joinToString("\n"), true); c.add(f, 6)
        c.add(label("Pop up lines, one per line", 13f, MUTED, true), 14)
        val pops = field("pop up lines", Store.defaultPopups.joinToString("\n"), true); c.add(pops, 6)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        row.addView(blueButton("Save") {
            Store.defaultPromo = promo.text.toString().trim()
            Store.defaultTagline = tag.text.toString().trim()
            Store.defaultCaptions = f.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            Store.defaultPopups = pops.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            closeOverlay()
            if (current == "themes") refreshThemes()
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(6) })
        row.addView(blueButton("Close", false) { closeOverlay() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { leftMargin = dp(6) })
        c.add(row, 20)
        scroll.addView(c)
        openOverlay(scroll)
    }

    private fun chooseGame(title: String, onPick: (String) -> Unit) {
        val games = Store.games()
        val names = (listOf("No game") + games.map { it.name.ifBlank { it.url } }).toTypedArray()
        AlertDialog.Builder(this).setTitle(title)
            .setItems(names) { _, which -> onPick(if (which == 0) "" else games[which - 1].id) }
            .show()
    }

    // Status and updates

    private fun showStatus(s: Pipeline.Status) {
        if (!::progressCard.isInitialized) return
        if (!s.running && current == "library") paintProblem()
        if (s.running) {
            progressCard.removeCallbacks(hideProgress)
            progressCard.visibility = View.VISIBLE
            progressText.text = s.text
            progressBar.progress = (s.progress * 1000).toInt()
        } else if (progressCard.visibility == View.VISIBLE) {
            progressBar.progress = 1000
            progressCard.postDelayed(hideProgress, 3500)
        }
    }

    private val hideProgress = Runnable { progressCard.visibility = View.GONE }

    private fun checkUpdate(userAsked: Boolean) {
        lifecycleScope.launch {
            val r = Updater.latest()
            if (r == null) { if (userAsked) toast("Could not reach GitHub for updates"); return@launch }
            if (r.version <= BuildConfig.VERSION_CODE) {
                updatePill.visibility = View.INVISIBLE
                updateItem.text = "Up to date, ${BuildConfig.VERSION_NAME}"
                if (userAsked) toast("cliprig is up to date")
                return@launch
            }
            pendingRelease = r
            updateItem.text = "v${r.version} is ready, tap to install"
            updatePill.visibility = View.VISIBLE
            if (userAsked) installUpdate()
        }
    }

    private fun installUpdate() {
        val r = pendingRelease ?: return checkUpdate(true)
        if (!Updater.canInstall(this)) { Updater.openInstallPermission(this); return }
        showStatus(Pipeline.Status(true, "Downloading update v${r.version}", 0f))
        lifecycleScope.launch {
            val ok = Updater.downloadAndInstall(this@MainActivity, r) { p ->
                runOnUiThread { showStatus(Pipeline.Status(true, "Downloading update v${r.version}", p)) }
            }
            showStatus(Pipeline.Status(false, "", 1f))
            if (!ok) toast("Update download failed, try again")
        }
    }
}
