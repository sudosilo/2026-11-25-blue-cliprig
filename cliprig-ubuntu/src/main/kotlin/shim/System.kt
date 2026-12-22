@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package android.content

// BLUE PHONE EDIT: files, settings and the media library, kept in ordinary folders on Ubuntu.

import android.database.Cursor
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

interface SharedPreferences {
    fun getInt(k: String, d: Int): Int
    fun getFloat(k: String, d: Float): Float
    fun getBoolean(k: String, d: Boolean): Boolean
    fun getString(k: String, d: String?): String?
    fun getStringSet(k: String, d: Set<String>?): Set<String>?
    fun edit(): Editor
    interface Editor {
        fun putInt(k: String, v: Int): Editor
        fun putFloat(k: String, v: Float): Editor
        fun putBoolean(k: String, v: Boolean): Editor
        fun putString(k: String, v: String?): Editor
        fun putStringSet(k: String, v: Set<String>?): Editor
        fun apply()
    }
}

class FilePrefs(private val f: File) : SharedPreferences {
    private val o: JSONObject = if (f.exists()) JSONObject(f.readText()) else JSONObject()
    /** While this is set, changes last for one run and are not written down. */
    private val once = HashMap<String, Any>()
    @Volatile var temporary = false

    @Synchronized private fun raw(k: String): Any? = once[k] ?: o.opt(k)
    override fun getInt(k: String, d: Int) = (raw(k) as? Number)?.toInt() ?: d
    override fun getFloat(k: String, d: Float) = (raw(k) as? Number)?.toFloat() ?: d
    override fun getBoolean(k: String, d: Boolean) = raw(k) as? Boolean ?: d
    override fun getString(k: String, d: String?) = raw(k) as? String ?: d
    override fun getStringSet(k: String, d: Set<String>?): Set<String>? = (raw(k) as? JSONArray)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: d

    @Synchronized private fun save(m: Map<String, Any?>) {
        m.forEach { (k, v) -> if (temporary && v != null) once[k] = v else { once.remove(k); o.put(k, v ?: JSONObject.NULL) } }
        if (temporary) return
        f.parentFile.mkdirs()
        val t = File(f.path + ".new"); t.writeText(o.toString(1))
        java.nio.file.Files.move(t.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    override fun edit() = object : SharedPreferences.Editor {
        private val m = LinkedHashMap<String, Any?>()
        override fun putInt(k: String, v: Int) = apply { m[k] = v }
        override fun putFloat(k: String, v: Float) = apply { m[k] = v.toDouble() }
        override fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }
        override fun putString(k: String, v: String?) = apply { m[k] = v }
        override fun putStringSet(k: String, v: Set<String>?) = apply { m[k] = v?.let { JSONArray(it) } }
        override fun apply() = save(m)
    }
}

class ContentValues {
    internal val m = HashMap<String, Any?>()
    fun put(k: String, v: String?) { m[k] = v }
    fun put(k: String, v: Int?) { m[k] = v }
    fun clear() = m.clear()
}

class AssetManager { fun open(p: String): InputStream = AssetManager::class.java.getResourceAsStream("/assets/$p") ?: throw java.io.FileNotFoundException(p) }

class ContentResolver(private val videos: File) {
    fun openInputStream(u: Uri): InputStream = File(u.path!!).inputStream()
    fun openOutputStream(u: Uri): OutputStream = File(u.path!!).outputStream()
    fun insert(where: Uri, v: ContentValues): Uri? {
        val rel = (v.m["relative_path"] as String).removePrefix("Movies/cliprig").trim('/')
        val d = File(videos, rel).apply { mkdirs() }
        return Uri.fromFile(File(d, v.m["_display_name"] as String))
    }
    fun update(u: Uri, v: ContentValues, w: String?, a: Array<String>?) = 1
    fun delete(u: Uri, w: String?, a: Array<String>?): Int = if (File(u.path!!).delete()) 1 else 0
    fun query(u: Uri, cols: Array<String>, s: String?, a: Array<String>?, o: String?): Cursor? {
        val kinds = setOf("mp3", "wav", "ogg", "opus", "m4a", "flac", "aac")
        val f = File(u.path!!)
        val list = if (f.isFile) listOf(f) else f.listFiles()?.toList() ?: return null
        return Cursor(list.filter { it.extension.lowercase() in kinds }.map { arrayOf(it.absolutePath, "audio/${it.extension}", it.name) })
    }
}

class Context(val filesDir: File, val cacheDir: File, videos: File) {
    val applicationContext: Context get() = this
    val contentResolver = ContentResolver(videos)
    val assets = AssetManager()
    val prefs = FilePrefs(File(filesDir, "settings.json"))
    fun getSharedPreferences(n: String, mode: Int): SharedPreferences = prefs
    @Suppress("UNCHECKED_CAST")
    fun <T> getSystemService(c: Class<T>): T = c.getDeclaredConstructor().newInstance()
    companion object { const val MODE_PRIVATE = 0 }
}
