package hu.tavasztal.vnc

import android.graphics.Bitmap
import android.graphics.Rect
import hu.tavasztal.data.Profile
import hu.tavasztal.data.Quality
import hu.tavasztal.data.ResolutionMode
import hu.tavasztal.data.SecretStore.Kind
import hu.tavasztal.data.TrustStore
import hu.tavasztal.data.fingerprintBytes
import hu.tavasztal.data.toFingerprint
import hu.tavasztal.input.MouseButton
import hu.tavasztal.input.RemoteKey
import hu.tavasztal.session.CursorShape
import hu.tavasztal.session.DisplaySize
import hu.tavasztal.session.Prompter
import hu.tavasztal.session.RemoteSession
import hu.tavasztal.session.SessionEvent
import hu.tavasztal.session.SessionServices
import hu.tavasztal.session.SessionState
import hu.tavasztal.ssh.SshConnector
import hu.tavasztal.ssh.SshTunnel
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

class VncSession(profile: Profile, services: SessionServices) : RemoteSession(profile, services), VncCallbacks {
    private val lock = Any()
    private var handle = 0L // a natív példány; létrehozás és felszabadítás csak a hálózati szálon, a lock alatt
    private var input: InputQueue? = null
    /** A több részből álló üzeneteket a hálózati szál küldi. */
    private val jobs = ConcurrentLinkedQueue<(Long) -> Unit>()
    @Volatile private var stopping = false
    @Volatile private var size = DisplaySize(1280, 720, 100)
    private var tunnel: SshTunnel? = null
    private var unencryptedOk = profile.vnc.allowUnencrypted
    private var password: String? = null
    private var user: String = profile.user
    private var askAgain = false
    private var declined = false
    private var resizable = false

    private sealed interface Outcome {
        data object Retry : Outcome
        data class Dropped(val text: String) : Outcome
        data class Failed(val text: String?) : Outcome
    }

    override fun start(size: DisplaySize) {
        if (active) return
        this.size = size
        stopping = false
        prompter.reopen()
        stateFlow.value = SessionState.Connecting("Kapcsolódás: ${profile.address}")
        Thread({ run() }, "vnc-halozat").start()
    }

    private fun run() {
        var attempt = 0
        var everConnected = false
        var message: String?
        while (true) {
            val r = try { once { attempt = 0; everConnected = true } } catch (_: SshConnector.Cancelled) { Outcome.Failed(null) } catch (e: IOException) {
                if (everConnected) Outcome.Dropped(e.message.orEmpty()) else Outcome.Failed(e.message)
            }
            message = when (r) { Outcome.Retry -> null; is Outcome.Dropped -> r.text; is Outcome.Failed -> r.text }
            if (stopping) break
            if (r == Outcome.Retry) continue
            // Csak a már felépült, hálózati okból megszakadt kapcsolatot építjük újra.
            if (!everConnected || !profile.autoReconnect || attempt >= MAX_ATTEMPTS || r is Outcome.Failed && r.text == null) break
            attempt++
            stateFlow.value = SessionState.Reconnecting(attempt)
            val until = System.currentTimeMillis() + minOf(1000L shl (attempt - 1).coerceAtMost(4), 15000L)
            while (!stopping && System.currentTimeMillis() < until) Thread.sleep(100)
            if (stopping) break
        }
        tunnel?.close(); tunnel = null
        stateFlow.value = SessionState.Ended(if (stopping) null else message)
    }

