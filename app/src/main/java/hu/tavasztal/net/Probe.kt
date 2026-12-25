package hu.tavasztal.net

import hu.tavasztal.data.Protocol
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
            return Result(false, "A gépnév nem oldható fel: $host")
        } catch (e: ConnectException) {
            return Result(false, "A gép elutasította a kapcsolatot a(z) $port porton. Fut ott a kiszolgáló?")
        } catch (e: SocketTimeoutException) {
            return Result(false, "Nincs válasz. A gép kikapcsolva, más hálózaton van, vagy tűzfal zárja a $port portot.")
        } catch (e: NoRouteToHostException) {
            return Result(false, "A gép ezen a hálózaton nem érhető el.")
        } catch (e: EOFException) {
            return Result(false, "A port nyitva van, de a kiszolgáló azonnal bontotta a kapcsolatot.")
        } catch (e: IOException) {
            return Result(false, "Hálózati hiba: ${e.message}")
        }
    }

    /** X.224 Connection Request RDP_NEG_REQ-kel; a válasz megmondja, melyik védelmet választaná a kiszolgáló. */
    private fun rdp(s: Socket): Result {
        s.getOutputStream().write(rdpRequest(PROTOCOL_SSL or PROTOCOL_HYBRID))
        val inp = DataInputStream(s.getInputStream())
        val head = ByteArray(4).also(inp::readFully)
        if (head[0].toInt() != 3) return Result(false, "A porton nem RDP-kiszolgáló válaszol.")
        val len = ((head[2].toInt() and 0xFF) shl 8) or (head[3].toInt() and 0xFF)
        if (len !in 11..512) return Result(false, "Értelmezhetetlen RDP-válasz.")
        return parseRdpReply(ByteArray(len - 4).also(inp::readFully))
    }

    internal fun rdpRequest(protocols: Int): ByteArray = byteArrayOf(
        3, 0, 0, 19, 14, 0xE0.toByte(), 0, 0, 0, 0, 0,
        1, 0, 8, 0, protocols.toByte(), 0, 0, 0,
    )

    /** @param x a TPKT-fejléc utáni rész */
    internal fun parseRdpReply(x: ByteArray): Result {
        if (x.size < 7 || (x[1].toInt() and 0xF0) != 0xD0) return Result(false, "A porton nem RDP-kiszolgáló válaszol.")
        if (x.size < 15) return Result(true, "RDP-kiszolgáló válaszol.", listOf("Csak a régi RDP-titkosítást ismeri (TLS nélkül)."))
        val value = (0..3).fold(0) { a, i -> a or ((x[11 + i].toInt() and 0xFF) shl (8 * i)) }
        return when (x[7].toInt()) {
            2 -> Result(
                true, "RDP-kiszolgáló válaszol.",
                listOf(
                    when {
                        value and PROTOCOL_HYBRID_EX != 0 || value and PROTOCOL_HYBRID != 0 -> "Hitelesítés: NLA (CredSSP) TLS felett – ajánlott."
                        value and PROTOCOL_SSL != 0 -> "Védelem: TLS (NLA nélkül)."
                        else -> "Csak a régi RDP-titkosítást ajánlja."
                    },
                ),
            )
            3 -> Result(
                true, "RDP-kiszolgáló válaszol, de elutasította a kért védelmet.",
                listOf(
                    when (value) {
                        1 -> "A kiszolgáló TLS-t követel."
                        2 -> "A kiszolgáló a TLS-t nem engedi (régi RDP-mód)."
                        3 -> "A kiszolgálónak nincs tanúsítványa."
                        5 -> "A kiszolgáló NLA-t követel."
                        else -> "Hibakód: $value"
                    },
                ),
            )
            else -> Result(true, "RDP-kiszolgáló válaszol.")
        }
    }

    private fun vnc(s: Socket): Result {
        val inp = DataInputStream(s.getInputStream())
        val banner = String(ByteArray(12).also(inp::readFully), Charsets.ISO_8859_1)
        val m = Regex("""RFB (\d{3})\.(\d{3})\n""").matchEntire(banner)
            ?: return Result(false, "A porton nem VNC-kiszolgáló válaszol.")
        val minor = m.groupValues[2].toInt()
        val version = "${m.groupValues[1].toInt()}.$minor"
        if (minor < 7) return Result(true, "VNC-kiszolgáló válaszol (RFB $version).", listOf("Régi protokollváltozat, titkosítás nélkül."))
        s.getOutputStream().write("RFB 003.008\n".toByteArray())
        val n = inp.readUnsignedByte()
        if (n == 0) {
            val reason = ByteArray(inp.readInt().coerceIn(0, 512)).also(inp::readFully)
            return Result(false, "A VNC-kiszolgáló elutasította a kapcsolatot: ${String(reason)}")
        }
        return Result(true, "VNC-kiszolgáló válaszol (RFB $version).", describeVnc(ByteArray(n).also(inp::readFully).map { it.toInt() and 0xFF }))
    }

    internal fun describeVnc(types: List<Int>): List<String> {
        val names = types.map {
            when (it) {
                1 -> "nincs hitelesítés"; 2 -> "VNC-jelszó"; 5, 6, 129, 130 -> "RSA-AES"; 16 -> "Tight"; 18 -> "TLS"
                19 -> "VeNCrypt (TLS)"; 30 -> "Apple (ARD)"; 113, 117 -> "MS-Logon"; else -> "$it. típus"
            }
        }.distinct()
        val secure = types.any { it in setOf(18, 19) }
        return listOf(
            "Hitelesítés: " + names.joinToString(", "),
            if (secure) "Titkosított kapcsolat elérhető." else "Figyelem: a kiszolgáló nem kínál titkosítást. Használd SSH-alagúton vagy VPN-en át.",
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
                if (line.startsWith("SSH-")) return Result(true, "SSH-kiszolgáló válaszol.", listOf(line))
            }
        }
        return Result(false, "A porton nem SSH-kiszolgáló válaszol.")
    }

    private const val PROTOCOL_SSL = 1
    private const val PROTOCOL_HYBRID = 2
    private const val PROTOCOL_HYBRID_EX = 8
}
