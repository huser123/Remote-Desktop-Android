package hu.tavasztal.rdp

import android.content.res.Resources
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
import hu.tavasztal.input.KeyLayout
import hu.tavasztal.input.MouseButton
import hu.tavasztal.input.RemoteKey
import hu.tavasztal.input.Unstick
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
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

class RdpSession(profile: Profile, services: SessionServices) : RemoteSession(profile, services), LibFreeRDP.Listener {
    /** Tétlenül a szála leáll, így a lezárt munkamenet után sem marad semmi. */
    private val control = ScheduledThreadPoolExecutor(1) { Thread(it, "rdp-vezerles") }.apply { setKeepAliveTime(5, TimeUnit.SECONDS); allowCoreThreadTimeOut(true) }
    private val lock = Any()
    private var inst = 0L // csak a lock alatt; 0 = nincs élő példány
    private var wasConnected = false
    /** A nézet mostani mérete, és amelyet a kiszolgáló már megkapott. */
    @Volatile private var size = DisplaySize(1280, 720, 100)
    @Volatile private var sentSize = size
    @Volatile private var resizeAt = 0L
    private var resizeTries = 0
    private var tunnelTries = 0
    private var login: RdpArgs.Login? = null
    private var gatewayPassword: String? = null
    private var tunnel: SshTunnel? = null
    private var printWatcher: PrintWatcher? = null
    private var printerName = "TavAsztal"
    private var lastX = -1
    private var lastY = -1
    private var lastButtons = 0
    /** A telefon nyelvének kiosztása; a kiszolgáló ezt kapja meg, és a gyorsbillentyűk is eszerint mennek. */
    private val layout = KeyLayout.forLocale(Resources.getSystem().configuration.locales[0])
    @Volatile private var keys = RdpKeys(RdpServerKind.WINDOWS, layout, unicode = true)
    private val gate = InputGate(control, ::paste)

    private inline fun <T> live(default: T, block: (Long) -> T): T = synchronized(lock) { if (inst != 0L) block(inst) else default }

    override fun start(size: DisplaySize) {
        if (active) return
        this.size = size
        stopping = false
        wasConnected = false
        declined = null
        reconnects = 0
        tunnelTries = 0
        prompter.reopen()
        progress(tr(R.string.connecting_to, profile.address))
        control.execute { attempt { launch(credentials(retry = false)) } }
    }

    private inline fun attempt(block: () -> Unit) =
        try { block() } catch (_: SshConnector.Cancelled) { finish(null) } catch (e: IOException) { finish(e.message) }

    private fun launch(l: RdpArgs.Login?) {
        if (l == null) return finish(null)
        login = l
        val via = services.profiles[profile.sshTunnelId]
        if (profile.sshTunnelId != null && tunnel?.alive != true) {
            if (via == null) return finish(tr(R.string.tunnel_missing))
            tunnel?.close()
            progress(tr(R.string.tunnel_to, via.title))
            tunnel = SshTunnel.open(services.ssh, via, profile.host, profile.port, prompter)
            progress(tr(R.string.connecting_to, profile.address))
        }
        if (stopping) return finish(null)

        val ctx = services.context
        val printDir = File(ctx.cacheDir, "nyomtatas").apply { mkdirs() }
        Os.setenv("TAVASZTAL_PRINT_DIR", printDir.path, true)
        Os.setenv("TAVASZTAL_HWDEC", if (profile.rdp.hardwareDecode) "1" else "0", true)
        if (profile.rdp.printer && printWatcher == null) {
            printerName = synchronized(printerNames) { generateSequence(1) { it + 1 }.map { if (it == 1) "TavAsztal" else "TavAsztal-$it" }.first { printerNames.add(it) } }
            printWatcher = PrintWatcher(printDir, printerName) { eventFlow.tryEmit(SessionEvent.PrintJob(it)) }.also { it.startWatching() }
        }

        val id = LibFreeRDP.create(ctx, this)
        if (id == 0L) return finish(tr(R.string.rdp_lib_failed))
        gatewayPassword = services.secrets.get(profile.id, Kind.GATEWAY_PASSWORD)
        val size = size
        sentSize = size
        val args = RdpArgs.build(
            profile, l, size, clientName(), drivePath(), gatewayPassword,
            endpoint = tunnel?.let { "127.0.0.1" to it.localPort } ?: (profile.host to profile.port),
            h264Available = LibFreeRDP.hasH264(),
            keyboardLayout = layout.id,
            printerName = printerName,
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
        val (u, d) = RdpArgs.splitUser(a.user, a.domain)
        if (a.remember) {
            services.secrets.put(profile.id, Kind.PASSWORD, a.password)
            // A jelszó a névvel együtt ér valamit: különben legközelebb újra kérdezne, vagy a régi névvel próbálná.
            services.profiles.rememberLogin(profile.id, u, d)
        }
        return RdpArgs.Login(u, a.password, d)
    }

    /** RDP-ben a gépnév legfeljebb 15 betű; a felhasználó saját készülékneve helyett a típust adjuk. */
    private fun clientName() = Build.MODEL.filter { it.isLetterOrDigit() && it.code < 128 }.take(15).ifEmpty { "Android" }

    private fun drivePath(): String? = when (profile.rdp.drive) {
        DriveMode.NONE -> null
        DriveMode.APP_FOLDER -> SharedFolder.dir(services.context).path
        DriveMode.ALL_STORAGE ->
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) Environment.getExternalStorageDirectory().path
            else SharedFolder.dir(services.context).path.also { eventFlow.tryEmit(SessionEvent.Message(tr(R.string.storage_denied))) }
    }

