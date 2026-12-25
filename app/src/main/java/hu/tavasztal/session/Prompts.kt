package hu.tavasztal.session

import hu.tavasztal.R
import hu.tavasztal.Texts
import hu.tavasztal.data.TrustStore
import hu.tavasztal.tr
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.CompletableFuture
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class TrustAnswer { ALWAYS, ONCE, REJECT }

sealed interface Prompt {
    data class Certificate(
        /** Mit azonosít, pl. "tanúsítvány" vagy "SSH-gépkulcs". */
        val what: String,
        val address: String,
        val fingerprint: String,
        val details: List<String>,
        /** Nem null, ha korábban más ujjlenyomatot fogadtunk el: ez támadás jele is lehet. */
        val previous: String?,
        val answer: CompletableFuture<TrustAnswer?>,
    ) : Prompt

    data class Credentials(
        val title: String,
        val needUser: Boolean,
        val user: String,
        val domain: String?,
        val retry: Boolean,
        /** Az előző próba hibája, ha nem egyszerűen rossz név vagy jelszó volt. */
        val problem: String?,
        val answer: CompletableFuture<Login?>,
    ) : Prompt

    data class Confirm(val title: String, val text: String, val yes: String, val answer: CompletableFuture<Boolean?>) : Prompt
}

data class Login(val user: String, val password: String, val domain: String = "", val remember: Boolean = false) {
    override fun toString() = "Login(user=$user)" // a jelszó naplóba se kerüljön
}

/** A hálózati szálak itt várnak a felhasználó válaszára; a munkamenet bontása minden várakozást feloszt. */
class Prompter(private val trust: TrustStore) {
    private val _current = MutableStateFlow<Prompt?>(null)
    val current: StateFlow<Prompt?> = _current
    private val oneAtATime = ReentrantLock()
    @Volatile private var closed = false
    @Volatile private var pending: CompletableFuture<*>? = null
    private val onceTrusted = mutableSetOf<String>()

    private fun <T> ask(build: (CompletableFuture<T?>) -> Prompt): T? = oneAtATime.withLock {
        if (closed) return null
        val f = CompletableFuture<T?>()
        pending = f
        if (closed) return null
        _current.value = build(f)
        try { f.get() } catch (_: Exception) { null } finally { _current.value = null; pending = null }
    }

    fun reopen() { closed = false }

    fun close() {
        closed = true
        pending?.complete(null)
    }

    fun credentials(title: String, needUser: Boolean, user: String, domain: String? = null, retry: Boolean = false, problem: String? = null): Login? =
        ask { Prompt.Credentials(title, needUser, user, domain, retry, problem, it) }

    fun confirm(title: String, text: String, yes: String): Boolean = ask { Prompt.Confirm(title, text, yes, it) } ?: false

    /** true, ha az ujjlenyomat megbízható (korábbról, vagy a felhasználó most elfogadta). */
    fun verify(kind: String, what: String, address: String, entry: TrustStore.Entry, details: List<String>): Boolean {
        val once = "$kind|$address|${entry.fingerprint}"
        if (once in onceTrusted) return true
        val previous = when (trust.check(kind, address, entry.fingerprint)) {
            TrustStore.Verdict.TRUSTED -> return true
            TrustStore.Verdict.UNKNOWN -> null
            TrustStore.Verdict.CHANGED -> trust.get(kind, address)?.fingerprint
        }
        return when (ask { Prompt.Certificate(what, address, entry.fingerprint, details, previous, it) }) {
            TrustAnswer.ALWAYS -> { trust.trust(kind, address, entry.copy(since = System.currentTimeMillis())); true }
            TrustAnswer.ONCE -> { onceTrusted += once; true }
            else -> false
        }
    }

    companion object {
        fun validity(from: Long, until: Long): String {
            val f = DateFormat.getDateInstance(DateFormat.MEDIUM, Texts.locale)
            val expired = System.currentTimeMillis() > until
            val span = tr(R.string.validity, f.format(Date(from)), f.format(Date(until)))
            return if (expired) tr(R.string.validity_expired, span) else span
        }
    }
}
