package hu.tavasztal.rdp

import hu.tavasztal.input.KeyLayout
import hu.tavasztal.input.KeyLayoutTables
import hu.tavasztal.input.RemoteKey
import hu.tavasztal.input.Unstick
import hu.tavasztal.rdp.RdpKeys.Part
import hu.tavasztal.rdp.RdpServerKind.LAYOUT_BOUND
import hu.tavasztal.rdp.RdpServerKind.UNIX
import hu.tavasztal.rdp.RdpServerKind.WINDOWS
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A várt értékek valódi kiszolgálókon mért viselkedést rögzítenek (KRdp 6.8, xrdp 0.10). */
class RdpKeysTest {
    private val hu = KeyLayout.of(0x40E)
    private fun keys(server: RdpServerKind, layout: KeyLayout = hu, unicode: Boolean = true) = RdpKeys(server, layout, unicode)

    private fun List<RdpKeyEvent>.show() = joinToString(" ") {
        when (it) {
            is RdpKeyEvent.Vk -> (if (it.down) "+" else "-") + "vk%X".format(it.vk)
            is RdpKeyEvent.Scan -> (if (it.down) "+" else "-") + when (it.prefix) { RdpKeyEvent.E0 -> "E0:"; RdpKeyEvent.E1 -> "E1:"; else -> "" } + "%02X".format(it.code)
            is RdpKeyEvent.Unicode -> (if (it.down) "+" else "-") + "u%04X".format(it.unit)
        }
    }

    @Test fun `kiszolgálófajta felismerése`() {
        assertEquals("KRdp", UNIX, RdpServerKind.of("4|524304|1"))
        assertEquals("xrdp", LAYOUT_BOUND, RdpServerKind.of("1|524292|0"))
        assertEquals("Windows 7 NLA-val", WINDOWS, RdpServerKind.of("1|524292|1"))
        assertEquals("Windows 11", WINDOWS, RdpServerKind.of("1|524304|1"))
        assertEquals("Windows 11 NLA nélkül", WINDOWS, RdpServerKind.of("1|524304|0"))
        for (s in listOf("", "|", "x|y|z")) assertEquals(s, WINDOWS, RdpServerKind.of(s))
        assertEquals(Unstick.TAP_COMPOSE, UNIX.unstick); assertEquals(Unstick.RELEASE, WINDOWS.unstick); assertEquals(Unstick.RELEASE, LAYOUT_BOUND.unstick)
    }

    @Test fun `a Pause mindenhol a kiszolgáló által értett kódot kapja`() {
        assertEquals("+E0:46", keys(UNIX).key(RemoteKey.PAUSE, true).show())
        assertEquals("-E0:46", keys(UNIX).key(RemoteKey.PAUSE, false).show())
        for (s in listOf(WINDOWS, LAYOUT_BOUND)) {
            assertEquals("+E1:1D +45", keys(s).key(RemoteKey.PAUSE, true).show())
            assertEquals("-E1:1D -45", keys(s).key(RemoteKey.PAUSE, false).show())
        }
    }

    @Test fun `Ctrl+Pause Windowson Break`() {
        val k = keys(WINDOWS)
        k.key(RemoteKey.CTRL, true); assertEquals("+E0:46", k.key(RemoteKey.PAUSE, true).show())
        k.key(RemoteKey.CTRL, false); assertEquals("+E1:1D +45", k.key(RemoteKey.PAUSE, true).show())
    }

    @Test fun `Ctrl+Z magyar kiosztáson is a Z gombja`() {
        assertEquals("magyar kiosztáson a Z az amerikai Y helyén van", "+15", keys(WINDOWS).char('z', true).show())
        assertEquals("+2C", keys(WINDOWS, KeyLayout.UNDECLARED).char('z', true).show())
        assertEquals("+15", keys(LAYOUT_BOUND).key(RemoteKey.Z, true).show())
        assertEquals("a KRdp maga keresi meg a jelet", "+u007A", keys(UNIX).key(RemoteKey.Z, true).show())
    }

    @Test fun `gyorsbillentyűk jelei`() {
        val w = keys(WINDOWS)
        assertEquals("+4E", w.char('+', true).show())
        assertEquals("-4E", w.char('+', false).show())
        assertEquals("magyar kiosztáson a 0 az 1 előtt van", "+29", w.char('0', true).show())
        assertEquals("francia kiosztáson a szám Shift nélkül megy", "+02", keys(WINDOWS, KeyLayout.of(0x40C)).char('1', true).show())
        // Shiftet igénylő jel: a módosító a jel előtt le, utána fel.
        assertEquals("+vk${"%X".format(RemoteKey.SHIFT.vk)} +05", w.char('!', true).show())
        assertEquals("-05 -vk${"%X".format(RemoteKey.SHIFT.vk)}", w.char('!', false).show())
        assertEquals("", w.char('漢', true).show())
    }

    @Test fun `mai Windowsra minden karakterként megy`() {
        assertEquals(listOf("+u0061 -u0061 +uD83D -uD83D +uDE00 -uDE00"), keys(WINDOWS).text("a😀").map { (it as Part.Keys).events.show() })
    }

