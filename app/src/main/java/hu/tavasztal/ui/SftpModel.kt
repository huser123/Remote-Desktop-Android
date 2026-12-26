package hu.tavasztal.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.annotation.PluralsRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.files.SaveTarget
import hu.tavasztal.files.SharedFolder
import hu.tavasztal.files.walk
import hu.tavasztal.session.Prompter
import hu.tavasztal.ssh.RemoteFile
import hu.tavasztal.ssh.SftpClient
import hu.tavasztal.ssh.SshConnector
import hu.tavasztal.tr
import hu.tavasztal.trn
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mit küldünk fel: név, méret (-1: ismeretlen) és a tartalom megnyitása. */
class UploadItem(val name: String, val size: Long, val uri: Uri? = null, val open: () -> InputStream)

enum class OnConflict { OVERWRITE, RENAME, SKIP }

data class Transfer(val name: String, val done: Long, val total: Long, val index: Int, val count: Int, val upload: Boolean)

/** Egy SFTP-munkamenet állapota; a képernyő elforgatását és az elnavigálást is túléli. A futó átvitel a képernyő bezárását is. */
class SftpModel(app: Application) : AndroidViewModel(app) {
    private val app get() = getApplication<App>()
    private var profileId: String? = null
    private var client: SftpClient? = null
    private var job: Job? = null
    /** Az átvitel kapcsolata; amíg fut, nem zárható be. */
    private var transferring: SftpClient? = null
    @Volatile private var cleared = false
    /** Minden új megnyitás és bontás lépteti: a korábban indított művelet eredménye ezután már senkit nem érdekel. */
    @Volatile private var epoch = 0

    /** Kapcsolatonként új, így egy elhagyott kapcsolódás kérdése nem jelenhet meg a következőnél. */
    var prompter by mutableStateOf(Prompter(App.of(app).trust)); private set
    var path by mutableStateOf(""); private set
    var files by mutableStateOf<List<RemoteFile>?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var cancelled by mutableStateOf(false); private set
    var transfer by mutableStateOf<Transfer?>(null); private set
    /** Kérdés: ezek a nevek már léteznek a célmappában. */
    var conflict by mutableStateOf<Pair<List<UploadItem>, Set<String>>?>(null); private set
    @Volatile private var stopTransfer = false

    fun open(id: String) {
        if (id == profileId && (client?.connected == true || busy)) return
        disconnect()
        profileId = id
        connect()
    }

    fun connect() {
        val p = App.of(app).profiles[profileId] ?: return
        if (busy) return
        val old = client; client = null
        if (old != null) close(old)
        val asking = Prompter(app.trust).also { prompter = it }
        val mine = epoch
        run {
            val c = SftpClient(app.ssh.connect(p, asking))
            var taken = false
            try { withContext(Dispatchers.Main) { if (mine == epoch) { client = c; taken = true } } } finally { if (!taken) runCatching { c.close() } }
            if (!taken) throw SshConnector.Cancelled()
            val start = p.ssh.startPath.ifBlank { c.home() }
            show(c, c.canonical(start))
        }
    }

    fun go(to: String) = run { show(need(), to) }
    fun refresh() = go(path)
    fun mkdir(name: String) = run { need().let { it.mkdir(SftpClient.join(path, name)); show(it, path) } }
    fun rename(f: RemoteFile, name: String) = run { need().let { it.rename(f.path, SftpClient.join(path, name)); show(it, path) } }
    fun delete(f: RemoteFile, say: (String) -> Unit) = run { need().let { try { it.delete(f); say(tr(R.string.deleted_name, f.name)) } finally { show(it, path) } } }

    private fun need() = client?.takeIf { it.connected } ?: throw IOException(tr(R.string.connection_lost))

