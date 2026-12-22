@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package android.os

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PowerManager {
    class WakeLock { fun acquire(ms: Long) {}; fun release() {} }
    fun newWakeLock(level: Int, tag: String) = WakeLock()
    companion object { const val PARTIAL_WAKE_LOCK = 1 }
}

class Looper { companion object { private val main = Looper(); @JvmStatic fun getMainLooper() = main } }

class Handler(l: Looper) {
    fun post(r: Runnable): Boolean { pool.execute(r); return true }
    fun postDelayed(r: Runnable, ms: Long): Boolean { pool.schedule(r, ms, TimeUnit.MILLISECONDS); return true }
    private companion object { val pool = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } } }
}
