package hu.tavasztal.input

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hibajelentés (1.0.0): "csak nagybetűt visz át, szám esetén egyéb karakterek jelennek meg".
 * A kiszolgáló itt a KWin 6.8 (KRdp) mért viselkedését követi: ha lenyomott Shift mellett újraépül a billentyűkiosztás,
 * a Shift a felengedése után is érvényben marad, új kapcsolatban is, és csak egy teljes leütése oldja fel.
 */
class StuckModifierTest {
    private class Server(vararg stuck: RemoteKey) : KeySink {
        private val active = stuck.toMutableSet()
        private val pressed = mutableSetOf<RemoteKey>()
        var screen = ""
        val keys = mutableListOf<String>()

        override fun key(key: RemoteKey, down: Boolean) {
            keys += (if (down) "+" else "-") + key.name
            if (!key.isModifier) return
            // Lenyomás nélküli felengedést a KWin nem vesz figyelembe.
            if (down) { pressed += key; active += key } else if (pressed.remove(key)) active -= key
        }

        override fun text(text: String) {
            screen += if (RemoteKey.CTRL in active) "" else if (RemoteKey.SHIFT in active) text.map { SHIFTED[it] ?: it.uppercaseChar() }.joinToString("") else text
        }

        private companion object { val SHIFTED = mapOf('1' to '\'', '2' to '"', '3' to '+') } // magyar kiosztás
    }

    @Test fun `beragadt Shift mellett is a leütött betűk és számok érkeznek`() {
        val s = Server(RemoteKey.SHIFT)
        val k = KeyboardController(s)
        k.type("a"); k.type("1"); k.type("b2")
        assertEquals("a1b2", s.screen)
    }

    @Test fun `beragadt Ctrl mellett sem parancs lesz a szövegből`() {
        val s = Server(RemoteKey.CTRL)
        KeyboardController(s).type("a1")
        assertEquals("a1", s.screen)
    }

    @Test fun `folyamatos gépelés közben nem megy ki fölösleges billentyű`() {
        var now = 0L
        val s = Server()
        val k = KeyboardController(s) { now }
        val settle = listOf("+SHIFT", "-SHIFT", "+CTRL", "-CTRL")
        k.type("a"); now += 9_000; k.type("b"); now += 9_000; k.press(RemoteKey.ENTER)
        assertEquals(settle + listOf("+ENTER", "-ENTER"), s.keys)
        // Hosszabb szünet vagy új kapcsolat után viszont újra rendezi.
        s.keys.clear(); now += KeyboardController.IDLE_MS; k.type("c"); assertEquals(settle, s.keys)
        s.keys.clear(); k.resync(); k.type("d"); assertEquals(settle, s.keys)
        assertEquals("abcd", s.screen)
    }

    @Test fun `gyorsbillentyű előtt is rendez, és a sorrend ép marad`() {
        val s = Server(RemoteKey.SHIFT)
        KeyboardController(s).chord(listOf(RemoteKey.CTRL, RemoteKey.C))
        assertEquals(listOf("+SHIFT", "-SHIFT", "+CTRL", "-CTRL", "+CTRL", "+C", "-C", "-CTRL"), s.keys)
    }
}
