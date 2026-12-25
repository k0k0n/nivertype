package app.nivert.keyboard

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Podaje obraz ze schowka aplikacji, do której go wklejamy. Niedostępny z zewnątrz: system daje
 * jednorazowy dostęp do jednego pliku, dopiero gdy użytkownik stuknie obraz.
 */
class ClipProvider : ContentProvider() {

    override fun onCreate() = true

    private fun file(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (uri.pathSegments.size != 1 || !Clips.validName(name)) return null
        return File(dir(context ?: return null), name).takeIf { it.isFile }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("tylko odczyt")
        val f = file(uri) ?: throw FileNotFoundException("brak obrazu")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = uri.lastPathSegment?.let(Clips::mimeOf)

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?,
    ): Cursor? {
        val f = file(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply {
            addRow(cols.map {
                when (it) {
                    OpenableColumns.DISPLAY_NAME -> f.name
                    OpenableColumns.SIZE -> f.length()
                    else -> null
                }
            })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "app.nivert.keyboard.schowek"
        fun dir(ctx: Context) = File(ctx.cacheDir, "schowek")
        fun uri(f: File): Uri = Uri.parse("content://$AUTHORITY/${f.name}")
    }
}
