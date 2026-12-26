package hu.tavasztal.input

import android.view.KeyEvent
import hu.tavasztal.input.KeyboardController.Mod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardTest {
    private val log = mutableListOf<String>()
    private val k = KeyboardController(object : KeySink {
        override fun key(key: RemoteKey, down: Boolean) { log += (if (down) "+" else "-") + key.name }
        override fun text(text: String) { log += "\"$text\"" }
        override fun char(c: Char, down: Boolean) { log += (if (down) "+" else "-") + c }
    }, clock = { now }).apply { settle() }
    private var now = 0L

    init { log.clear() } // a módosítók első rendezése (StuckModifierTest) itt nem érdekes

    @Test fun `sima gépelés szövegként megy`() { k.type("árvíztűrő"); assertEquals(listOf("\"árvíztűrő\""), log) }

    @Test fun `egyszeri Ctrl a következő betűre szól`() {
        k.toggle(RemoteKey.CTRL); k.type("c"); k.type("c")
        assertEquals(listOf("+CTRL", "+c", "-c", "-CTRL", "\"c\""), log)
        assertEquals(Mod.OFF, k.mods.value[RemoteKey.CTRL])
    }

    @Test fun `rögzített módosító megmarad, harmadik koppintás feloldja`() {
        k.toggle(RemoteKey.ALT); k.toggle(RemoteKey.ALT)
        k.press(RemoteKey.TAB); k.press(RemoteKey.TAB)
        assertEquals(listOf("+ALT", "+TAB", "-TAB", "-ALT", "+ALT", "+TAB", "-TAB", "-ALT"), log)
        k.toggle(RemoteKey.ALT); assertEquals(Mod.OFF, k.mods.value[RemoteKey.ALT])
    }

    @Test fun `módosítóval a jel megy, nem a helye a billentyűzeten`() {
        k.toggle(RemoteKey.CTRL); k.type("+"); k.toggle(RemoteKey.CTRL); k.toggle(RemoteKey.SHIFT); k.type("Z")
        assertEquals(listOf("+CTRL", "++", "-+", "-CTRL", "+CTRL", "+SHIFT", "+z", "-z", "-SHIFT", "-CTRL"), log)
    }

    @Test fun `egyszeri módosító csak az első jelre szól, a többi szöveg marad`() {
        k.toggle(RemoteKey.ALT); k.type("fájl")
        assertEquals(listOf("+ALT", "+f", "-f", "-ALT", "\"ájl\""), log)
    }

    @Test fun `módosító mellett az emodzsi felei nem mennek ki külön`() {
        k.toggle(RemoteKey.CTRL); k.toggle(RemoteKey.CTRL); k.type("😀")
        assertEquals(emptyList<String>(), log)
    }

    @Test fun `ragadós Shift nagybetűt ad`() { k.toggle(RemoteKey.SHIFT); k.type("á"); assertEquals(listOf("\"Á\""), log) }

    @Test fun `Ctrl Alt Del sorrendje`() {
        k.chord(listOf(RemoteKey.CTRL, RemoteKey.ALT, RemoteKey.DELETE))
        assertEquals(listOf("+CTRL", "+ALT", "+DELETE", "-DELETE", "-ALT", "-CTRL"), log)
    }

    @Test fun `karakterek amerikai kiosztása`() {
        assertEquals(RemoteKey.D2 to true, RemoteKey.forChar('@'))
        assertEquals(RemoteKey.D0 to true, RemoteKey.forChar(')'))
        assertEquals(RemoteKey.Z to true, RemoteKey.forChar('Z'))
        assertEquals(RemoteKey.SLASH to true, RemoteKey.forChar('?'))
        assertNull(RemoteKey.forChar('ű'))
        // Minden nyomtatható ASCII jel gépelhető.
        (0x20..0x7E).forEach { requireNotNull(RemoteKey.forChar(it.toChar())) { "hiányzik: ${it.toChar()}" } }
    }

    @Test fun `keysym átalakítás`() {
        assertEquals('a'.code, RemoteKey.keysymFor('a'.code))
        assertEquals(0xE1, RemoteKey.keysymFor('á'.code))
        // Ahol van régi kód, az kell: a TigerVNC a kiosztásban a Unicode-osat nem találná meg.
        for ((c, k) in mapOf('ő' to 0x1F5, 'Ő' to 0x1D5, 'ű' to 0x1FB, 'Ű' to 0x1DB, 'ł' to 0x1B3, 'Œ' to 0x13BC, '€' to 0x20AC, 'Ж' to 0x6F6, 'ω' to 0x7F9, '„' to 0xAFE))
            assertEquals("$c", k, RemoteKey.keysymFor(c.code))
        assertEquals("nincs régi kódja", 0x010001D2, RemoteKey.keysymFor(0x1D2))
        assertEquals(0x0101F600, RemoteKey.keysymFor(0x1F600))
    }

    @Test fun `Android billentyűkódok`() {
        assertEquals(RemoteKey.A, RemoteKey.fromAndroid(KeyEvent.KEYCODE_A))
        assertEquals(RemoteKey.Z, RemoteKey.fromAndroid(KeyEvent.KEYCODE_Z))
        assertEquals(RemoteKey.D9, RemoteKey.fromAndroid(KeyEvent.KEYCODE_NUMPAD_9))
        assertEquals(RemoteKey.F12, RemoteKey.fromAndroid(KeyEvent.KEYCODE_F12))
        assertNull(RemoteKey.fromAndroid(KeyEvent.KEYCODE_VOLUME_UP))
    }
}