    override fun stop() {
        stopping = true
        prompter.close()
        live(false) { LibFreeRDP.disconnect(it) }
        endEarly()
    }

    /** A példány felszabadítása; a lock miatt közben nem futhat rajta küldés. */
    private fun release() {
        val id = synchronized(lock) { inst.also { inst = 0L } }
        if (id != 0L) LibFreeRDP.free(id)
    }

    private fun finish(message: String?) {
        tunnel?.close(); tunnel = null
        printWatcher?.let { it.stopWatching(); synchronized(printerNames) { printerNames -= printerName } }
        printWatcher = null
        ended(message)
    }

    // ---- LibFreeRDP.Listener: a FreeRDP saját szálán ----
    override fun onConnected() {
        if (stopping) return
        wasConnected = true
        tunnelTries = 0
        resizeTries = 0
        gate.clear()
        restorePending = false
        echoUntil = 0
        keys = live(keys) { RdpKeys(RdpServerKind.of(RdpExt.server(it)), layout, LibFreeRDP.unicodeSupported(it)) }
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
                // Az új alagút után a célgép is késhet: a hálózati hiba ilyenkor még nem a vége.
                declined == null && wasConnected && (tunnelLost() || tunnelTries > 0 && RdpErrors.isNetwork(code)) -> reopenTunnel()
                declined != null -> finish(declined?.ifEmpty { null })
                RdpErrors.isCancelled(code) -> finish(null)
                RdpErrors.isBadLogin(code) && !wasConnected -> attempt {
                    progress(tr(R.string.connecting_to, profile.address))
                    launch(credentials(retry = true))
                }
                else -> finish(RdpErrors.message(code, text) ?: if (clean || wasConnected) tr(R.string.session_ended) else tr(R.string.not_connected))
            }
        }
    }

    /** Alagúton a FreeRDP hiába próbálkozna újra: a helyi port az SSH-kapcsolattal együtt megszűnt. */
    private fun tunnelLost(): Boolean {
        val t = tunnel ?: return false
        if (!profile.autoReconnect) return false
        for (i in 0 until 20) { if (!t.alive) return true; Thread.sleep(100) }
        return false
    }

    /** Új alagút, rajta új RDP-kapcsolat a már megadott belépéssel, növekvő várakozással. */
    private fun reopenTunnel() {
        while (!stopping) {
            if (tunnelTries >= MAX_TUNNEL_TRIES) return finish(tr(R.string.not_connected))
            val wait = minOf(1000L shl tunnelTries.coerceAtMost(4), 15_000L)
            stateFlow.value = SessionState.Reconnecting(++tunnelTries)
            val until = System.nanoTime() + wait * 1_000_000
            while (!stopping && System.nanoTime() < until) Thread.sleep(100)
            if (stopping) break
            try { return launch(login) } catch (_: SshConnector.Cancelled) { break } catch (e: IOException) { Log.i(TAG, "Az alagút még nem épült újra: ${e.message}") }
        }
        finish(null)
    }

    private var reconnects = 0
    @Volatile private var declined: String? = null
    override fun onReconnecting() {
        if (stopping) return
        stateFlow.value = SessionState.Reconnecting(++reconnects)
        // Ha az alagút is megszakadt, a FreeRDP a megszűnt helyi porttal próbálkozna: leállítjuk, és az onEnded újat nyit.
        control.execute { if (tunnelLost()) live(false) { LibFreeRDP.disconnect(it) } }
    }

    override fun onDesktopSize(width: Int, height: Int) {
        if (!DisplaySize.drawable(width, height)) return decline(tr(R.string.picture_too_large, width, height))
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
        frameFlow.value = b
        val n = profile.display.monitors
        monitorFlow.value = if (n > 1 && width % n == 0) List(n) { Rect(it * width / n, 0, (it + 1) * width / n, height) } else emptyList()
        if (state.value == SessionState.Connected) describe()
    }

    override fun onGraphics(x: Int, y: Int, width: Int, height: Int) {
        if (state.value is SessionState.Reconnecting && !stopping) { reconnects = 0; stateFlow.value = SessionState.Connected }
        if (size != sentSize && System.nanoTime() > resizeAt) applySize()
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
        val (u, d) = RdpArgs.splitUser(a.user, a.domain)
        if (a.remember) {
            services.secrets.put(profile.id, if (gateway) Kind.GATEWAY_PASSWORD else Kind.PASSWORD, a.password)
            if (!gateway) services.profiles.rememberLogin(profile.id, u, d)
        }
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

    override fun onClipboardText(text: String?) {
        if (!profile.clipboard || text.isNullOrEmpty() || text in echoes && System.nanoTime() < echoUntil) return
        remoteClip = Clip.Text(text)
        eventFlow.tryEmit(SessionEvent.ClipboardText(text))
    }
    override fun onClipboardImage(png: ByteArray?) {
        if (!profile.clipboard || png == null || png.isEmpty()) return
        remoteClip = Clip.Image(png)
        eventFlow.tryEmit(SessionEvent.ClipboardImage(png))
    }

    override fun onPointer(argb: IntArray?, width: Int, height: Int, hotX: Int, hotY: Int) {
        cursorFlow.value = if (argb == null || width <= 0 || height <= 0) CursorShape(null, 0, 0)
        else CursorShape(Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888), hotX, hotY)
    }
    override fun onPointerDefault() { cursorFlow.value = null }

    // ---- bemenet ----
    /** Csak élő kapcsolatban: a FreeRDP az újracsatlakozás alatti eseményeket gyűjtené, és utólag, egyszerre játszaná le. */
    private inline fun input(crossinline block: (Long) -> Unit) {
        if (state.value == SessionState.Connected) gate.send { live(Unit) { block(it) } }
    }

    override fun pointer(x: Int, y: Int, buttons: Int) {
        if (buttons != 0) restoreSoon()
        input { id -> pointer(id, x, y, buttons) }
    }

    private fun pointer(id: Long, x: Int, y: Int, buttons: Int) {
        if (x != lastX || y != lastY) { LibFreeRDP.mouse(id, x, y, MOVE); lastX = x; lastY = y }
        val changed = buttons xor lastButtons
        for ((mask, flag) in BUTTONS) if (changed and mask != 0) LibFreeRDP.mouse(id, x, y, flag or if (buttons and mask != 0) DOWN else 0)
        lastButtons = buttons
    }

    override fun wheel(x: Int, y: Int, dx: Int, dy: Int) = input { id ->
        for (step in wheelSteps(dy)) LibFreeRDP.mouse(id, x, y, WHEEL or (step and 0x1FF))
        for (step in wheelSteps(dx)) LibFreeRDP.mouse(id, x, y, HWHEEL or (step and 0x1FF))
    }

    override val unstick: Unstick get() = keys.server.unstick
    override fun key(key: RemoteKey, down: Boolean) {
        // Ctrl+V vagy Shift+Insert következhet: addigra a saját vágólapjának kell ott lennie.
        if (key == RemoteKey.CTRL || key == RemoteKey.INSERT) restoreSoon()
        val e = keys.key(key, down)
        input { send(it, e) }
    }

    override fun char(c: Char, down: Boolean) { val e = keys.char(c, down); input { send(it, e) } }

    override fun text(text: String) {
        for (part in keys.text(text)) when (part) {
            is RdpKeys.Part.Keys -> input { send(it, part.events) }
            is RdpKeys.Part.Paste -> when {
                profile.clipboard -> if (state.value == SessionState.Connected) gate.paste(part.text)
                !pasteWarned -> { pasteWarned = true; eventFlow.tryEmit(SessionEvent.Message(tr(R.string.needs_clipboard))) }
            }
        }
    }

    private fun send(id: Long, events: List<RdpKeyEvent>) = events.forEach {
        when (it) {
            is RdpKeyEvent.Vk -> LibFreeRDP.key(id, it.vk, it.down)
            is RdpKeyEvent.Scan -> RdpExt.scancode(id, it.prefix, it.code, it.down)
            is RdpKeyEvent.Unicode -> LibFreeRDP.unicode(id, it.unit, it.down)
        }
    }

    // ---- vágólap ----
    private sealed interface Clip {
        class Text(val text: String) : Clip
        class Image(val png: ByteArray) : Clip
    }

    /** Ami a felhasználó szerint most a távoli vágólapon van. */
    @Volatile private var remoteClip: Clip? = null
    /** Beillesztés közben a kiszolgáló visszaküldheti a saját szövegünket: az nem a felhasználó másolása. */
    @Volatile private var echoes = emptySet<String>()
    @Volatile private var echoUntil = 0L
    private var pasteWarned = false

    override fun clipboardText(text: String) = userClip(Clip.Text(text))
    override fun clipboardImage(png: ByteArray) = userClip(Clip.Image(png))
    private fun userClip(c: Clip) { if (profile.clipboard) gate.send { remoteClip = c; settled(); setRemoteClip(c) } }

    /** A távoli vágólapon újra a felhasználóé van; a visszhang már csak rövid ideig várható. */
    private fun settled() {
        if (!restorePending) return
        restorePending = false
        echoUntil = System.nanoTime() + ECHO_MS * 1_000_000
    }

    private fun setRemoteClip(c: Clip) = when (c) {
        is Clip.Text -> live(false) { RdpExt.sendClipboardUtf8(it, c.text.toByteArray()) }
        is Clip.Image -> live(false) { LibFreeRDP.clipboardImage(it, c.png) }
    }

    /** Beillesztés után még a mi szövegünk van a távoli vágólapon; a felhasználóét vissza kell tenni. */
    @Volatile private var restorePending = false
    @Volatile private var pastedAt = 0L

    /**
     * Amit a kiszolgáló billentyűként nem tud átvenni (KRdp: emodzsi, xrdp: a kiosztásból hiányzó jel), azt a távoli vágólapra
     * téve, Shift+Inserttel illesztjük be; ez terminálban is működik. Az eredeti tartalom a sorozat végén kerül vissza.
     * Az [InputGate] miatt a közben leütött billentyűk sorban várnak.
     */
    private fun paste(text: String) {
        letRead()
        echoes = setOfNotNull(text, (remoteClip as? Clip.Text)?.text)
        echoUntil = System.nanoTime() + (PASTE_OFFER_MS + RESTORE_MS + ECHO_MS) * 1_000_000
        restorePending = true // sikertelenül is: a gép később még átveheti
        val eager = offer(Clip.Text(text))
        if (eager == null) {
            // Beilleszteni nem szabad: a vágólap régi tartalma kerülne a szövegbe.
            if (!stopping && state.value == SessionState.Connected) eventFlow.tryEmit(SessionEvent.Message(tr(R.string.paste_failed, text)))
            pastedAt = System.nanoTime()
            restoreLater()
            return
        }
        val before = counter(SERVED)
        live(Unit) { id ->
            for ((k, down) in listOf(RemoteKey.SHIFT to true, RemoteKey.INSERT to true, RemoteKey.INSERT to false, RemoteKey.SHIFT to false)) LibFreeRDP.key(id, k.vk, down)
        }
        pastedAt = System.nanoTime()
        // A következő betű előtt a programnak be kell olvasnia a vágólapot.
        if (eager) Thread.sleep(PASTE_READ_MS) else { await(PASTE_LAZY_MS) { counter(SERVED) != before }; Thread.sleep(PASTE_SETTLE_MS) }
        restoreLater()
    }

    private fun restoreLater() {
        control.schedule({ if (System.nanoTime() - pastedAt >= RESTORE_MS * 1_000_000) restoreSoon() }, RESTORE_MS, TimeUnit.MILLISECONDS)
    }

    private fun restoreSoon() {
        if (restorePending) gate.hold {
            if (restorePending) {
                letRead()
                settled()
                remoteClip?.let(::offer)
            }
        }
    }

    /** Az előző beillesztés után a célprogramnak marad ideje kiolvasni a vágólapot, mielőtt mást teszünk rá. */
    private fun letRead() {
        val left = pastedAt + PASTE_KEEP_MS * 1_000_000 - System.nanoTime()
        if (pastedAt != 0L && left > 0) Thread.sleep(left / 1_000_000 + 1)
    }

    /**
     * A távoli vágólapra tesz, és megvárja, amíg a kiszolgáló valóban ezt adja a beillesztéshez.
     * @return null, ha nem vette át; igaz, ha a tartalmat is rögtön elkérte (KRdp); hamis, ha csak beillesztéskor fogja (xrdp, GNOME)
     */
    private fun offer(c: Clip): Boolean? {
        val served = counter(SERVED)
        val reached = counter(REACHED)
        if (!setRemoteClip(c) || !live(false) { RdpExt.clipboardSignal(it, false) }) return null
        if (!await(PASTE_OFFER_MS) { counter(REACHED) != reached }) return null
        val eager = counter(SERVED) != served
        if (eager && keys.server == RdpServerKind.UNIX) {
            val fenced = counter(FENCED)
            if (live(false) { RdpExt.clipboardSignal(it, true) }) await(PASTE_OFFER_MS) { counter(FENCED) != fenced }
        }
        Thread.sleep(PASTE_SETTLE_MS)
        return eager
    }

    private fun counter(shift: Int) = (live(0L) { RdpExt.clipboardCounters(it) } shr shift) and 0xFFFFF

    private fun await(ms: Long, ready: () -> Boolean): Boolean {
        val until = System.nanoTime() + ms * 1_000_000
        while (!stopping && state.value == SessionState.Connected) {
            if (ready()) return true
            if (System.nanoTime() >= until) return false
            Thread.sleep(10)
        }
        return false
    }

    override fun resize(size: DisplaySize) {
        this.size = size
        resizeTries = 0
        if (state.value == SessionState.Connected) applySize()
    }

    /**
     * A kapcsolódás vagy újracsatlakozás alatt elforgatott képernyő mérete is ide jut: a kérés addig ismétlődik (a képfrissítésekkor),
     * amíg a kiszolgáló átméretező csatornája fel nem épül.
     */
    private fun applySize() {
        val s = size
        // Több monitornál a kiosztás kötött; a FreeRDP JNI egyetlen monitorra tudná csak átállítani.
        if (s == sentSize || profile.display.monitors > 1 || resizeTries >= MAX_RESIZE_TRIES) return
        resizeAt = System.nanoTime() + 1_000_000_000
        resizeTries++
        if (live(false) { LibFreeRDP.resize(it, s.width, s.height) }) sentSize = s
    }

    companion object {
        private const val TAG = "RdpSession"
        /** Az élő munkamenetek nyomtatói; egyszerre két gép nyomata sem keveredhet. */
        private val printerNames = mutableSetOf<String>()
        private const val MAX_TUNNEL_TRIES = 10
        private const val MAX_RESIZE_TRIES = 10
        private const val PASTE_OFFER_MS = 4000L
        private const val PASTE_SETTLE_MS = 100L
        private const val PASTE_READ_MS = 250L
        private const val PASTE_LAZY_MS = 1500L
        private const val PASTE_KEEP_MS = 800L
        private const val RESTORE_MS = 1500L
        private const val ECHO_MS = 2000L
        // a számlálók helye, lásd RdpExt.clipboardCounters
        private const val SERVED = 0
        private const val REACHED = 20
        private const val FENCED = 40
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
