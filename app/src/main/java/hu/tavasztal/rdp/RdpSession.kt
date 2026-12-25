package hu.tavasztal.rdp

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Environment
import android.system.Os
import android.util.Log
import com.freerdp.freerdpcore.services.LibFreeRDP
import hu.tavasztal.R
import hu.tavasztal.data.DriveMode
import hu.tavasztal.data.Profile
import hu.tavasztal.data.SecretStore.Kind
import hu.tavasztal.data.TrustStore
import hu.tavasztal.data.toFingerprint
import hu.tavasztal.files.SharedFolder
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
import hu.tavasztal.tr
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.Executors

class RdpSession(profile: Profile, services: SessionServices) : RemoteSession(profile, services), LibFreeRDP.Listener {
    private val control = Executors.newSingleThreadExecutor { Thread(it, "rdp-vezerles") }
    private val lock = Any()
    private var inst = 0L // csak a lock alatt; 0 = nincs élő példány
    @Volatile private var stopping = false
    private var wasConnected = false
    private var size = DisplaySize(1280, 720, 100)
    private var login: RdpArgs.Login? = null
    private var gatewayPassword: String? = null
    private var tunnel: SshTunnel? = null
    private var printWatcher: PrintWatcher? = null
    private var lastX = -1
    private var lastY = -1
    private var lastButtons = 0

    private inline fun <T> live(default: T, block: (Long) -> T): T = synchronized(lock) { if (inst != 0L) block(inst) else default }

    override fun start(size: DisplaySize) {
        if (active) return
        this.size = size
        stopping = false
        wasConnected = false
        declined = null
        reconnects = 0
        prompter.reopen()
        stateFlow.value = SessionState.Connecting(tr(R.string.connecting_to, profile.address))
        control.execute {
            try { launch(retry = false) } catch (e: SshConnector.Cancelled) { finish(null) } catch (e: IOException) { finish(e.message) }
        }
    }

    private fun launch(retry: Boolean) {
        val l = credentials(retry) ?: return finish(null)
        login = l
        val via = services.profiles[profile.sshTunnelId]
        if (profile.sshTunnelId != null && tunnel?.alive != true) {
            if (via == null) return finish(tr(R.string.tunnel_missing))
            stateFlow.value = SessionState.Connecting(tr(R.string.tunnel_to, via.title))
            tunnel = SshTunnel.open(services.ssh, via, profile.host, profile.port, prompter)
            stateFlow.value = SessionState.Connecting(tr(R.string.connecting_to, profile.address))
        }
        if (stopping) return finish(null)

        val ctx = services.context
        val printDir = File(ctx.cacheDir, "nyomtatas").apply { mkdirs() }
        Os.setenv("TAVASZTAL_PRINT_DIR", printDir.path, true)
        Os.setenv("TAVASZTAL_HWDEC", if (profile.rdp.hardwareDecode) "1" else "0", true)
        if (profile.rdp.printer && printWatcher == null) {
            printWatcher = PrintWatcher(printDir) { eventFlow.tryEmit(SessionEvent.PrintJob(it)) }.also { it.startWatching() }
        }

        val id = LibFreeRDP.create(ctx, this)
        if (id == 0L) return finish(tr(R.string.rdp_lib_failed))
        gatewayPassword = services.secrets.get(profile.id, Kind.GATEWAY_PASSWORD)
        val args = RdpArgs.build(
            profile, l, size, clientName(), drivePath(), gatewayPassword,
            endpoint = tunnel?.let { "127.0.0.1" to it.localPort } ?: (profile.host to profile.port),
            h264Available = LibFreeRDP.hasH264(),
        )
        if (!LibFreeRDP.parse(id, args.toTypedArray())) {
            LibFreeRDP.free(id)
            return finish(tr(R.string.rdp_bad_settings))
        }
        val n = profile.display.monitors.coerceIn(1, 4)
        if (n > 1 && !RdpExt.setMonitors(id, n, size.width, size.height)) Log.w(TAG, "A több monitor beállítása nem sikerült")
        synchronized(lock) { inst = id; lastButtons = 0; lastX = -1; lastY = -1 }
        if (stopping || !LibFreeRDP.connect(id)) {
            release()
            finish(if (stopping) null else tr(R.string.rdp_cannot_start))
        }
    }

