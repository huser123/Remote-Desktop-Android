package hu.tavasztal.files

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import hu.tavasztal.R
import hu.tavasztal.tr
import java.io.File
import java.io.IOException

/** Az RDP-meghajtóként is látszó mappa. Más alkalmazások a rendszer fájlkezelőjében, dokumentumforrásként érik el. */
object SharedFolder {
    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "Megosztott").apply { mkdirs() }

    fun displayName(resolver: ContentResolver, uri: Uri): String {
        val n = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return safeName(n ?: uri.lastPathSegment ?: tr(R.string.file_default))
    }

    fun size(resolver: ContentResolver, uri: Uri): Long = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else -1L }
    }.getOrNull() ?: -1L

    /** Idegen alkalmazástól jövő névből nem lehet útvonal, és a Windowsban tiltott jelek is kimaradnak. */
    fun safeName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val clean = base.map { if (it.code < 32 || it in "<>:\"|?*") '_' else it }.joinToString("").trim().trimEnd('.')
        return shorten(clean).ifBlank { tr(R.string.file_default) }.let { if (it == "." || it == "..") tr(R.string.file_default) else it }
    }

    /** Egy fájlnév legfeljebb 255 bájt; marad hely a sorszámnak és az ideiglenes végződésnek. A kiterjesztés megmarad. */
    private fun shorten(name: String): String {
        if (name.toByteArray().size <= MAX_NAME) return name
        val ext = name.substringAfterLast('.', "").takeIf { it.length in 1..12 }?.let { ".$it" }.orEmpty()
        var stem = name.dropLast(ext.length)
        while ((stem + ext).toByteArray().size > MAX_NAME) stem = stem.dropLast(if (stem.last().isLowSurrogate()) 2 else 1)
        return stem.trim() + ext
    }

    private const val MAX_NAME = 200

    /** "kép.png" → "kép (2).png", ha már van ilyen. */
    fun freeName(dir: File, name: String): File {
        var f = File(dir, name)
        val stem = name.substringBeforeLast('.', name)
        val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
        var i = 2
        while (f.exists()) f = File(dir, "$stem ($i)$ext").also { i++ }
        return f
    }

    fun import(context: Context, uri: Uri): File {
        val target = freeName(dir(context), displayName(context.contentResolver, uri))
        val part = File(target.path + ".resz")
        try {
            (context.contentResolver.openInputStream(uri) ?: throw IOException(tr(R.string.file_cannot_open))).use { i -> part.outputStream().use { i.copyTo(it, 1 shl 16) } }
            if (!part.renameTo(target)) throw IOException(tr(R.string.file_not_saved))
        } finally { part.delete() }
        return target
    }
}
