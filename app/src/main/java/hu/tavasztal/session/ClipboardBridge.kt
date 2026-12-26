package hu.tavasztal.session

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

/** Vágólap-szinkron. A címke jelzi, melyik munkamenetből jött a tartalom, így oda nem küldjük vissza. */
object ClipboardBridge {
    private const val LABEL = "TávAsztal:"
    private const val SENSITIVE = "android.content.extra.IS_SENSITIVE" // API 33-tól nevesített, korábban is érvényes kulcs
    /** A rendszer vágólapja 1 MB körül kivételt dob, és egy karakter két bájt. */
    private const val MAX_RECEIVED = 200_000
    private const val MAX_SENT = 1 shl 20
    private const val MAX_PIXELS = 20_000_000

    private fun manager(c: Context) = c.getSystemService(ClipboardManager::class.java)

    /** false, ha a szövegnek csak az eleje fért rá. */
    fun receive(c: Context, id: String, text: String): Boolean {
        if (text.isEmpty()) return true
        runCatching { manager(c).setPrimaryClip(ClipData.newPlainText(LABEL + id, text.take(MAX_RECEIVED))) }
        return text.length <= MAX_RECEIVED
    }

    /** Háttérszálon hívandó. */
    fun receive(c: Context, id: String, png: ByteArray) = runCatching {
        val dir = File(c.cacheDir, "vagolap").apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(2)?.forEach { it.delete() }
        val f = File(dir, "kep-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
        manager(c).setPrimaryClip(ClipData.newUri(c.contentResolver, LABEL + id, FileProvider.getUriForFile(c, c.packageName + ".fajlok", f)))
    }

    /** Új-e a telefon vágólapja a munkamenetnek? A leírás olvasása nem vált ki rendszerértesítést, a tartalomé igen. */
    fun stamp(c: Context, id: String): Long? {
        val d = manager(c).primaryClipDescription ?: return null
        if (d.label?.toString() == LABEL + id) return null
        // Jelszókezelő által bizalmasnak jelölt tartalom magától nem megy ki a telefonról.
        if (d.extras?.getBoolean(SENSITIVE) == true) return null
        return d.timestamp
    }

    /** Csak előtérből működik (Android 10-től). Képfeldolgozás miatt háttérszálon hívandó. */
    fun send(c: Context, s: RemoteSession) {
        val clip = manager(c).primaryClip ?: return
        if (clip.itemCount == 0) return
        val item = clip.getItemAt(0)
        val uri = item.uri
        if (uri != null && (clip.description.hasMimeType("image/*") || c.contentResolver.getType(uri)?.startsWith("image/") == true)) {
            val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val px = info.size.width.toLong() * info.size.height
                if (px > MAX_PIXELS) d.setTargetSampleSize(kotlin.math.ceil(kotlin.math.sqrt(px / MAX_PIXELS.toDouble())).toInt())
            }
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            s.clipboardImage(out.toByteArray())
            return
        }
        if (clip.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || clip.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)) {
            item.coerceToText(c)?.toString()?.takeIf { it.isNotEmpty() }?.let { s.clipboardText(it.take(MAX_SENT)) }
        }
    }

    fun text(c: Context): String? = manager(c).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
}
