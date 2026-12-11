package vn.zeeboard.sticker

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Cho app đang chat đọc đúng một sticker / ảnh khi bạn gửi nó (quyền đọc tạm thời do Android cấp).
 * Không mở cho ai khác (exported=false), chỉ đọc, chỉ trong thư mục sticker và thư mục ảnh chờ gửi.
 */
class StickerProvider : ContentProvider() {
    override fun onCreate() = true

    private fun fileFor(uri: Uri): File {
        val segs = uri.pathSegments
        if (segs.size != 2) throw FileNotFoundException()
        val name = segs[1]
        if (name.contains('/') || name.contains("..")) throw FileNotFoundException()
        val dir = when (segs[0]) {
            "s" -> StickerStore.dir(context!!)
            "c" -> StickerStore.sendDir(context!!)
            else -> throw FileNotFoundException()
        }
        val f = File(dir, name)
        if (!f.isFile) throw FileNotFoundException()
        return f
    }

    override fun getType(uri: Uri): String? = try { StickerStore.mimeOf(fileFor(uri)) } catch (e: Exception) { null }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read only")
        return ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = fileFor(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols)
        c.addRow(cols.map {
            when (it) {
                OpenableColumns.DISPLAY_NAME -> f.name
                OpenableColumns.SIZE -> f.length()
                else -> null
            }
        })
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
