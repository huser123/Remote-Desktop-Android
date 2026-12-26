package hu.tavasztal.files

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import hu.tavasztal.R
import hu.tavasztal.tr
import java.io.File
import java.io.FileNotFoundException

/** A megosztott mappa a telefon Fájlok alkalmazásában (tárhely-engedély nélkül). */
class SharedFolderProvider : DocumentsProvider() {
    private val base: File get() = SharedFolder.dir(context!!).canonicalFile

    override fun onCreate() = true

    private fun file(id: String): File {
        val f = File(base, id.removePrefix(ROOT).trimStart('/')).canonicalFile
        // Az azonosító kívülről jön: a mappán kívülre mutató utat elutasítjuk.
        if (f != base && !f.path.startsWith(base.path + File.separator)) throw FileNotFoundException(id)
        return f
    }

    private fun id(f: File) = ROOT + f.canonicalPath.removePrefix(base.path)

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: ROOT_COLUMNS).apply {
        newRow().add(Root.COLUMN_ROOT_ID, ROOT).add(Root.COLUMN_DOCUMENT_ID, ROOT)
            .add(Root.COLUMN_TITLE, context!!.getString(R.string.app_name))
            .add(Root.COLUMN_SUMMARY, tr(R.string.shared_folder))
            .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD)
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_AVAILABLE_BYTES, base.usableSpace)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        file(documentId).path.startsWith(file(parentDocumentId).path + File.separator)

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: DOC_COLUMNS).also { add(it, file(documentId).also { f -> if (!f.exists()) throw FileNotFoundException(documentId) }) }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(projection ?: DOC_COLUMNS).also { c ->
            file(parentDocumentId).listFiles()?.forEach { add(c, it) }
            c.setNotificationUri(context!!.contentResolver, DocumentsContract.buildChildDocumentsUri(authority(context!!.packageName), parentDocumentId))
        }

    private fun add(c: MatrixCursor, f: File) {
        val dir = f.isDirectory
        val flags = when {
            f == base -> Document.FLAG_DIR_SUPPORTS_CREATE
            dir -> Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
            else -> Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        }
        c.newRow().add(Document.COLUMN_DOCUMENT_ID, id(f))
            .add(Document.COLUMN_DISPLAY_NAME, if (f == base) tr(R.string.shared_folder) else f.name)
            .add(Document.COLUMN_SIZE, if (dir) null else f.length())
            .add(Document.COLUMN_MIME_TYPE, mime(f))
            .add(Document.COLUMN_LAST_MODIFIED, f.lastModified())
            .add(Document.COLUMN_FLAGS, flags)
    }

    override fun getDocumentType(documentId: String) = mime(file(documentId))

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val f = SharedFolder.freeName(file(parentDocumentId), SharedFolder.safeName(displayName))
        val ok = if (mimeType == Document.MIME_TYPE_DIR) f.mkdir() else f.createNewFile()
        if (!ok) throw FileNotFoundException(tr(R.string.doc_cannot_create, displayName))
        changed(parentDocumentId)
        return id(f)
    }

    override fun deleteDocument(documentId: String) {
        val f = file(documentId)
        if (f == base || !f.deleteRecursively()) throw FileNotFoundException(tr(R.string.doc_cannot_delete))
        changed(id(f.parentFile!!))
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val f = file(documentId)
        val to = SharedFolder.freeName(f.parentFile!!, SharedFolder.safeName(displayName))
        if (f == base || !f.renameTo(to)) throw FileNotFoundException(tr(R.string.doc_cannot_rename))
        changed(id(to.parentFile!!))
        return id(to)
    }

    private fun changed(parent: String) =
        context!!.contentResolver.notifyChange(DocumentsContract.buildChildDocumentsUri(authority(context!!.packageName), parent), null)

    companion object {
        private const val ROOT = "megosztott"
        fun authority(pkg: String) = "$pkg.megosztott"
        private val ROOT_COLUMNS = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_AVAILABLE_BYTES)
        private val DOC_COLUMNS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS)

        fun mime(f: File): String = if (f.isDirectory) Document.MIME_TYPE_DIR
        else MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"
    }
}
