package hu.tavasztal.vnc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VncSecurityTest {
    @Test fun `csak a tanúsítványos titkosítás igazolja a gépet`() {
        for (x509 in 260..262) assertTrue("$x509", VncSession.verified(intArrayOf(19, x509, 1)))
        for (anonymous in 257..259) assertFalse("$anonymous", VncSession.verified(intArrayOf(19, anonymous, 1)))
        assertFalse("titkosítás nélkül", VncSession.verified(intArrayOf(2, 0, 0)))
        assertFalse("titkosítás nélkül az altípus sem számít", VncSession.verified(intArrayOf(19, 261, 0)))
    }

    @Test fun `hibás belépés felismerése`() {
        for (s in listOf("Authentication failure", "VNC authentication failed", "password check failed!", "Too many security failures")) assertTrue(s, VncSession.isAuthFailure(s))
        assertFalse(VncSession.isAuthFailure("Connection reset by peer"))
    }
}