    private fun once(connected: () -> Unit): Outcome {
        declined = false
        if (profile.sshTunnelId != null && tunnel?.alive != true) {
            tunnel?.close()
            val via = services.profiles[profile.sshTunnelId] ?: return Outcome.Failed("Az alagúthoz beállított SSH-kapcsolat már nem létezik.")
            if (state.value is SessionState.Connecting) stateFlow.value = SessionState.Connecting("SSH-alagút: ${via.title}")
            tunnel = SshTunnel.open(services.ssh, via, profile.host, profile.port, prompter)
        }
        val h = VncNative.nativeCreate(this, if (profile.display.colorDepth == 16) 16 else 32)
        if (h == 0L) return Outcome.Failed("A VNC-könyvtár nem indult el.")
        synchronized(lock) { handle = h }
        try {
            if (stopping) return Outcome.Failed(null)
            val (host, port) = tunnel?.let { "127.0.0.1" to it.localPort } ?: (profile.host to profile.port)
            val known = services.trust.get("vnc", profile.address)?.let { fingerprintBytes(it.fingerprint) }
            val (enc, compress, quality) = tuning(profile.quality)
            VncNative.nativeConfigure(h, host.toByteArray(), port, enc.toByteArray(), compress, quality, true, known, 15)
            when (VncNative.nativeConnect(h)) {
                VncNative.OK -> Unit
                VncNative.CANCELLED -> return Outcome.Failed(if (declined) "A titkosítatlan kapcsolatot nem engedélyezted." else null)
                VncNative.CERT_REJECTED -> return Outcome.Failed("A tanúsítványt nem fogadtad el, a kapcsolat megszakítva.")
                VncNative.NETWORK -> return Outcome.Dropped("A gép nem érhető el: ${profile.address}. Fut rajta a VNC-kiszolgáló?")
                else -> {
                    val log = String(VncNative.nativeLastLog(h))
                    if (isAuthFailure(log)) { askAgain = true; return Outcome.Retry }
                    return Outcome.Dropped("A VNC-kapcsolat nem jött létre: $log")
                }
            }
            val sec = VncNative.nativeInfo(h)
            if (!encrypted(sec) && !confirmUnencrypted()) return Outcome.Failed("A titkosítatlan kapcsolatot nem engedélyezted.")
            askAgain = false
            connected()
            services.profiles.touch(profile.id)
            describe(sec, String(VncNative.nativeDesktopName(h)))
            input = InputQueue { e ->
                when (e) {
                    is InputQueue.Event.Pointer -> VncNative.nativePointer(h, e.x, e.y, e.buttons)
                    is InputQueue.Event.Key -> VncNative.nativeKey(h, e.keysym, e.down)
                }
            }.also { it.start() }
            stateFlow.value = SessionState.Connected
            while (!stopping) {
                while (true) (jobs.poll() ?: break)(h)
                if (!VncNative.nativePoll(h, 100)) break
            }
            return Outcome.Dropped("A VNC-kapcsolat megszakadt.")
        } finally {
            input?.close(); input = null
            jobs.clear()
            resizable = false
            synchronized(lock) { handle = 0L }
            VncNative.nativeDestroy(h)
        }
    }

    private fun describe(sec: IntArray, name: String) {
        infoFlow.value = listOf(
            "Protokoll" to "VNC (RFB)",
            "Gép" to name,
            "Védelem" to security(sec) + if (tunnel != null) " + SSH-alagút" else "",
            "Vágólap" to if (sec[3] != 0) "Unicode" else "csak nyugat-európai betűk (a kiszolgáló régi változata)",
            "Felbontás" to (frameFlow.value?.let { "${it.width} × ${it.height}" } ?: ""),
        )
    }

    private fun encrypted(sec: IntArray) = sec[2] != 0 || tunnel != null

    /** Egyszer kérdez rá; az igen a profilban is megmarad. */
    private fun confirmUnencrypted(): Boolean {
        if (unencryptedOk) return true
        unencryptedOk = prompter.confirm(
            "Titkosítatlan kapcsolat",
            "Ez a VNC-kiszolgáló nem kínál titkosítást: a képet és a leütött billentyűket a hálózaton bárki lehallgathatja. " +
                "Saját otthoni hálózaton vagy VPN-en (például Tailscale, WireGuard) át ez vállalható, nyilvános Wi-Fi-n nem. " +
                "Biztonságos megoldás: állíts be SSH-alagutat a kapcsolatnál.",
            "Megbízom a hálózatban",
        )
        if (unencryptedOk) services.profiles[profile.id]?.let { services.profiles.save(it.copy(vnc = it.vnc.copy(allowUnencrypted = true))) }
        else declined = true
        return unencryptedOk
    }

    override fun stop() {
        stopping = true
        prompter.close()
        synchronized(lock) { if (handle != 0L) VncNative.nativeStop(handle) }
    }

    // ---- VncCallbacks (hálózati szál) ----
    override fun onSize(width: Int, height: Int) {
        val cfg = if (profile.display.colorDepth == 16) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        frameFlow.value = Bitmap.createBitmap(width, height, cfg).apply { setHasAlpha(false) }
        infoFlow.value = infoFlow.value.map { if (it.first == "Felbontás") it.first to "$width × $height" else it }
    }

    override fun onUpdate(x: Int, y: Int, width: Int, height: Int) {
        val b = frameFlow.value ?: return
        VncNative.nativeCopy(handle, b, x, y, width, height)
        onFrame?.invoke()
    }

