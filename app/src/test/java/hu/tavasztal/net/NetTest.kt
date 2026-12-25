package hu.tavasztal.net

import hu.tavasztal.Language
import hu.tavasztal.TestTexts
import hu.tavasztal.data.Protocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class NetTest {
    init { TestTexts.use(Language.HUNGARIAN) }

    /** Egyetlen kapcsolatot kiszolgáló próbaszerver. */
    private fun probe(p: Protocol, serve: (Socket) -> Unit): Probe.Result = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { ss ->
        val t = thread { runCatching { ss.accept().use(serve) } }
        Probe.run(p, "127.0.0.1", ss.localPort, 1500).also { t.join(3000) }
    }

    private fun rdpReply(type: Int, value: Int) = byteArrayOf(3, 0, 0, 19, 14, 0xD0.toByte(), 0, 0, 0x12, 0x34, 0, type.toByte(), 0, 8, 0, value.toByte(), 0, 0, 0)

    @Test fun `RDP NLA, TLS és visszautasítás`() {
        var sent = ByteArray(0)
        val nla = probe(Protocol.RDP) { s -> sent = ByteArray(19).also { java.io.DataInputStream(s.getInputStream()).readFully(it) }; s.getOutputStream().write(rdpReply(2, 2)) }
        assertTrue(nla.ok); assertTrue(nla.details[0].contains("NLA"))
        assertEquals("SSL|HYBRID kérése", 3, sent[15].toInt())
        assertTrue(probe(Protocol.RDP) { it.getInputStream().read(ByteArray(19)); it.getOutputStream().write(rdpReply(2, 1)) }.details[0].contains("TLS"))
        assertTrue(probe(Protocol.RDP) { it.getInputStream().read(ByteArray(19)); it.getOutputStream().write(rdpReply(3, 5)) }.details[0].contains("NLA-t követel"))
    }

    @Test fun `más protokoll nem számít RDP-nek`() = assertFalse(probe(Protocol.RDP) { it.getOutputStream().write("HTTP/1.1 400 Bad\r\n\r\n".toByteArray()) }.ok)

    @Test fun `VNC biztonsági módok`() {
        val r = probe(Protocol.VNC) { s -> s.getOutputStream().write("RFB 003.008\n".toByteArray()); s.getInputStream().read(ByteArray(12)); s.getOutputStream().write(byteArrayOf(2, 19, 2)) }
        assertTrue(r.ok); assertTrue(r.details[0].contains("VeNCrypt")); assertTrue(r.details[1].startsWith("Titkosított"))
        assertTrue(Probe.describeVnc(listOf(2))[1].startsWith("Figyelem"))
        val refused = probe(Protocol.VNC) { s -> s.getOutputStream().write("RFB 003.008\n".toByteArray()); s.getInputStream().read(ByteArray(12)); s.getOutputStream().write(byteArrayOf(0, 0, 0, 0, 4) + "tele".toByteArray()) }
        assertFalse(refused.ok); assertTrue(refused.summary.endsWith("tele"))
    }

    @Test fun `SSH bejelentkező sor előszöveggel is`() {
        val r = probe(Protocol.SSH) { it.getOutputStream().write("Üdv\r\nSSH-2.0-OpenSSH_9.9\r\n".toByteArray()) }
        assertTrue(r.ok); assertEquals("SSH-2.0-OpenSSH_9.9", r.details[0])
        assertFalse(probe(Protocol.SSH) { it.getOutputStream().write("semmi".toByteArray()) }.ok)
    }

    @Test fun `zárt port, néma és bontó kiszolgáló`() {
        val port = ServerSocket(0).use { it.localPort }
        assertTrue(Probe.run(Protocol.RDP, "127.0.0.1", port, 1000).summary.contains("elutasította"))
        assertTrue(probe(Protocol.VNC) { Thread.sleep(2000) }.summary.contains("Nincs válasz"))
        assertFalse(probe(Protocol.VNC) { }.ok)
    }

    @Test fun `MAC-cím alakok`() {
        val want = byteArrayOf(0, 0x11, 0x22, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte())
        for (s in listOf("00:11:22:AA:BB:CC", "00-11-22-aa-bb-cc", "0011.22AA.BBCC", " 001122aabbcc ")) assertArrayEquals(s, want, WakeOnLan.parseMac(s))
        for (s in listOf("", "00:11:22:AA:BB", "00:11:22:AA:BB:CG", "00:11:22:AA:BB:CC:DD")) assertNull(s, WakeOnLan.parseMac(s))
    }

    @Test fun `ébresztőcsomag valóban kimegy`() {
        DatagramSocket(0, InetAddress.getLoopbackAddress()).use { rx ->
            rx.soTimeout = 2000
            WakeOnLan.send("00:11:22:AA:BB:CC", "127.0.0.1", rx.localPort)
            val p = DatagramPacket(ByteArray(200), 200); rx.receive(p)
            assertEquals(102, p.length)
            assertArrayEquals(WakeOnLan.magicPacket(WakeOnLan.parseMac("001122AABBCC")!!), p.data.copyOf(102))
        }
    }
}
