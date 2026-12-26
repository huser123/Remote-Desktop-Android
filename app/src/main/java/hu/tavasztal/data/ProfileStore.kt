package hu.tavasztal.data

import hu.tavasztal.R
import hu.tavasztal.tr
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A mentett kapcsolatok egyetlen JSON-fájlban; jelszó soha nincs benne. */
class ProfileStore(private val file: File) {
    @Serializable
    data class Book(val version: Int = 1, val profiles: List<Profile> = emptyList())

    private val _profiles = MutableStateFlow(load())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    operator fun get(id: String?): Profile? = _profiles.value.firstOrNull { it.id == id }

    @Synchronized
    fun save(p: Profile) {
        val old = _profiles.value
        commit(if (old.any { it.id == p.id }) old.map { if (it.id == p.id) p else it } else old + p)
    }

    @Synchronized
    fun delete(id: String) = commit(
        _profiles.value.filterNot { it.id == id }.map { if (it.sshTunnelId == id) it.copy(sshTunnelId = null) else it },
    )

    /** Csak a rendezéshez kell, ezért tele tárhelyen sem akadályozhatja a kapcsolódást. */
    @Synchronized
    fun touch(id: String, now: Long = System.currentTimeMillis()) {
        get(id)?.let { runCatching { save(it.copy(lastUsed = now)) } }
    }

    /** A jelszókérdésnél megadott név, ha a felhasználó a jelszót is megjegyeztette. */
    @Synchronized
    fun rememberLogin(id: String, user: String, domain: String? = null) {
        val p = get(id) ?: return
        val q = p.copy(user = user, rdp = if (domain != null) p.rdp.copy(domain = domain) else p.rdp)
        if (q != p) runCatching { save(q) }
    }

    fun export(): String = encode(_profiles.value)

    /** A beolvasott kapcsolatok azonosító szerint felülírják a meglévőket; visszaadja a darabszámot. */
    @Synchronized
    fun import(text: String): Int {
        val incoming = clean(text)
        val ids = incoming.map { it.id }.toSet()
        commit(_profiles.value.filterNot { it.id in ids } + incoming)
        return incoming.size
    }

    private fun load(): List<Profile> {
        if (!file.exists()) return emptyList()
        return try {
            clean(file.readText())
        } catch (e: Exception) {
            // A sérült fájlt félretesszük, hogy a felhasználó adata ne vesszen el szó nélkül.
            file.copyTo(File(file.path + ".serult"), overwrite = true)
            emptyList()
        }
    }

    private fun commit(list: List<Profile>) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.outputStream().use { it.write(encode(list).toByteArray()); it.fd.sync() }
            if (!tmp.renameTo(file)) throw IOException()
        } catch (e: IOException) { throw IOException(tr(R.string.store_failed), e) }
        _profiles.value = list
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; coerceInputValues = true }
        fun encode(list: List<Profile>) = json.encodeToString(Book.serializer(), Book(profiles = list))
        fun decode(text: String) = json.decodeFromString(Book.serializer(), text).profiles

        /** Kézzel szerkesztett fájlban ismétlődő azonosító vagy lehetetlen érték is lehet; ezek a listát, illetve a kapcsolódást állítanák meg. */
        private fun clean(text: String) = decode(text).map { it.repaired() }.distinctBy { it.id }
    }
}
