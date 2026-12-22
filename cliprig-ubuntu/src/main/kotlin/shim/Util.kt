@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package android.util

object Log {
    private val on = System.getenv("CLIPRIG_LOG") != null
    @JvmStatic fun w(t: String, m: String, e: Throwable): Int { if (on) { System.err.println("$t: $m"); e.printStackTrace() }; return 0 }
    @JvmStatic fun e(t: String, m: String, e: Throwable): Int = w(t, m, e)
}

object Base64 {
    const val NO_WRAP = 2
    @JvmStatic fun encodeToString(b: ByteArray, f: Int): String = java.util.Base64.getEncoder().encodeToString(b)
}
