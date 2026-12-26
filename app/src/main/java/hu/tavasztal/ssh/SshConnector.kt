package hu.tavasztal.ssh

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import hu.tavasztal.R
import hu.tavasztal.data.Profile
import hu.tavasztal.data.SecretStore
import hu.tavasztal.data.TrustStore
import hu.tavasztal.session.Prompter
import hu.tavasztal.tr
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64

/** SSH-munkamenet felépítése (SFTP-hez és port-továbbításhoz közös). */
class SshConnector(private val trust: TrustStore, private val secrets: SecretReader) {
    /** Teszthez cserélhető titokforrás. */
    interface SecretReader {
        fun get(id: String, kind: SecretStore.Kind): String?
        fun put(id: String, kind: SecretStore.Kind, value: String?)
        /** A kérdésnél megadott név, ha a jelszót is meg kell jegyezni. */
        fun user(id: String, name: String) = Unit
    }

    fun connect(p: Profile, prompter: Prompter, timeoutMs: Int = 15000): Session {
        var password = secrets.get(p.id, SecretStore.Kind.PASSWORD)
        var user = p.user
        var remember = false
        val key = if (p.ssh.useKey) secrets.get(p.id, SecretStore.Kind.SSH_KEY) else null
        if ((password == null && key == null) || user.isBlank()) {
            val l = prompter.credentials(tr(R.string.sign_in_to, p.title), user.isBlank(), user) ?: throw Cancelled()
            password = l.password; if (user.isBlank()) user = l.user; remember = l.remember
        }
        var keyLocked = false
        while (true) {
            val jsch = JSch()
            jsch.hostKeyRepository = TofuRepository(trust, prompter, p.address)
            if (key != null) {
                val phrase = secrets.get(p.id, SecretStore.Kind.SSH_PASSPHRASE)
                try {
                    jsch.addIdentity(p.id, key.toByteArray(), null, phrase?.toByteArray())
                } catch (e: JSchException) {
                    throw IOException(tr(R.string.ssh_key_bad, e.message))
                }
                keyLocked = jsch.identityRepository.identities.any { it.isEncrypted }
            }
            val s = jsch.getSession(user, p.host, p.port)
            s.setConfig("StrictHostKeyChecking", "yes")
            s.setConfig("PreferredAuthentications", if (key != null) "publickey,password,keyboard-interactive" else "password,keyboard-interactive")
            s.setServerAliveInterval(20000)
            s.setServerAliveCountMax(4)
            val pw = password
            if (pw != null) s.setPassword(pw)
            s.userInfo = Answers(pw)
            try {
                s.connect(timeoutMs)
                if (remember && pw != null) { secrets.put(p.id, SecretStore.Kind.PASSWORD, pw); secrets.user(p.id, user) }
                return s
            } catch (e: JSchException) {
                runCatching { s.disconnect() }
                val m = e.message.orEmpty()
                when {
                    m.contains("Auth fail") || m.contains("Auth cancel") || m.contains("Too many authentication") -> {
                        // Elutasított kulcs után is felajánljuk a jelszavas belépést.
                        val problem = when {
                            key == null || password != null -> null
                            keyLocked -> tr(R.string.ssh_key_locked)
                            else -> tr(R.string.ssh_key_refused)
                        }
                        val l = prompter.credentials(tr(R.string.sign_in_to, p.title), needUser = true, user = user, retry = true, problem = problem) ?: throw Cancelled()
                        user = l.user; password = l.password; remember = l.remember
                    }
                    m.contains("HostKey") || m.contains("host key", ignoreCase = true) -> throw IOException(tr(R.string.ssh_hostkey_declined))
                    m.contains("timeout") || m.contains("timed out") -> throw IOException(tr(R.string.ssh_timeout, p.address))
                    m.contains("UnknownHost") -> throw IOException(tr(R.string.probe_unknown_host, p.host))
                    m.contains("refused") -> throw IOException(tr(R.string.ssh_refused, p.address))
                    m.contains("Algorithm negotiation") -> throw IOException(tr(R.string.ssh_no_algorithm))
                    else -> throw IOException(tr(R.string.ssh_error, m))
                }
            }
        }
    }

    class Cancelled : IOException(tr(R.string.interrupted))

    /** A tárolt jelszót adja a keyboard-interactive kérdésekre is. */
    private class Answers(private val password: String?) : UserInfo, UIKeyboardInteractive {
        private var used = false
        override fun getPassphrase(): String? = null
        override fun getPassword() = password
        override fun promptPassword(message: String?) = password != null
        override fun promptPassphrase(message: String?) = false
        override fun promptYesNo(message: String?) = false
        override fun showMessage(message: String?) = Unit
        override fun promptKeyboardInteractive(dest: String?, name: String?, instr: String?, prompt: Array<out String>, echo: BooleanArray): Array<String>? {
            if (prompt.isEmpty()) return emptyArray()
            if (used || password == null || prompt.size != 1 || echo[0]) return null
            used = true
            return arrayOf(password)
        }
    }
}

/** Gépkulcs-ellenőrzés a közös [TrustStore]-ral. A cím mindig a profilban megadott cím. */
internal class TofuRepository(private val trust: TrustStore, private val prompter: Prompter, private val address: String) : HostKeyRepository {
    override fun check(host: String?, key: ByteArray): Int {
        val hk = HostKey(host ?: address, key)
        val fp = fingerprint(key)
        val entry = TrustStore.Entry(fp, keyType = hk.type, key = Base64.getEncoder().encodeToString(key))
        val ok = prompter.verify("ssh", tr(R.string.what_ssh_key), address, entry, listOf(tr(R.string.key_type, hk.type)))
        return if (ok) HostKeyRepository.OK else HostKeyRepository.CHANGED
    }

    /** A JSch ebből tudja, melyik kulcstípust kérje, így nem jelez hamis cserét, ha a gépnek több kulcsa van. */
    override fun getHostKey(): Array<HostKey> = stored()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = stored().filter { type == null || it.type == type }.toTypedArray()
    private fun stored(): Array<HostKey> {
        val e = trust.get("ssh", address)?.takeIf { it.key.isNotEmpty() } ?: return emptyArray()
        return arrayOf(HostKey(address, Base64.getDecoder().decode(e.key)))
    }

    override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
    override fun remove(host: String?, type: String?) = Unit
    override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
    override fun getKnownHostsRepositoryID() = "tavasztal"

    companion object {
        /** Az ssh-keygen -l alakja, hogy össze lehessen vetni. */
        fun fingerprint(key: ByteArray): String =
            "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(key))
    }
}

/** SSH-port-továbbítás: a megadott célgép egy helyi, csak a telefonról elérhető porton jelenik meg. */
class SshTunnel private constructor(private val session: Session, val localPort: Int) : AutoCloseable {
    val alive get() = session.isConnected
    override fun close() = session.disconnect()

    companion object {
        fun open(connector: SshConnector, via: Profile, host: String, port: Int, prompter: Prompter): SshTunnel {
            val s = connector.connect(via, prompter)
            try {
                return SshTunnel(s, s.setPortForwardingL("127.0.0.1", 0, host, port))
            } catch (e: JSchException) {
                s.disconnect()
                throw IOException(tr(R.string.tunnel_failed, e.message))
            }
        }
    }
}
