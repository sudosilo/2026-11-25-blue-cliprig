@file:Suppress("PackageDirectoryMismatch")
package android.database

class Cursor(private val rows: List<Array<String>>) : java.io.Closeable {
    private var i = -1
    fun moveToNext() = ++i < rows.size
    fun getString(c: Int): String? = rows[i][c]
    override fun close() {}
}
