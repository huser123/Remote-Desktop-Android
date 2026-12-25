package hu.tavasztal.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Jelszavak és SSH-kulcsok AES-256-GCM-mel titkosítva. A kulcs az Android Keystore-ban van, onnan nem olvasható ki.
 * (Az EncryptedSharedPreferences elavult, ezért közvetlenül a Keystore-t használjuk.)
 */
class SecretStore(context: Context) {
    enum class Kind { PASSWORD, GATEWAY_PASSWORD, SSH_KEY, SSH_PASSPHRASE }

    private val prefs = context.getSharedPreferences("titkok", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private fun name(id: String, kind: Kind) = "$id/${kind.name}"

    @Synchronized
    fun put(id: String, kind: Kind, value: String?) {
        if (value.isNullOrEmpty()) {
            prefs.edit().remove(name(id, kind)).apply()
            return
        }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        // A név hitelesített kísérőadat: egy rejtjelezett érték nem másolható át másik kapcsolathoz.
        c.updateAAD(name(id, kind).toByteArray())
        val blob = c.iv + c.doFinal(value.toByteArray())
        prefs.edit().putString(name(id, kind), Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    @Synchronized
    fun get(id: String, kind: Kind): String? {
        val blob = prefs.getString(name(id, kind), null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, IV))
            c.updateAAD(name(id, kind).toByteArray())
            String(c.doFinal(blob, IV, blob.size - IV))
        } catch (_: java.security.GeneralSecurityException) {
            null // Elveszett vagy érvénytelenített kulcs: a program újra bekéri a jelszót.
        }
    }

    fun has(id: String, kind: Kind) = prefs.contains(name(id, kind))

    fun deleteAll(id: String) {
        val e = prefs.edit()
        Kind.entries.forEach { e.remove(name(id, it)) }
        e.apply()
    }

    private companion object {
        const val ALIAS = "tavasztal-titkok-v1"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
