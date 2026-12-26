package hu.tavasztal.session

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.data.Profile
import hu.tavasztal.data.Protocol
import hu.tavasztal.files.SharedFolder
import hu.tavasztal.net.WakeOnLan
import hu.tavasztal.rdp.RdpSession
import hu.tavasztal.tr
import hu.tavasztal.vnc.VncSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Az élő munkamenetek; a képernyők bezárása után is futnak, amíg az előtér-szolgáltatás él. */
class SessionManager(private val app: App) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _sessions = MutableStateFlow<Map<String, RemoteSession>>(emptyMap())
    val sessions: StateFlow<Map<String, RemoteSession>> = _sessions
    private val watchers = mutableMapOf<String, Job>()

    /** Futó fájlátvitel leírása; amíg nem null, az előtér-szolgáltatás életben marad. */
    val transfer = MutableStateFlow<String?>(null)
    /** A futó átvitel leállítása (az értesítésből is). */
    @Volatile var stopTransfer: (() -> Unit)? = null

    /** Az átvitel a képernyő bezárása után is fut, ezért nem a képernyőhöz tartozik. */
    fun launchTransfer(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    operator fun get(profileId: String): RemoteSession? = _sessions.value[profileId]

    /** Meglévő élő munkamenet, vagy új (még el nem indított). */
    fun open(p: Profile): RemoteSession {
        get(p.id)?.takeIf { it.active }?.let { return it }
        val s = when (p.protocol) {
            Protocol.RDP -> RdpSession(p, app)
            Protocol.VNC -> VncSession(p, app)
            Protocol.SSH -> error("Az SSH-profilnak nincs asztala")
        }
        watchers.remove(p.id)?.cancel()
        _sessions.update { it + (p.id to s) }
        watchers[p.id] = scope.launch {
            launch {
                s.events.collect {
                    when (it) {
                        is SessionEvent.ClipboardText -> if (p.clipboard && !ClipboardBridge.receive(app, p.id, it.text)) Toast.makeText(app, tr(R.string.clipboard_cut), Toast.LENGTH_LONG).show()
                        is SessionEvent.ClipboardImage -> if (p.clipboard) withContext(Dispatchers.IO) { ClipboardBridge.receive(app, p.id, it.png) }
                        // Ha nincs nyitva a munkamenet képernyője, a nyomat a megosztott mappában várja a felhasználót.
                        is SessionEvent.PrintJob -> if (!s.attached) withContext(Dispatchers.IO) { runCatching { it.pdf.copyTo(SharedFolder.freeName(SharedFolder.dir(app), it.pdf.name)); it.pdf.delete() } }
                        else -> Unit
                    }
                }
            }
            var ran = false
            s.state.collect {
                if (s.active && !ran) { ran = true; startService() }
                if (it is SessionState.Ended) {
                    ran = false
                    // Képernyő nélkül már senki nem nézi meg; a távoli kép memóriája felszabadulhat.
                    if (!s.attached && _sessions.value[p.id] === s) forget(p.id)
                }
            }
        }
        return s
    }

    /**
     * @param reading a feltöltendő fájlok: a megnyitásukra kapott jog a képernyővel együtt megszűnne, ezért a szolgáltatás is megkapja
     */
    fun startService(reading: List<Uri> = emptyList()) {
        val start = Intent(app, SessionService::class.java)
        if (reading.isNotEmpty()) {
            val clip = ClipData.newRawUri(null, reading[0]).apply { reading.drop(1).forEach { addItem(ClipData.Item(it)) } }
            // Ha a jog nem adható tovább, vagy a lista túl hosszú, a feltöltés a képernyő jogával megy.
            try { ContextCompat.startForegroundService(app, Intent(start).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = clip }); return } catch (_: RuntimeException) { }
        }
        // Háttérből (pl. épp lezárt képernyőnél) a rendszer megtagadhatja; a kapcsolat ettől még működik.
        try { ContextCompat.startForegroundService(app, start) } catch (_: IllegalStateException) { }
    }

    /** Nyelvváltás után újra kiírja az élő értesítést; ha nincs élő kapcsolat, nem indít semmit. */
    fun refreshNotification() { if (transfer.value != null || _sessions.value.values.any { it.active }) startService() }

    /** Indítás; ha kell, előbb ébresztőcsomaggal. */
    fun start(s: RemoteSession, size: DisplaySize) {
        scope.launch {
            val w = s.profile.wol
            if (w.beforeConnect && w.mac.isNotBlank()) withContext(Dispatchers.IO) { runCatching { WakeOnLan.send(w.mac, w.broadcast, w.port) } }
            s.start(size)
        }
    }

    fun forget(profileId: String) {
        watchers.remove(profileId)?.cancel()
        _sessions.update { it - profileId }
    }

    fun stopAll() = _sessions.value.values.forEach { it.stop() }
}
