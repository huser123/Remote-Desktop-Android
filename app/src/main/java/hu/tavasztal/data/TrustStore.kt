package hu.tavasztal.data

import hu.tavasztal.R
import hu.tavasztal.tr
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Az elfogadott tanúsítványok és SSH-gépkulcsok ("első használatkor megbízunk benne").
 * A kulcs a protokoll és a felhasználó által megadott cím, így alagúton át is ugyanaz marad.
 */
class TrustStore(private val file: File) {
    @Serializable
    data class Entry(val fingerprint: String, val subject: String = "", val since: Long = 0, val keyType: String = "", val key: String = "")

    enum class Verdict { TRUSTED, UNKNOWN, CHANGED }

    private val ser = MapSerializer(String.serializer(), Entry.serializer())
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val map: MutableMap<String, Entry> =
        runCatching { json.decodeFromString(ser, file.readText()).toMutableMap() }.getOrElse { mutableMapOf() }

    @Synchronized
    fun get(kind: String, address: String): Entry? = map["$kind|$address"]

    @Synchronized
    fun check(kind: String, address: String, fingerprint: String): Verdict {
        val e = map["$kind|$address"] ?: return Verdict.UNKNOWN
        return if (e.fingerprint.equals(fingerprint, ignoreCase = true)) Verdict.TRUSTED else Verdict.CHANGED
    }

    @Synchronized
    fun trust(kind: String, address: String, entry: Entry) {
        map["$kind|$address"] = entry
        // Tele tárhelyen a döntés csak eddig a futásig él, de a kapcsolódást (és a hívó natív szálat) nem szakíthatja meg.
        runCatching { save() }
    }

    @Synchronized
    fun forget(key: String) {
        map.remove(key)
        save()
    }

    @Synchronized
    fun all(): Map<String, Entry> = map.toSortedMap()

    private fun save() {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(ser, map))
        if (!tmp.renameTo(file)) throw java.io.IOException(tr(R.string.trust_store_failed))
    }
}

/** 32 bájt → "AB:CD:…" */
fun ByteArray.toFingerprint(): String = joinToString(":") { "%02X".format(it) }

fun fingerprintBytes(s: String): ByteArray? =
    s.split(':').map { it.toIntOrNull(16)?.takeIf { v -> v in 0..255 }?.toByte() ?: return null }.toByteArray()
