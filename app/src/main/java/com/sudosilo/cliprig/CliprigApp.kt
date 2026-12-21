package com.sudosilo.cliprig

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class CliprigApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        // BLUE PHONE EDIT: keep the last crash so the app can show what broke on the next open.
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { java.io.File(filesDir, "last-crash.txt").writeText(android.util.Log.getStackTraceString(e).take(4000)) }
            prev?.uncaughtException(t, e)
        }
        UiMode.look = Store.look
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(RecordService.CHANNEL, "Recording", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(WorkService.CHANNEL, "Cutting clips", NotificationManager.IMPORTANCE_LOW)
        )
        Thread { runCatching { Store.cleanupRaw() } }.start()
        RecordService.onFinished = { session -> onRunFinished(session) }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun onRunFinished(session: Session?) {
        PlayActivity.current?.finish()
        if (session != null) Pipeline.fromSession(this, session)
        else if (!SessionLog.throwAway) Store.problem = "That recording could not be saved. Nothing was captured."
        startActivity(
            android.content.Intent(this, MainActivity::class.java)
                .putExtra("screen", "library")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }
}

object SessionLog {
    @Volatile var active = false
    @Volatile var throwAway = false // BLUE PHONE EDIT
    var baseNs = 0L
    var gameId = ""
    var gameName = ""
    var url = ""
    var clipLenSec = 15
    val taps = mutableListOf<Long>()
    val marks = mutableListOf<Long>()
    val events = mutableListOf<GameEvent>()
    val quiet = mutableListOf<Pair<Long, Long>>() // BLUE PHONE EDIT: buttons on screen
    private var shownAt = -1L
    var listener: (() -> Unit)? = null

    fun reset(id: String, name: String, u: String, len: Int) {
        synchronized(this) {
            throwAway = false
            gameId = id; gameName = name; url = u; clipLenSec = len
            taps.clear(); marks.clear(); events.clear(); quiet.clear(); shownAt = -1L
            baseNs = System.nanoTime()
        }
    }

    private fun now(): Long = (System.nanoTime() - baseNs) / 1_000_000L

    fun tap() { if (active) synchronized(this) { taps.add(now()) } }
    fun mark() { if (active) { synchronized(this) { marks.add(now()) }; listener?.invoke() } }
    fun event(type: String) { if (active) { synchronized(this) { events.add(GameEvent(now(), type)) }; listener?.invoke() } }
    fun buttons(shown: Boolean) = synchronized(this) {
        if (shown) { if (shownAt < 0) shownAt = now() }
        else if (shownAt >= 0) { quiet.add(shownAt to now()); shownAt = -1L }
    }
    fun highlightCount(): Int = synchronized(this) { marks.size + events.size }
}
