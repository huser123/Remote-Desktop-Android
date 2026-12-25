package hu.tavasztal.net

import hu.tavasztal.R
import hu.tavasztal.data.Protocol
import hu.tavasztal.tr
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Kapcsolat tesztelése belépés nélkül: elérhető-e a port, a várt protokoll válaszol-e, és milyen védelmet ajánl.
 */
object Probe {
    data class Result(val ok: Boolean, val summary: String, val details: List<String> = emptyList(), val millis: Long = 0)

    fun run(protocol: Protocol, host: String, port: Int, timeoutMs: Int = 6000): Result {
        val t0 = System.nanoTime()
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
                val ms = (System.nanoTime() - t0) / 1_000_000
                s.soTimeout = timeoutMs
                val r = when (protocol) {
                    Protocol.RDP -> rdp(s)
                    Protocol.VNC -> vnc(s)
                    Protocol.SSH -> ssh(s)
                }
                return r.copy(millis = ms)
            }
        } catch (e: UnknownHostException) {
            return Result(false, tr(R.string.probe_unknown_host, host))
        } catch (e: ConnectException) {
            return Result(false, tr(R.string.probe_refused, port))
        } catch (e: SocketTimeoutException) {
            return Result(false, tr(R.string.probe_timeout, port))
        } catch (e: NoRouteToHostException) {
            return Result(false, tr(R.string.probe_no_route))
        } catch (e: EOFException) {
            return Result(false, tr(R.string.probe_closed))
        } catch (e: IOException) {
            return Result(false, tr(R.string.probe_network, e.message))
        }
    }

    /** X.224 Connection Request RDP_NEG_REQ-kel; a válasz megmondja, melyik védelmet választaná a kiszolgáló. */
    private fun rdp(s: Socket): Result {
        s.getOutputStream().write(rdpRequest(PROTOCOL_SSL or PROTOCOL_HYBRID))
        val inp = DataInputStream(s.getInputStream())
        val head = ByteArray(4).also(inp::readFully)
        if (head[0].toInt() != 3) return Result(false, tr(R.string.probe_not_rdp))
        val len = ((head[2].toInt() and 0xFF) shl 8) or (head[3].toInt() and 0xFF)
        if (len !in 11..512) return Result(false, tr(R.string.probe_rdp_garbled))
        return parseRdpReply(ByteArray(len - 4).also(inp::readFully))
    }

    internal fun rdpRequest(protocols: Int): ByteArray = byteArrayOf(
        3, 0, 0, 19, 14, 0xE0.toByte(), 0, 0, 0, 0, 0,
        1, 0, 8, 0, protocols.toByte(), 0, 0, 0,
    )

    /** @param x a TPKT-fejléc utáni rész */
    internal fun parseRdpReply(x: ByteArray): Result {
        if (x.size < 7 || (x[1].toInt() and 0xF0) != 0xD0) return Result(false, tr(R.string.probe_not_rdp))
        if (x.size < 15) return Result(true, tr(R.string.probe_rdp_ok), listOf(tr(R.string.probe_rdp_old_only)))
        val value = (0..3).fold(0) { a, i -> a or ((x[11 + i].toInt() and 0xFF) shl (8 * i)) }
        return when (x[7].toInt()) {
            2 -> Result(
                true, tr(R.string.probe_rdp_ok),
                listOf(
                    when {
                        value and PROTOCOL_HYBRID_EX != 0 || value and PROTOCOL_HYBRID != 0 -> tr(R.string.probe_rdp_nla)
                        value and PROTOCOL_SSL != 0 -> tr(R.string.probe_rdp_tls)
                        else -> tr(R.string.probe_rdp_old_offer)
                    },
                ),
            )
            3 -> Result(
                true, tr(R.string.probe_rdp_declined),
                listOf(
                    when (value) {
                        1 -> tr(R.string.probe_rdp_needs_tls)
                        2 -> tr(R.string.probe_rdp_no_tls)
                        3 -> tr(R.string.probe_rdp_no_cert)
                        5 -> tr(R.string.probe_rdp_needs_nla)
                        else -> tr(R.string.probe_code, value)
                    },
                ),
            )
            else -> Result(true, tr(R.string.probe_rdp_ok))
        }
    }

    private fun vnc(s: Socket): Result {
        val inp = DataInputStream(s.getInputStream())
        val banner = String(ByteArray(12).also(inp::readFully), Charsets.ISO_8859_1)
        val m = Regex("""RFB (\d{3})\.(\d{3})\n""").matchEntire(banner)
            ?: return Result(false, tr(R.string.probe_not_vnc))
        val minor = m.groupValues[2].toInt()
        val version = "${m.groupValues[1].toInt()}.$minor"
        if (minor < 7) return Result(true, tr(R.string.probe_vnc_ok, version), listOf(tr(R.string.probe_vnc_old)))
        s.getOutputStream().write("RFB 003.008\n".toByteArray())
        val n = inp.readUnsignedByte()
        if (n == 0) {
            val reason = ByteArray(inp.readInt().coerceIn(0, 512)).also(inp::readFully)
            return Result(false, tr(R.string.probe_vnc_refused, String(reason)))
        }
        return Result(true, tr(R.string.probe_vnc_ok, version), describeVnc(ByteArray(n).also(inp::readFully).map { it.toInt() and 0xFF }))
    }

    internal fun describeVnc(types: List<Int>): List<String> {
        val names = types.map {
            when (it) {
                1 -> tr(R.string.vnc_auth_none); 2 -> tr(R.string.vnc_auth_password); 5, 6, 129, 130 -> "RSA-AES"; 16 -> "Tight"; 18 -> "TLS"
                19 -> "VeNCrypt (TLS)"; 30 -> "Apple (ARD)"; 113, 117 -> "MS-Logon"; else -> tr(R.string.vnc_auth_type, it)
            }
        }.distinct()
        val secure = types.any { it in setOf(18, 19) }
        return listOf(
            tr(R.string.vnc_auth, names.joinToString(", ")),
            if (secure) tr(R.string.probe_vnc_secure) else tr(R.string.probe_vnc_insecure),
        )
    }

    private fun ssh(s: Socket): Result {
        val sb = StringBuilder()
        val inp = s.getInputStream()
        while (sb.length < 1024) {
            val c = inp.read()
            if (c < 0) break
            sb.append(c.toChar())
            if (c == '\n'.code) {
                val line = sb.lines().dropLast(1).last().trim()
                if (line.startsWith("SSH-")) return Result(true, tr(R.string.probe_ssh_ok), listOf(line))
            }
        }
        return Result(false, tr(R.string.probe_not_ssh))
    }

    private const val PROTOCOL_SSL = 1
    private const val PROTOCOL_HYBRID = 2
    private const val PROTOCOL_HYBRID_EX = 8
}
