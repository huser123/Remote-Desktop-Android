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
    }, clock = { now }).apply { settle() }
    private var now = 0L

    init { log.clear() } // a módosítók első rendezése (StuckModifierTest) itt nem érdekes

    @Test fun `sima gépelés szövegként megy`() { k.type("árvíztűrő"); assertEquals(listOf("\"árvíztűrő\""), log) }

    @Test fun `egyszeri Ctrl a következő betűre szól`() {
        k.toggle(RemoteKey.CTRL); k.type("c"); k.type("c")
        assertEquals(listOf("+CTRL", "+C", "-C", "-CTRL", "\"c\""), log)
        assertEquals(Mod.OFF, k.mods.value[RemoteKey.CTRL])
    }

    @Test fun `rögzített módosító megmarad, harmadik koppintás feloldja`() {
        k.toggle(RemoteKey.ALT); k.toggle(RemoteKey.ALT)
        k.press(RemoteKey.TAB); k.press(RemoteKey.TAB)
        assertEquals(listOf("+ALT", "+TAB", "-TAB", "-ALT", "+ALT", "+TAB", "-TAB", "-ALT"), log)
        k.toggle(RemoteKey.ALT); assertEquals(Mod.OFF, k.mods.value[RemoteKey.ALT])
    }

    @Test fun `módosítóval a jelhez szükséges Shift is lemegy`() {
        k.toggle(RemoteKey.CTRL); k.type("+")
        assertEquals(listOf("+CTRL", "+SHIFT", "+EQUALS", "-EQUALS", "-SHIFT", "-CTRL"), log)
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
        assertEquals(0x01000171, RemoteKey.keysymFor('ű'.code))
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
