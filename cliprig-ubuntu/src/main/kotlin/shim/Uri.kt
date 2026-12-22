@file:Suppress("unused", "PackageDirectoryMismatch")
package android.net

import java.io.File

data class Uri(private val s: String) {
    val scheme: String? get() = if (s.startsWith("/")) "file" else s.substringBefore(":", "").ifEmpty { null }
    val path: String? get() = if (s.startsWith("/")) s else runCatching { java.net.URI(s).path }.getOrNull()
    override fun toString() = s
    companion object {
        @JvmStatic fun parse(s: String) = Uri(s)
        @JvmStatic fun fromFile(f: File) = Uri(java.net.URI("file", "", f.absolutePath, null).toString())
    }
}
