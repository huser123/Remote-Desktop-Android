package hu.tavasztal.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hibajelentés (1.0.0): "csak nagybetűt visz át, szám esetén egyéb karakterek jelennek meg"; az 1.1.0 ugyanezt AltGr, Alt és Win
 * esetén nem oldotta fel. A kiszolgáló itt a KWin 6.8 (KRdp) mért viselkedését követi: ha lenyomott módosító mellett újraépül a
 * billentyűkiosztás, az a felengedése után is érvényben marad, új kapcsolatban is, és csak egy teljes leütése oldja fel.
 */
class StuckModifierTest {
    /** @param needsTap a KWin a lenyomás nélküli felengedést nem veszi figyelembe; a Windows és az xrdp igen */
    private class Server(vararg stuck: RemoteKey, private val needsTap: Boolean = true, override val unstick: Unstick = Unstick.TAP_COMPOSE) : KeySink {
        private val active = stuck.toMutableSet()
        private val pressed = mutableSetOf<RemoteKey>()
        private var alone: RemoteKey? = stuck.lastOrNull()
        private var compose = false
        var screen = ""
        val keys = mutableListOf<String>()
        /** Amit a felhasználó nem kért: menüsor, Start menü. */
        val sideEffects = mutableListOf<String>()

        override fun key(key: RemoteKey, down: Boolean) {
            keys += (if (down) "+" else "-") + key.name
            if (down) { alone = key; if (key == RemoteKey.ALT_GR) compose = unstick == Unstick.TAP_COMPOSE else if (!key.isModifier) compose = false }
            else if (alone == key && key in active && (key in pressed || !needsTap)) {
                if (key == RemoteKey.ALT) sideEffects += "menüsor"
                if (key == RemoteKey.WIN) sideEffects += "Start menü"
            }
            if (!key.isModifier) return
            if (down) { pressed += key; active += key } else if (pressed.remove(key) || !needsTap) active -= key
        }

        override fun char(c: Char, down: Boolean) { alone = null; keys += (if (down) "+" else "-") + c }

        override fun text(text: String) {
            var t = text
            if (compose) { t = t.drop(1); compose = false } // a megkezdett sorozat elnyeli a következő jelet
            screen += when {
                active.any { it == RemoteKey.CTRL || it == RemoteKey.ALT || it == RemoteKey.WIN } -> ""
                RemoteKey.ALT_GR in active -> t.map { ALT_GR[it] ?: it }.joinToString("")
                RemoteKey.SHIFT in active -> t.map { SHIFTED[it] ?: it.uppercaseChar() }.joinToString("")
                else -> t
            }
        }

        // magyar kiosztás
        private companion object {
            val SHIFTED = mapOf('1' to '\'', '2' to '"', '3' to '+')
            val ALT_GR = mapOf('a' to 'ä', '1' to '~', 'b' to '{', '2' to 'ˇ')
        }
    }

    private val all = arrayOf(RemoteKey.SHIFT, RemoteKey.CTRL, RemoteKey.ALT, RemoteKey.WIN, RemoteKey.ALT_GR)

    @Test fun `bármelyik beragadt módosító mellett a leütött betűk és számok érkeznek`() {
        for (m in all) {
            for (u in Unstick.entries) {
                val s = Server(m, needsTap = u != Unstick.RELEASE, unstick = u)
                KeyboardController(s).run { type("a"); type("1"); type("b2") }
                assertEquals("$m $u", "a1b2", s.screen)
                assertEquals("$m $u", emptyList<String>(), s.sideEffects)
            }
        }
    }

    @Test fun `mind az öt egyszerre beragadva is feloldódik, minden kiszolgálófajtán`() {
        for (u in Unstick.entries) {
            val s = Server(*all, needsTap = u != Unstick.RELEASE, unstick = u)
            KeyboardController(s).run { type("x"); type("a1b2") }
            assertTrue("$u: ${s.screen}", s.screen.endsWith("a1b2"))
            assertEquals(u.name, emptyList<String>(), s.sideEffects)
        }
    }

    @Test fun `az első betűt a compose billentyűként használt jobb Alt sem nyeli el`() {
        val s = Server(unstick = Unstick.TAP_COMPOSE)
        KeyboardController(s).type("abc")
        assertEquals("abc", s.screen)
    }

    @Test fun `a feloldó sorozat mindent elenged, és a veszélyes gombokat sosem üti le magányosan`() {
        for (u in Unstick.entries) {
            val down = mutableSetOf<RemoteKey>()
            for ((k, d) in u.steps) {
                if (d) assertTrue(down.add(k)) else if (!down.remove(k)) assertEquals("$u: $k", Unstick.RELEASE, u)
                // Shift+Alt és Shift+Ctrl kiosztást vált, a négy együtt az Office gomb.
                assertFalse("$u: $down", RemoteKey.SHIFT in down && down.size > 1)
                assertTrue("$u: $down", down.size <= 2)
            }
            assertTrue(u.name, down.isEmpty())
            assertEquals(u.name, all.toSet(), u.steps.map { it.first }.filter { it.isModifier }.toSet())
        }
        assertEquals("ahol a felengedés is elég, ott csak a maszkot nyomjuk le", listOf(RemoteKey.CTRL to true), Unstick.RELEASE.steps.filter { it.second })
    }

    @Test fun `folyamatos gépelés közben nem megy ki fölösleges billentyű`() {
        var now = 0L
        val s = Server()
        val k = KeyboardController(s) { now }
        val settle = s.unstick.steps.map { (k, d) -> (if (d) "+" else "-") + k.name }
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
        assertEquals(listOf("+CTRL", "+C", "-C", "-CTRL"), s.keys.takeLast(4))
        assertEquals(s.unstick.steps.size + 4, s.keys.size)
        assertEquals("+SHIFT", s.keys.first())
    }
}
