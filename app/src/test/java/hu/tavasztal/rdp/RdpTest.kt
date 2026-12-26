package hu.tavasztal.rdp

import hu.tavasztal.Language
import hu.tavasztal.TestTexts
import hu.tavasztal.data.DisplayOptions
import hu.tavasztal.data.Profile
import hu.tavasztal.data.RdpOptions
import hu.tavasztal.data.SecurityMode
import hu.tavasztal.data.SoundMode
import hu.tavasztal.session.DisplaySize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RdpTest {
    init { TestTexts.use(Language.HUNGARIAN) }

    private val login = RdpArgs.Login("anna", "ti,to\"k", "CEG")
    private fun args(p: Profile = Profile(host = "gep.pelda"), size: DisplaySize = DisplaySize(1600, 720, 100), drive: String? = null, end: Pair<String, Int> = p.host to p.port) =
        RdpArgs.build(p, login, size, "telefon", drive, endpoint = end)

    @Test fun `alapbeállítások`() {
        val a = args()
        assertTrue(a.containsAll(listOf("/v:gep.pelda", "/port:3389", "/u:anna", "/d:CEG", "/p:ti,to\"k", "/size:1600x720", "/bpp:32", "/sound", "+clipboard", "/auto-reconnect")))
        assertTrue("a régi, a gépet nem igazoló titkosítás csak kézzel választható", "/sec:rdp:off" in a)
        assertTrue(a.none { it.startsWith("/drive") || it.startsWith("/printer") || it == "/microphone" || it.startsWith("/server-name") })
        assertFalse("a tanúsítvány-ellenőrzést semmi nem kapcsolhatja ki", a.any { "cert" in it })
    }

    @Test fun `alagúton át a tanúsítvány a valódi névre szól`() {
        val a = args(end = "127.0.0.1" to 40001)
        assertTrue(a.containsAll(listOf("/v:127.0.0.1", "/port:40001", "/server-name:gep.pelda")))
    }

    /** Ha csak az RDP-ág szakad meg, az élő alagúton a FreeRDP maga csatlakozik újra. */
    @Test fun `alagúton is van automatikus újracsatlakozás`() {
        assertTrue("/auto-reconnect" in args(Profile(host = "x", sshTunnelId = "ssh"), end = "127.0.0.1" to 40001))
    }

    @Test fun `újrapróbálni csak hálózati hiba után érdemes`() {
        for (c in listOf(0x20006, 0x2000D, 0x2001C)) assertTrue("%x".format(c), RdpErrors.isNetwork(c))
        for (c in listOf(0, 0x1000C, 0x10005, 0x20014, 0x2000B)) assertFalse("%x".format(c), RdpErrors.isNetwork(c))
    }

    @Test fun `az IPv6-cím nem keveredik a porttal`() {
        val a = args(Profile(host = "fe80::1", rdp = RdpOptions(gatewayHost = "fd00::2")))
        assertTrue(a.containsAll(listOf("/v:[fe80::1]", "/port:3389")))
        assertTrue(a.first { it.startsWith("/gateway") }.startsWith("/gateway:g:[fd00::2]:443"))
        assertTrue("/v:[fe80::1]" in args(Profile(host = "[fe80::1]")))
    }

    @Test fun `a kiosztás bejelentése`() {
        fun kbd(layout: Int) = RdpArgs.build(Profile(host = "x"), login, DisplaySize(800, 600, 100), "t", null, keyboardLayout = layout).single { it.startsWith("/kbd") }
        assertEquals("/kbd:layout:0x40e,unicode:on", kbd(0x40E))
        assertEquals("/kbd:unicode:on", kbd(0))
    }

    @Test fun `skálázás a legközelebbi eszközértékkel`() {
        val a = args(size = DisplaySize(2400, 1080, 175))
        assertTrue("/scale-desktop:175" in a); assertTrue("/scale-device:140" in a)
    }

    @Test fun `erőforrások és biztonság`() {
        val a = args(Profile(host = "x", clipboard = false, autoReconnect = false, rdp = RdpOptions(security = SecurityMode.NLA, sound = SoundMode.OFF, microphone = true, printer = true, adminSession = true, h264 = false)), drive = "/tárhely/M")
        assertTrue(a.containsAll(listOf("/sec:nla", "/audio-mode:2", "/microphone", "/admin", "/drive:Telefon,/tárhely/M", "-clipboard", "/gfx:RFX,progressive")))
        assertTrue(a.any { it.startsWith("/printer:") }); assertFalse("/sound" in a); assertFalse("/auto-reconnect" in a)
    }

    @Test fun `16 bites színmélységhez nincs GFX`() = assertTrue(args(Profile(host = "x", display = DisplayOptions(colorDepth = 16))).none { it.startsWith("/gfx") })

    @Test fun `az átjáró örökli a belépést, a különleges jelek védettek`() {
        val a = args(Profile(host = "x", rdp = RdpOptions(gatewayHost = "atjaro")))
        assertEquals("/gateway:g:atjaro:443,u:anna,d:CEG,p:ti\\,to\\\"k", a.first { it.startsWith("/gateway") })
        val b = args(Profile(host = "x", rdp = RdpOptions(gatewayHost = "atjaro", gatewayUser = "masik")))
        assertEquals("más felhasználóhoz nem küldhetjük a gép jelszavát", "/gateway:g:atjaro:443,u:masik", b.first { it.startsWith("/gateway") })
    }

    @Test fun `tartomány a felhasználónévből`() {
        assertEquals("anna" to "CEG", RdpArgs.splitUser("CEG\\anna", ""))
        assertEquals("CEG\\anna" to "MAS", RdpArgs.splitUser("CEG\\anna", "MAS"))
        assertEquals("anna@ceg.hu" to "", RdpArgs.splitUser("anna@ceg.hu", ""))
    }

    @Test fun `hibakódok`() {
        assertNull(RdpErrors.message(0x1000C, ""))
        assertTrue(RdpErrors.isBadLogin(0x20014)); assertFalse(RdpErrors.isBadLogin(0x20006)); assertTrue(RdpErrors.isCancelled(0x2000B))
        assertTrue(RdpErrors.message(0x20006, "")!!.contains("nem érhető el"))
        assertTrue(RdpErrors.message(0x99999, "").orEmpty().contains("0x00099999"))
    }

    @Test fun `görgetés feldarabolása`() {
        assertEquals(listOf(120), RdpSession.wheelSteps(120))
        assertEquals(listOf(-240, -240, -20), RdpSession.wheelSteps(-500))
        assertEquals(emptyList<Int>(), RdpSession.wheelSteps(0))
    }

    @Test fun `kért felbontás`() {
        assertEquals(DisplaySize(1600, 720, 100), DisplaySize.of(DisplayOptions(scalePercent = 150), 2400, 1080))
        assertEquals(DisplaySize(2400, 1080, 200), DisplaySize.of(DisplayOptions(scalePercent = 200, serverScaling = true), 2401, 1081))
        assertEquals(DisplaySize(1364, 768, 100), DisplaySize.of(DisplayOptions(mode = hu.tavasztal.data.ResolutionMode.FIXED, width = 1366, height = 768), 1, 1))
        assertEquals(320, DisplaySize.of(DisplayOptions(), 10, 10).width)
        // Nagy tábla több monitorral: az Android a 100 MB-nál nagyobb képtől leállna.
        val d = DisplaySize.of(DisplayOptions(monitors = 4), 3200, 2136)
        assertTrue("$d", d.width.toLong() * d.height * 4 <= DisplaySize.MAX_PIXELS && DisplaySize.drawable(d.width * 4, d.height))
        assertEquals("az arány megmarad", 3200.0 / 2136, d.width.toDouble() / d.height, 0.01)
        assertFalse(DisplaySize.drawable(8192, 8192))
    }
}