    private fun credentials(retry: Boolean): RdpArgs.Login? {
        val (user, domain) = RdpArgs.splitUser(profile.user, profile.rdp.domain)
        val saved = services.secrets.get(profile.id, Kind.PASSWORD)
        if (!retry && saved != null && user.isNotEmpty()) return RdpArgs.Login(user, saved, domain)
        val prev = login
        val a = prompter.credentials(tr(R.string.sign_in_to, profile.title), true, prev?.user ?: user, prev?.domain ?: domain, retry) ?: return null
        if (a.remember) services.secrets.put(profile.id, Kind.PASSWORD, a.password)
        val (u, d) = RdpArgs.splitUser(a.user, a.domain)
        return RdpArgs.Login(u, a.password, d)
    }

    /** RDP-ben a gépnév legfeljebb 15 betű; a felhasználó saját készülékneve helyett a típust adjuk. */
    private fun clientName() = Build.MODEL.filter { it.isLetterOrDigit() && it.code < 128 }.take(15).ifEmpty { "Android" }

    private fun drivePath(): String? = when (profile.rdp.drive) {
        DriveMode.NONE -> null
        DriveMode.APP_FOLDER -> SharedFolder.dir(services.context).path
        DriveMode.ALL_STORAGE ->
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager() || Build.VERSION.SDK_INT < 30) Environment.getExternalStorageDirectory().path
            else SharedFolder.dir(services.context).path.also { eventFlow.tryEmit(SessionEvent.Message(tr(R.string.storage_denied))) }
    }

    override fun stop() {
        stopping = true
        prompter.close()
        live(false) { LibFreeRDP.disconnect(it) }
    }

    /** A példány felszabadítása; a lock miatt közben nem futhat rajta küldés. */
    private fun release() {
        val id = synchronized(lock) { inst.also { inst = 0L } }
        if (id != 0L) LibFreeRDP.free(id)
    }

    private fun finish(message: String?) {
        tunnel?.close(); tunnel = null
        printWatcher?.stopWatching(); printWatcher = null
        stateFlow.value = SessionState.Ended(if (stopping) null else message)
    }

    // ---- LibFreeRDP.Listener: a FreeRDP saját szálán ----
    override fun onConnected() {
        wasConnected = true
        services.profiles.touch(profile.id)
        describe()
        stateFlow.value = SessionState.Connected
    }

    private fun describe() {
        val (sec, codec, res) = (live("") { RdpExt.describe(it) }.split('|') + listOf("", "", "")).take(3)
        infoFlow.value = listOf(
            tr(R.string.info_protocol) to "RDP (FreeRDP ${LibFreeRDP.version()})",
            tr(R.string.info_protection) to when (sec) { "NLA", "NLA-EX" -> "NLA + TLS"; "TLS" -> "TLS"; else -> tr(R.string.rdp_old_security) }.let { if (tunnel != null) tr(R.string.with_tunnel, it) else it },
            tr(R.string.info_picture) to codec,
            tr(R.string.resolution) to res.replace("x", " × ").replace("@", ", ") + " bit",
        )
    }

    override fun onEnded(clean: Boolean) {
        // A natív szálat nem szabad feltartani; a felszabadítás a vezérlőszálon történik.
        control.execute {
            val code = live(0) { RdpExt.lastError(it) }
            val text = live("") { LibFreeRDP.lastError(it) }
            release()
            when {
                stopping -> finish(null)
                declined != null -> finish(declined?.ifEmpty { null })
                RdpErrors.isCancelled(code) -> finish(null)
                RdpErrors.isBadLogin(code) && !wasConnected -> try {
                    stateFlow.value = SessionState.Connecting(tr(R.string.connecting_to, profile.address))
                    launch(retry = true)
                } catch (e: IOException) { finish(e.message) }
                else -> finish(RdpErrors.message(code, text) ?: if (clean || wasConnected) tr(R.string.session_ended) else tr(R.string.not_connected))
            }
        }
    }

    private var reconnects = 0
    @Volatile private var declined: String? = null
    override fun onReconnecting() { stateFlow.value = SessionState.Reconnecting(++reconnects) }

    override fun onDesktopSize(width: Int, height: Int) {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
        frameFlow.value = b
        val n = profile.display.monitors
        monitorFlow.value = if (n > 1 && width % n == 0) List(n) { Rect(it * width / n, 0, (it + 1) * width / n, height) } else emptyList()
        if (state.value == SessionState.Connected) describe()
    }

    override fun onGraphics(x: Int, y: Int, width: Int, height: Int) {
        if (state.value is SessionState.Reconnecting) { reconnects = 0; stateFlow.value = SessionState.Connected }
        val b = frameFlow.value ?: return
        // A FreeRDP rajzoló szálán vagyunk, ezért a forráspuffer közben nem változik.
        val x2 = (x + width).coerceAtMost(b.width); val y2 = (y + height).coerceAtMost(b.height)
        if (x2 <= x || y2 <= y) return
        val id = synchronized(lock) { inst }
        if (id != 0L) LibFreeRDP.copy(id, b, x, y, x2 - x, y2 - y)
        onFrame?.invoke()
    }

    override fun onAuthenticate(gateway: Boolean, user: StringBuilder, domain: StringBuilder, password: StringBuilder): Boolean {
        val title = if (gateway) tr(R.string.sign_in_gateway, profile.rdp.gatewayHost) else tr(R.string.sign_in_to, profile.title)
        val a = prompter.credentials(title, true, user.toString(), domain.toString()) ?: run { decline(""); return false }
        if (a.remember) services.secrets.put(profile.id, if (gateway) Kind.GATEWAY_PASSWORD else Kind.PASSWORD, a.password)
        val (u, d) = RdpArgs.splitUser(a.user, a.domain)
        user.setLength(0); user.append(u)
        domain.setLength(0); domain.append(d)
        password.setLength(0); password.append(a.password)
        return true
    }

    /** 0: elutasítva, 2: elfogadva erre a kapcsolatra. (Az állandó bizalmat a saját TrustStore tartja nyilván.) */
    override fun onCertificate(host: String?, port: Long, commonName: String?, subject: String?, issuer: String?, fingerprint: String?, flags: Long): Int {
        if (fingerprint.isNullOrEmpty()) return 0
        val details = listOfNotNull(commonName?.ifBlank { null }?.let { tr(R.string.cert_name, it) }).toMutableList()
        if (!issuer.isNullOrEmpty()) details += tr(R.string.cert_issuer, if (issuer == subject) tr(R.string.cert_self_signed) else issuer)
        val fp = if (flags and LibFreeRDP.CERT_FLAG_FP_IS_PEM != 0L) {
            val cert = runCatching {
                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(fingerprint.toByteArray())) as X509Certificate
            }.getOrNull() ?: return 0
            details += Prompter.validity(cert.notBefore.time, cert.notAfter.time)
            MessageDigest.getInstance("SHA-256").digest(cert.encoded).toFingerprint()
        } else fingerprint.uppercase()
        val gateway = profile.rdp.gatewayHost.isNotBlank() && host == profile.rdp.gatewayHost.trim()
        val address = if (gateway) "$host:$port" else profile.address
        val ok = prompter.verify("rdp", if (gateway) tr(R.string.what_gateway_cert) else tr(R.string.what_cert), address, TrustStore.Entry(fp, subject.orEmpty()), details)
        if (!ok) decline(tr(R.string.cert_declined))
        return if (ok) 2 else 0
    }

    /** A felhasználó nemet mondott: a FreeRDP automatikus újracsatlakozása se próbálkozzon tovább. Üres szöveg: csendes bontás. */
    private fun decline(message: String) {
        declined = message
        live(false) { LibFreeRDP.disconnect(it) }
    }

    override fun onClipboardText(text: String?) { if (profile.clipboard && !text.isNullOrEmpty()) eventFlow.tryEmit(SessionEvent.ClipboardText(text)) }
    override fun onClipboardImage(png: ByteArray?) { if (profile.clipboard && png != null && png.isNotEmpty()) eventFlow.tryEmit(SessionEvent.ClipboardImage(png)) }

    override fun onPointer(argb: IntArray?, width: Int, height: Int, hotX: Int, hotY: Int) {
        cursorFlow.value = if (argb == null || width <= 0 || height <= 0) CursorShape(null, 0, 0)
        else CursorShape(Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888), hotX, hotY)
    }
    override fun onPointerDefault() { cursorFlow.value = null }

    // ---- bemenet ----
    override fun pointer(x: Int, y: Int, buttons: Int) = live(Unit) { id ->
        if (x != lastX || y != lastY) { LibFreeRDP.mouse(id, x, y, MOVE); lastX = x; lastY = y }
        val changed = buttons xor lastButtons
        for ((mask, flag) in BUTTONS) if (changed and mask != 0) LibFreeRDP.mouse(id, x, y, flag or if (buttons and mask != 0) DOWN else 0)
        lastButtons = buttons
    }

    override fun wheel(x: Int, y: Int, dx: Int, dy: Int) = live(Unit) { id ->
        for (step in wheelSteps(dy)) LibFreeRDP.mouse(id, x, y, WHEEL or (step and 0x1FF))
        for (step in wheelSteps(dx)) LibFreeRDP.mouse(id, x, y, HWHEEL or (step and 0x1FF))
    }

    override fun key(key: RemoteKey, down: Boolean) { live(false) { LibFreeRDP.key(it, key.vk, down) } }

    override fun text(text: String) = live(Unit) { id ->
        val unicode = LibFreeRDP.unicodeSupported(id)
        for (c in text) {
            val us = RemoteKey.forChar(c)
            when {
                c == '\n' || c == '\t' -> { LibFreeRDP.key(id, us!!.first.vk, true); LibFreeRDP.key(id, us.first.vk, false) }
                unicode -> { LibFreeRDP.unicode(id, c.code, true); LibFreeRDP.unicode(id, c.code, false) }
                us != null -> {
                    if (us.second) LibFreeRDP.key(id, RemoteKey.SHIFT.vk, true)
                    LibFreeRDP.key(id, us.first.vk, true); LibFreeRDP.key(id, us.first.vk, false)
                    if (us.second) LibFreeRDP.key(id, RemoteKey.SHIFT.vk, false)
                }
            }
        }
    }

    override fun clipboardText(text: String) { if (profile.clipboard) live(false) { RdpExt.sendClipboardUtf8(it, text.toByteArray()) } }
    override fun clipboardImage(png: ByteArray) { if (profile.clipboard) live(false) { LibFreeRDP.clipboardImage(it, png) } }

    override fun resize(size: DisplaySize) {
        // Több monitornál a kiosztás kötött; a FreeRDP JNI egyetlen monitorra tudná csak átállítani.
        if (state.value != SessionState.Connected || profile.display.monitors > 1 || size == this.size) return
        this.size = size
        live(false) { LibFreeRDP.resize(it, size.width, size.height) }
    }

    companion object {
        private const val TAG = "RdpSession"
        private const val MOVE = 0x0800
        private const val DOWN = 0x8000
        private const val WHEEL = 0x0200
        private const val HWHEEL = 0x0400
        private val BUTTONS = listOf(MouseButton.LEFT to 0x1000, MouseButton.RIGHT to 0x2000, MouseButton.MIDDLE to 0x4000)

        /** Egy esemény legfeljebb ±255 egységet vihet (9 bites kettes komplemens). */
        internal fun wheelSteps(total: Int): List<Int> = buildList {
            var left = total
            while (left != 0) { val s = left.coerceIn(-240, 240); add(s); left -= s }
        }
    }
}
