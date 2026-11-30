package com.sudosilo.cliprig

// BLUE PHONE EDIT: keeps clip cutting alive when you leave the app. Android kills background
// work after a while, a foreground service with a progress notification it leaves alone.

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

class WorkService : Service() {

    companion object {
        const val CHANNEL = "cliprig_work"
        private const val ID = 8
        @Volatile var running = false

        fun start(ctx: Context) {
            runCatching { ctx.startForegroundService(Intent(ctx, WorkService::class.java)) }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, WorkService::class.java)) }
        }

        fun update(ctx: Context, text: String, progress: Float) {
            if (!running) return
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx, text, progress)) }
        }

        fun build(ctx: Context, text: String, progress: Float): Notification {
            val open = PendingIntent.getActivity(
                ctx, 2,
                Intent(ctx, MainActivity::class.java).putExtra("screen", "library")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return Notification.Builder(ctx, CHANNEL)
                .setContentTitle("cliprig is cutting clips")
                .setContentText(text.ifBlank { "Working, you can leave the app" })
                .setSmallIcon(android.R.drawable.ic_menu_slideshow)
                .setColor(0xFF1E6BFF.toInt())
                .setProgress(100, (progress.coerceIn(0f, 1f) * 100).toInt(), progress <= 0f)
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val s = Pipeline.status
        val n = build(this, s.text, s.progress)
        runCatching {
            when {
                Build.VERSION.SDK_INT >= 35 -> startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
                else -> startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }
            running = true
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        running = false
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }
}