    @Test fun `KRdp-re az emodzsi beillesztéssel megy, sorrendben`() {
        val parts = keys(UNIX).text("a😀👍🏽b")
        assertEquals(3, parts.size)
        assertEquals("+u0061 -u0061", (parts[0] as Part.Keys).events.show())
        assertEquals(Part.Paste("😀👍🏽"), parts[1])
        assertEquals("+u0062 -u0062", (parts[2] as Part.Keys).events.show())
        assertEquals("+u0171 -u0171", (keys(UNIX).text("ű").single() as Part.Keys).events.show())
    }

    @Test fun `xrdp-re a kiosztásból hiányzó jel is beillesztéssel megy`() {
        assertEquals(1, keys(LAYOUT_BOUND).text("árvíztűrő 1+1=2 @€").size)
        assertEquals(Part.Paste("漢"), keys(LAYOUT_BOUND).text("漢").single())
        assertEquals(Part.Paste("ő"), keys(LAYOUT_BOUND, KeyLayout.UNDECLARED).text("ő").single())
    }

    @Test fun `karakterküldés nélkül is a kiosztás gombjai mennek`() {
        val e = (keys(WINDOWS, unicode = false).text("zA").single() as Part.Keys).events.show()
        val shift = "vk%X".format(RemoteKey.SHIFT.vk)
        assertEquals("+15 -15 +$shift +1E -1E -$shift", e)
    }

    @Test fun `sorvége és tabulátor egyetlen gomb`() {
        val enter = "vk%X".format(RemoteKey.ENTER.vk)
        for (s in listOf("\n", "\r\n", "\r")) assertEquals("+$enter -$enter", (keys(UNIX).text(s).single() as Part.Keys).events.show())
    }

    @Test fun `összetartozó emodzsik egyben maradnak`() {
        assertEquals(listOf("👨‍👩‍👧", "🇭🇺", "🇩🇪", "❤️", "a", "👍🏽", "1️⃣"), RdpKeys.clusters("👨‍👩‍👧🇭🇺🇩🇪❤️a👍🏽1️⃣"))
        assertEquals(emptyList<String>(), RdpKeys.clusters(""))
    }

    @Test fun `kiosztás a telefon nyelvéből`() {
        assertEquals(0x40E, KeyLayout.forLocale(Locale.forLanguageTag("hu-HU")).id)
        assertEquals(0x807, KeyLayout.forLocale(Locale.forLanguageTag("de-CH")).id)
        assertEquals(0x409, KeyLayout.forLocale(Locale.US).id)
        assertEquals(0, KeyLayout.forLocale(Locale.forLanguageTag("ru")).id)
        assertEquals(0, KeyLayout.of(0x9999).id)
        assertEquals(KeyLayout.Stroke(0x15, 0), hu.stroke('z')); assertEquals(KeyLayout.Stroke(0x2F, 2), hu.stroke('@'))
        assertNull(hu.stroke('漢'))
        for (id in KeyLayoutTables.TABLES.keys) for (c in 'a'..'z') assertTrue("$id: $c", KeyLayout.of(id).stroke(c) != null)
    }

    @Test fun `beillesztés alatt a többi leütés sorban vár`() {
        val worker = Executors.newSingleThreadExecutor()
        val log = java.util.Collections.synchronizedList(mutableListOf<String>())
        val go = CountDownLatch(1); val done = CountDownLatch(1); val started = CountDownLatch(1)
        val gate = InputGate(worker) { started.countDown(); go.await(); log += it }
        gate.send { log += "a" }
        gate.paste("😀"); started.await()
        gate.send { log += "b" }
        gate.paste("👍"); gate.paste("🏽"); gate.paste("❤️")
        gate.hold { log += "visszaállítás" }
        gate.send { log += "c"; done.countDown() }
        assertEquals("a hívó szál közben nem áll meg", listOf("a"), log.toList())
        go.countDown(); assertTrue(done.await(3, TimeUnit.SECONDS))
        assertEquals("az egymás után várók egyetlen beillesztésbe kerülnek", listOf("a", "😀", "b", "👍🏽❤️", "visszaállítás", "c"), log.toList())
        worker.submit {}.get(); gate.send { log += "d" }
        assertEquals("utána megint azonnal megy", "d", log.last())
        worker.shutdown()
    }

    @Test fun `bontáskor a várakozó leütések elvesznek`() {
        val worker = Executors.newSingleThreadExecutor()
        val log = java.util.Collections.synchronizedList(mutableListOf<String>())
        val go = CountDownLatch(1); val started = CountDownLatch(1)
        val gate = InputGate(worker) { started.countDown(); go.await(); error("hiba beillesztés közben") }
        gate.paste("😀")
        started.await(); gate.send { log += "régi" }; gate.clear(); go.countDown()
        worker.submit {}.get(); gate.send { log += "új" }
        assertEquals(listOf("új"), log.toList())
        worker.shutdown()
    }
}
