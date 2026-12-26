package hu.tavasztal.ssh

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpATTRS
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import hu.tavasztal.R
import hu.tavasztal.tr
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

data class RemoteFile(
    val name: String, val path: String, val isDir: Boolean, val isLink: Boolean,
    val size: Long, val modified: Long, val permissions: String,
)

/** SFTP-műveletek egy SSH-munkameneten. A listázás és az átvitel külön csatornán fut, így nem akasztják egymást. */
class SftpClient(private val session: Session) : AutoCloseable {
    private var browse: ChannelSftp? = null

    val connected get() = session.isConnected

    private fun open(): ChannelSftp = try {
        (session.openChannel("sftp") as ChannelSftp).apply { connect(15000) }
    } catch (e: com.jcraft.jsch.JSchException) {
        throw IOException(tr(R.string.sftp_unavailable, e.message))
    }

    private inline fun <T> op(block: (ChannelSftp) -> T): T = synchronized(this) {
        val ch = browse?.takeIf { it.isConnected } ?: open().also { browse = it }
        try { block(ch) } catch (e: SftpException) { throw IOException(describe(e)) }
    }

    fun home(): String = op { it.home }

    fun canonical(path: String): String = op { it.realpath(quote(path)) }

    fun list(path: String): List<RemoteFile> = op { ch ->
        ch.ls(quote(path)).asSequence()
            .filter { it.filename != "." && it.filename != ".." }
            .map { e ->
                val full = join(path, e.filename)
                // Szimbolikus linknél a cél dönti el, mappa-e.
                val a: SftpATTRS = if (e.attrs.isLink) runCatching { ch.stat(quote(full)) }.getOrDefault(e.attrs) else e.attrs
                RemoteFile(e.filename, full, a.isDir, e.attrs.isLink, a.size, a.mTime * 1000L, e.attrs.permissionsString)
            }
            .sortedWith(compareByDescending<RemoteFile> { it.isDir }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            .toList()
    }

    fun exists(path: String): Boolean = op { ch ->
        try { ch.lstat(quote(path)); true } catch (e: SftpException) { if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) false else throw e }
    }

    fun mkdir(path: String) = op { it.mkdir(quote(path)) }

    fun rename(from: String, to: String) {
        // Az SFTP egyes kiszolgálókon felülírná a célt; ezt előbb kizárjuk.
        if (exists(to)) throw IOException(tr(R.string.item_exists))
        op { it.rename(quote(from), quote(to)) }
    }

    /** Mappát tartalmával együtt töröl; a szimbolikus linkbe nem lép bele, csak magát a linket törli. */
    fun delete(f: RemoteFile) {
        if (f.isDir && !f.isLink) {
            list(f.path).forEach(::delete)
            op { it.rmdir(quote(f.path)) }
        } else {
            op { it.rm(quote(f.path)) }
        }
    }

    /** Előbb ideiglenes névre ír, és csak teljes átvitel után nevezi át, hogy megszakadva ne maradjon csonka fájl. */
    fun upload(input: InputStream, target: String, progress: (Long) -> Boolean) {
        val tmp = partName(target)
        val ch = open()
        var replaced = false
        try {
            try {
                ch.put(input, quote(tmp), Monitor(progress), ChannelSftp.OVERWRITE)
                if (!progress(-1)) throw IOException(tr(R.string.interrupted))
                try { ch.rename(quote(tmp), quote(target)) } catch (_: SftpException) {
                    ch.rm(quote(target)) // régi kiszolgáló: létező célra nem nevez át
                    replaced = true
                    ch.rename(quote(tmp), quote(target))
                }
            } catch (e: Exception) {
                // A régi fájl már nincs meg: innentől az ideiglenes az egyetlen példány, azt nem szabad törölni.
                if (replaced) throw IOException(tr(R.string.upload_kept_part, tmp.substringAfterLast('/')), e)
                runCatching { ch.rm(quote(tmp)) }
                throw if (e is SftpException) IOException(describe(e)) else e
            }
        } finally { ch.disconnect() }
    }

    fun download(path: String, out: OutputStream, progress: (Long) -> Boolean) {
        val ch = open()
        try {
            ch.get(quote(path), out, Monitor(progress))
            if (!progress(-1)) throw IOException(tr(R.string.interrupted))
        } catch (e: SftpException) {
            throw IOException(describe(e))
        } finally { ch.disconnect() }
    }

    override fun close() { browse?.disconnect(); session.disconnect() }

    /** A visszatérési érték hamis, ha a felhasználó megszakította. A -1 csak a megszakítást kérdezi le. */
    private class Monitor(private val progress: (Long) -> Boolean) : SftpProgressMonitor {
        private var done = 0L
        override fun init(op: Int, src: String?, dest: String?, max: Long) = Unit
        override fun count(count: Long): Boolean { done += count; return progress(done) }
        override fun end() = Unit
    }

    companion object {
        /** A legtöbb fájlrendszeren egy név legfeljebb 255 bájt. */
        internal fun partName(target: String): String {
            val name = target.substringAfterLast('/')
            val short = if (name.toByteArray().size <= 230) name else name.take(40) + "-" + Integer.toHexString(name.hashCode())
            return target.dropLast(name.length) + short + ".tavasztal-resz"
        }

        fun join(dir: String, name: String) = if (dir.endsWith("/")) dir + name else "$dir/$name"
        fun parent(path: String): String = path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }

        /** A JSch a fájlnevekben a * ? \ jeleket mintának venné. */
        fun quote(path: String): String = buildString { for (c in path) { if (c == '\\' || c == '*' || c == '?') append('\\'); append(c) } }

        fun describe(e: SftpException): String = when (e.id) {
            ChannelSftp.SSH_FX_NO_SUCH_FILE -> tr(R.string.sftp_no_such_file)
            ChannelSftp.SSH_FX_PERMISSION_DENIED -> tr(R.string.sftp_denied)
            ChannelSftp.SSH_FX_CONNECTION_LOST, ChannelSftp.SSH_FX_NO_CONNECTION -> tr(R.string.connection_lost)
            ChannelSftp.SSH_FX_OP_UNSUPPORTED -> tr(R.string.sftp_unsupported)
            else -> e.message?.takeIf { it.isNotBlank() && it != "Failure" } ?: tr(R.string.sftp_refused)
        }
    }
}
