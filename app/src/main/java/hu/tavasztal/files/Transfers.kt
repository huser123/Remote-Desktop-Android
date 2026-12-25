package hu.tavasztal.files

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import hu.tavasztal.R
import hu.tavasztal.ssh.RemoteFile
import hu.tavasztal.ssh.SftpClient
import hu.tavasztal.tr
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Letöltési célok. A fájl csak teljes átvitel után jelenik meg a végleges nevén. */
sealed interface SaveTarget {
    /** @param dir a célhoz képesti almappa, perjelekkel; üres is lehet */
    fun write(context: Context, dir: String, name: String, block: (OutputStream) -> Unit)

    /** Az RDP-meghajtóként is látszó mappa. */
    data object Shared : SaveTarget {
        override fun write(context: Context, dir: String, name: String, block: (OutputStream) -> Unit) {
            val parent = File(SharedFolder.dir(context), dir).apply { mkdirs() }
            val target = SharedFolder.freeName(parent, SharedFolder.safeName(name))
            val part = File(target.path + ".resz")
            try {
                part.outputStream().buffered(1 shl 16).use(block)
                if (!part.renameTo(target)) throw IOException(tr(R.string.file_not_saved))
            } finally { part.delete() }
        }
    }

    /** A telefon Letöltések mappája; Android 10-től ehhez nem kell engedély. */
    data object Downloads : SaveTarget {
        override fun write(context: Context, dir: String, name: String, block: (OutputStream) -> Unit) {
            val r = context.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, SharedFolder.safeName(name))
                put(MediaStore.Downloads.RELATIVE_PATH, listOf(Environment.DIRECTORY_DOWNLOADS, "TavAsztal", dir).filter { it.isNotEmpty() }.joinToString("/"))
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw IOException(tr(R.string.downloads_unwritable))
            try {
                (r.openOutputStream(uri) ?: throw IOException(tr(R.string.file_unwritable))).buffered(1 shl 16).use(block)
                r.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                r.delete(uri, null, null)
                throw e
            }
        }
    }
}

/** Mappát bejárva a letöltendő fájlok és a célbeli almappájuk. Szimbolikus linkelt mappába nem lép (végtelen kör). */
fun SftpClient.walk(f: RemoteFile, dir: String = ""): List<Pair<RemoteFile, String>> = when {
    !f.isDir -> listOf(f to dir)
    f.isLink && dir.isNotEmpty() -> emptyList()
    else -> {
        val sub = if (dir.isEmpty()) SharedFolder.safeName(f.name) else dir + "/" + SharedFolder.safeName(f.name)
        list(f.path).flatMap { walk(it, sub) }
    }
}