    private suspend fun show(c: SftpClient, to: String) {
        val l = c.list(to).sortedWith(compareBy({ !it.isDir }, { it.name.startsWith(".") }, { it.name.lowercase() }))
        withContext(Dispatchers.Main) { if (c === client) { path = to; files = l } }
    }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; cancelled = false
        val mine = epoch
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (_: SshConnector.Cancelled) {
                if (mine == epoch) cancelled = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (mine == epoch) error = e.message ?: tr(R.string.unknown_error)
            } finally { if (mine == epoch) busy = false }
        }
    }

    /** @return false, ha most nem indulhat (a [say] megmondja, miért); a fájlokat később újra fel lehet ajánlani */
    fun upload(items: List<UploadItem>, say: (String) -> Unit): Boolean {
        if (items.isEmpty()) return true
        if (ready(say) == null) return false
        val taken = files.orEmpty().map { it.name }.toSet()
        val clash = items.map { it.name }.filter { it in taken }.toSet()
        if (clash.isEmpty()) send(items, OnConflict.RENAME, say) else conflict = items to clash
        return true
    }

    fun resolve(answer: OnConflict?, say: (String) -> Unit) {
        val (items, _) = conflict ?: return
        conflict = null
        if (answer != null) send(items, answer, say)
    }

    private fun send(items: List<UploadItem>, mode: OnConflict, say: (String) -> Unit) = move(say, R.plurals.uploaded, items.mapNotNull { it.uri }) { c ->
        val dir = path
        val sent = mutableSetOf<String>()
        val taken = c.list(dir).map { it.name }.toMutableSet()
        val todo = items.filterNot { mode == OnConflict.SKIP && it.name in taken }
        todo.forEachIndexed { i, item ->
            // Felülírni csak a kiszolgálón talált fájlt szabad, az ugyanebben a körben feltöltöttet nem.
            val name = if (mode == OnConflict.OVERWRITE && item.name !in sent) item.name else freeName(item.name, taken)
            taken += name; sent += name
            step(Transfer(name, 0, item.size, i + 1, todo.size, true))
            item.open().use { input -> c.upload(input, SftpClient.join(dir, name)) { tick(it) } }
        }
        runCatching { if (c === client && path == dir) show(c, dir) }
        todo.size
    }

    fun download(f: RemoteFile, target: SaveTarget, say: (String) -> Unit) = move(say, R.plurals.downloaded) { c ->
        val todo = c.walk(f)
        todo.forEachIndexed { i, (r, dir) ->
            step(Transfer(r.name, 0, r.size, i + 1, todo.size, false))
            target.write(app, dir, r.name) { out -> c.download(r.path, out) { tick(it) } }
        }
        todo.size
    }

    /** A kapcsolat, ha indulhat rajta átvitel. Az app korábbi, már bezárt képernyőjéről indított átvitelre is várni kell. */
    private fun ready(say: (String) -> Unit): SftpClient? {
        val busy = app.sessions.transfer.value != null || job?.isActive == true
        val c = client?.takeIf { it.connected && !busy }
        if (c == null) say(if (busy) tr(R.string.transfer_wait) else tr(R.string.connection_lost))
        return c
    }

    private fun move(say: (String) -> Unit, @PluralsRes done: Int, reading: List<Uri> = emptyList(), block: suspend (SftpClient) -> Int) {
        val c = ready(say) ?: return
        stopTransfer = false
        transferring = c
        app.sessions.transfer.value = tr(R.string.transfer_running)
        app.sessions.stopTransfer = { stopTransfer = true }
        app.sessions.startService(reading)
        job = app.sessions.launchTransfer {
            val result = try {
                val n = withContext(Dispatchers.IO) { block(c) }
                trn(done, n)
            } catch (e: Exception) {
                if (stopTransfer) tr(R.string.transfer_stopped) else tr(R.string.transfer_failed, e.message)
            }
            transfer = null
            transferring = null
            app.sessions.stopTransfer = null
            app.sessions.transfer.value = null
            if (c !== client) close(c)
            if (cleared) Toast.makeText(app, result, Toast.LENGTH_LONG).show() else say(result)
        }
    }

    private fun close(c: SftpClient) {
        if (c !== transferring) Thread { runCatching { c.close() } }.start() // hálózati művelet, nem mehet a főszálon
    }

    private var lastTick = 0L
    private suspend fun step(t: Transfer) = withContext(Dispatchers.Main) { transfer = t }
    private fun tick(done: Long): Boolean {
        val now = System.nanoTime()
        // Másodpercenként néhány frissítés elég; minden blokk külön újrarajzolása fékezné az átvitelt.
        if (done >= 0 && now - lastTick > 150_000_000) { lastTick = now; app.sessions.launchTransfer { transfer = transfer?.copy(done = done) } }
        return !stopTransfer
    }

    fun stopTransfer() { stopTransfer = true }

    fun fromUris(uris: List<Uri>): List<UploadItem> {
        val r = app.contentResolver
        return uris.map { u -> UploadItem(SharedFolder.displayName(r, u), SharedFolder.size(r, u), u) { r.openInputStream(u) ?: throw IOException(tr(R.string.file_cannot_open)) } }
    }

    /** A futó átvitel végigmegy a saját kapcsolatán, és utána azt is bontja. */
    fun disconnect() {
        epoch++
        busy = false
        prompter.close()
        val c = client; client = null; files = null; path = ""; error = null; cancelled = false; conflict = null
        if (c != null) close(c)
    }

    override fun onCleared() { cleared = true; disconnect() }

    companion object {
        fun freeName(name: String, taken: Set<String>): String {
            if (name !in taken) return name
            val stem = name.substringBeforeLast('.', name)
            val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
            return generateSequence(2) { it + 1 }.map { "$stem ($it)$ext" }.first { it !in taken }
        }
    }
}
