package hu.tavasztal.vnc

import org.junit.Assert.assertEquals
import org.junit.Test

class VncTextTest {
    private fun sent(text: String) = VncSession.textKeys(text).joinToString(" ") { (k, down) -> (if (down) "+" else "-") + Integer.toHexString(k) }

    /** TigerVNC, magyar kiosztás: Shift nélküli nagybetűhöz a Caps Lockot kapcsolta be, és utána az ő is Ő lett. */
    @Test fun `nagybetűhöz a Shift is lemegy, a kisbetűhöz nem`() {
        assertEquals("+61 -61 +ffe1 +42 -42 -ffe1 +1f5 -1f5", sent("aBő"))
        assertEquals("+ffe1 +1d5 -1d5 +db -db -ffe1 +31 -31", sent("ŐÛ1"))
    }

    @Test fun `írásjelhez és emodzsihoz nem kell Shift`() {
        assertEquals("+21 -21 +20ac -20ac +101f600 -101f600", sent("!€😀"))
    }

    @Test fun `a szöveg végén a Shift mindig felenged`() = assertEquals("+ffe1 +41 -41 -ffe1", sent("A"))

    @Test fun `sortörés egyetlen Enter`() = assertEquals("+ff0d -ff0d +61 -61", sent("\r\na"))
}
