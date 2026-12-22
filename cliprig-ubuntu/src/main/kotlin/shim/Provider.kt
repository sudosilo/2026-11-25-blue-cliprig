@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package android.provider

import android.net.Uri
import java.io.File

object MediaStore {
    open class Columns {
        val DISPLAY_NAME = "_display_name"; val MIME_TYPE = "mime_type"; val RELATIVE_PATH = "relative_path"; val IS_PENDING = "is_pending"
    }
    object Video { object Media : Columns() { val EXTERNAL_CONTENT_URI = Uri.parse("media:video") } }
    object Images { object Media : Columns() { val EXTERNAL_CONTENT_URI = Uri.parse("media:images") } }
}

object DocumentsContract {
    object Document { const val COLUMN_DOCUMENT_ID = "document_id"; const val COLUMN_MIME_TYPE = "mime_type"; const val COLUMN_DISPLAY_NAME = "_display_name" }
    fun getTreeDocumentId(u: Uri) = u.path ?: ""
    fun buildChildDocumentsUriUsingTree(u: Uri, id: String) = u
    fun buildDocumentUriUsingTree(u: Uri, id: String?) = Uri.fromFile(File(id!!))
}
