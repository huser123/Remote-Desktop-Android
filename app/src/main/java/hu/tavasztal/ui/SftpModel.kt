package hu.tavasztal.ui

import android.app.Application
import android.net.Uri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mit küldünk fel: név, méret (-1: ismeretlen) és a tartalom megnyitása. */
class UploadItem(val name: String, val size: Long, val open: () -> InputStream)

enum class OnConflict { OVERWRITE, RENAME, SKIP }

data class Transfer(val name: String, val done: Long, val total: Long, val index: Int, val count: Int, val upload: Boolean)

/** Egy SFTP-munkamenet állapota; a képernyő elforgatását és az elnavigálást is túléli. */
class SftpModel(app: Application) : AndroidViewModel(app) {
    private val app get() = getApplication<App>()
    private var profileId: String? = null
    private var client: SftpClient? = null
    private var job: Job? = null

    val prompter = Prompter(App.of(app).trust)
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
        run {
            prompter.reopen()
            val c = SftpClient(app.ssh.connect(p, prompter))
            client = c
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
        withContext(Dispatchers.Main) { path = to; files = l }
    }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; cancelled = false
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (_: SshConnector.Cancelled) {
                cancelled = true
            } catch (e: Exception) {
                error = e.message ?: tr(R.string.unknown_error)
            } finally { busy = false }
        }
    }

    fun upload(items: List<UploadItem>, say: (String) -> Unit) {
        if (items.isEmpty() || transfer != null) return
        val taken = files.orEmpty().map { it.name }.toSet()
        val clash = items.map { it.name }.filter { it in taken }.toSet()
        if (clash.isEmpty()) send(items, OnConflict.RENAME, say) else conflict = items to clash
    }

    fun resolve(answer: OnConflict?, say: (String) -> Unit) {
        val (items, _) = conflict ?: return
        conflict = null
        if (answer != null) send(items, answer, say)
    }

    private fun send(items: List<UploadItem>, mode: OnConflict, say: (String) -> Unit) = move(say, R.plurals.uploaded) {
        val c = need(); val dir = path
        val taken = c.list(dir).map { it.name }.toMutableSet()
        val todo = items.filterNot { mode == OnConflict.SKIP && it.name in taken }
        todo.forEachIndexed { i, item ->
            val name = if (mode == OnConflict.OVERWRITE) item.name else freeName(item.name, taken)
            taken += name
            step(Transfer(name, 0, item.size, i + 1, todo.size, true))
            item.open().use { input -> c.upload(input, SftpClient.join(dir, name)) { tick(it) } }
        }
        runCatching { if (path == dir) show(c, dir) }
        todo.size
    }

    fun download(f: RemoteFile, target: SaveTarget, say: (String) -> Unit) = move(say, R.plurals.downloaded) {
        val c = need()
        val todo = c.walk(f)
        todo.forEachIndexed { i, (r, dir) ->
            step(Transfer(r.name, 0, r.size, i + 1, todo.size, false))
            target.write(app, dir, r.name) { out -> c.download(r.path, out) { tick(it) } }
        }
        todo.size
    }

    private fun move(say: (String) -> Unit, @PluralsRes done: Int, block: suspend () -> Int) {
        if (transfer != null || job?.isActive == true) return say(tr(R.string.transfer_wait))
        stopTransfer = false
        job = viewModelScope.launch {
            app.sessions.transfer.value = tr(R.string.transfer_running)
            app.sessions.startService()
            try {
                val n = withContext(Dispatchers.IO) { block() }
                say(trn(done, n))
            } catch (e: Exception) {
                say(if (stopTransfer) tr(R.string.transfer_stopped) else tr(R.string.transfer_failed, e.message))
            } finally {
                transfer = null
                app.sessions.transfer.value = null
            }
        }
    }

    private var lastTick = 0L
    private suspend fun step(t: Transfer) = withContext(Dispatchers.Main) { transfer = t }
    private fun tick(done: Long): Boolean {
        val now = System.nanoTime()
        // Másodpercenként néhány frissítés elég; minden blokk külön újrarajzolása fékezné az átvitelt.
        if (done >= 0 && now - lastTick > 150_000_000) { lastTick = now; viewModelScope.launch { transfer = transfer?.copy(done = done) } }
        return !stopTransfer
    }

    fun stopTransfer() { stopTransfer = true }

    fun fromUris(uris: List<Uri>): List<UploadItem> {
        val r = app.contentResolver
        return uris.map { u -> UploadItem(SharedFolder.displayName(r, u), SharedFolder.size(r, u)) { r.openInputStream(u) ?: throw IOException(tr(R.string.file_cannot_open)) } }
    }

    fun disconnect() {
        prompter.close()
        stopTransfer = true
        val c = client; client = null; files = null; path = ""; error = null
        if (c != null) Thread { runCatching { c.close() } }.start() // hálózati művelet, nem mehet a főszálon
    }

    override fun onCleared() = disconnect()

    companion object {
        fun freeName(name: String, taken: Set<String>): String {
            if (name !in taken) return name
            val stem = name.substringBeforeLast('.', name)
            val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
            return generateSequence(2) { it + 1 }.map { "$stem ($it)$ext" }.first { it !in taken }
        }
    }
}