    override fun onCursor(argb: IntArray?, width: Int, height: Int, hotX: Int, hotY: Int) {
        cursorFlow.value = if (argb == null || argb.all { it == 0 }) CursorShape(null, 0, 0)
        else CursorShape(Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888), hotX, hotY)
    }

    override fun onClipboard(data: ByteArray, utf8: Boolean) {
        if (!profile.clipboard) return
        val s = String(data, if (utf8) Charsets.UTF_8 else Charsets.ISO_8859_1).trimEnd('\u0000')
        if (s.isNotEmpty()) eventFlow.tryEmit(SessionEvent.ClipboardText(s))
    }

    override fun onBell() { eventFlow.tryEmit(SessionEvent.Bell) }

    override fun onCertificate(subject: ByteArray, from: Long, until: Long, sha256: ByteArray): Boolean = prompter.verify(
        "vnc", "tanúsítvány", profile.address, TrustStore.Entry(sha256.toFingerprint(), String(subject)),
        listOfNotNull(String(subject).ifBlank { null }?.let { "Név: $it" }, Prompter.validity(from * 1000, until * 1000)),
    )

    override fun onCredentials(needUser: Boolean): Array<ByteArray>? {
        if (!encrypted(VncNative.nativeInfo(handle)) && !confirmUnencrypted()) return null
        if (!askAgain && password == null) password = services.secrets.get(profile.id, Kind.PASSWORD)
        val saved = password
        if (askAgain || saved == null || needUser && user.isBlank()) {
            val a = prompter.credentials("Belépés: ${profile.title}", needUser, user, retry = askAgain) ?: return null
            askAgain = false
            password = a.password
            if (needUser) user = a.user
            if (a.remember) services.secrets.put(profile.id, Kind.PASSWORD, a.password)
        }
        return arrayOf(user.toByteArray(), password.orEmpty().toByteArray())
    }

    override fun onScreens(xywh: IntArray) {
        val list = xywh.toList().chunked(4).filter { it[2] > 0 && it[3] > 0 }.map { (x, y, w, h) -> Rect(x, y, x + w, y + h) }
        monitorFlow.value = if (list.size > 1) list else emptyList()
        if (!resizable) {
            resizable = true
            requestSize() // a kiszolgáló most jelezte, hogy tud méretet váltani
        }
    }

    // ---- bemenet ----
    private fun put(e: InputQueue.Event) { if (!profile.vnc.viewOnly) input?.add(e) }

    override fun pointer(x: Int, y: Int, buttons: Int) = put(InputQueue.Event.Pointer(x, y, mask(buttons)))

    /** A VNC-ben a görgő a 4–7. gomb, kattanásonként egy lenyomás. */
    private var wheelX = 0
    private var wheelY = 0
    override fun wheel(x: Int, y: Int, dx: Int, dy: Int) {
        wheelX += dx; wheelY += dy
        fun click(bit: Int) { put(InputQueue.Event.Pointer(x, y, bit)); put(InputQueue.Event.Pointer(x, y, 0)) }
        while (wheelY >= NOTCH) { click(8); wheelY -= NOTCH }
        while (wheelY <= -NOTCH) { click(16); wheelY += NOTCH }
        while (wheelX <= -NOTCH) { click(32); wheelX += NOTCH }
        while (wheelX >= NOTCH) { click(64); wheelX -= NOTCH }
    }

    override fun key(key: RemoteKey, down: Boolean) = put(InputQueue.Event.Key(key.keysym, down))

    override fun text(text: String) {
        text.codePoints().forEach { cp ->
            val k = RemoteKey.keysymFor(cp)
            put(InputQueue.Event.Key(k, true)); put(InputQueue.Event.Key(k, false))
        }
    }

    override fun clipboardText(text: String) {
        if (!profile.clipboard || profile.vnc.viewOnly) return
        jobs += { h -> VncNative.nativeClipboard(h, text.toByteArray(), text.toByteArray(Charsets.ISO_8859_1)) }
    }

    override fun resize(size: DisplaySize) {
        this.size = size
        requestSize()
    }

    private fun requestSize() {
        // Több képernyős asztalt nem írunk felül egyetlen képernyőre.
        if (!resizable || !profile.vnc.remoteResize || profile.vnc.viewOnly || profile.display.mode != ResolutionMode.DYNAMIC || monitorFlow.value.size > 1) return
        val s = size
        jobs += { h -> VncNative.nativeResize(h, s.width, s.height) }
    }

    companion object {
        private const val MAX_ATTEMPTS = 10
        private const val NOTCH = 120

        internal fun mask(b: Int) = (if (b and MouseButton.LEFT != 0) 1 else 0) or (if (b and MouseButton.MIDDLE != 0) 2 else 0) or (if (b and MouseButton.RIGHT != 0) 4 else 0)

        /** kódolások, tömörítés, JPEG-minőség (-1: veszteségmentes) */
        internal fun tuning(q: Quality): Triple<String, Int, Int> = when (q) {
            Quality.BEST -> Triple("tight zrle copyrect hextile zlib raw", 1, -1)
            Quality.BALANCED -> Triple("tight zrle copyrect hextile zlib raw", 2, 7)
            Quality.SPEED -> Triple("tight zrle copyrect hextile zlib raw", 7, 3)
        }

        internal fun isAuthFailure(log: String) = log.contains("authentication fail", true) || log.contains("auth", true) && log.contains("fail", true) ||
            log.contains("password", true) || log.contains("too many", true)

        internal fun security(sec: IntArray): String = when {
            sec[2] != 0 -> when (sec[1]) { 257, 258, 259 -> "TLS, a gép azonosítása nélkül"; 260, 261, 262 -> "TLS, ellenőrzött tanúsítvánnyal"; else -> "TLS" }
            else -> "nincs titkosítás"
        }
    }
}
