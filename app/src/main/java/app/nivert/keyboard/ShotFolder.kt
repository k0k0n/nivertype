package app.nivert.keyboard

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/**
 * Folder ze zrzutami, wskazany przez użytkownika systemowym oknem. Tylko odczyt. Gdy to folder
 * wyżej (np. „DCIM”), zagląda też do podfolderu ze zrzutami. Wołać poza głównym wątkiem.
 */
class ShotFolder(private val resolver: ContentResolver, val tree: Uri) {
    private var dirs: List<String> = emptyList()
    private var stamp = 0L

    /** Nazwa mówi, że to zrzuty: wtedy pusty folder jest w porządku. */
    val sure get() = dirs.any(Shots::isFolder)

    fun uri(s: Shot): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, s.id)

    /** Pliki w folderze. Null: nic się nie zmieniło od ostatniego razu (z [force] czyta zawsze). */
    fun read(force: Boolean): List<Shot>? {
        val now = dirs.sumOf(::changed)
        if (!force && dirs.isNotEmpty() && now != 0L && now == stamp) return null
        val root = DocumentsContract.getTreeDocumentId(tree)
        // Czas sprzed czytania plików: zrzut zapisany w trakcie złapiemy następnym razem.
        val rootTime = changed(root)
        val all = list(root)
        val inside = all.filter { it.mime == Document.MIME_TYPE_DIR && Shots.isFolder(it.name) }
        dirs = listOf(root) + inside.map { it.id }
        stamp = rootTime + inside.sumOf { changed(it.id) }
        return all + inside.flatMap { list(it.id) }
    }

    private fun changed(id: String): Long =
        resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, id), arrayOf(Document.COLUMN_LAST_MODIFIED), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L

    private fun list(folder: String): List<Shot> {
        val out = ArrayList<Shot>()
        val cols = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE,
        )
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder), cols, null, null, null)?.use {
            while (it.moveToNext()) {
                out += Shot(it.getString(0) ?: continue, it.getString(1) ?: "", it.getString(2), it.getLong(3), it.getLong(4))
            }
        }
        return out
    }
}
