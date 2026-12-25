package hu.tavasztal.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportTest {
    private fun vp(rw: Int = 1600, rh: Int = 900, vw: Int = 800, vh: Int = 600) = Viewport().apply { setRemote(rw, rh); setView(vw, vh) }

    @Test fun `illesztéskor a teljes kép középen látszik`() {
        val v = vp()
        assertEquals(0.5f, v.scale, 1e-4f)
        assertEquals(0f, v.offsetX, 1e-3f)
        assertEquals(75f, v.offsetY, 1e-3f)
        assertFalse(v.isZoomed)
    }

    @Test fun `a nagyítás a fókuszpontot helyben hagyja`() {
        val v = vp()
        val x = v.toRemoteX(300f); val y = v.toRemoteY(300f)
        v.zoomBy(4f, 300f, 300f)
        assertTrue(v.isZoomed)
        assertEquals(x.toFloat(), v.toRemoteX(300f).toFloat(), 1f)
        assertEquals(y.toFloat(), v.toRemoteY(300f).toFloat(), 1f)
    }

    @Test fun `nem lehet a képen kívülre húzni és a teljes képnél kisebbre zsugorítani`() {
        val v = vp()
        v.zoomBy(3f, 0f, 0f); v.panBy(5000f, 5000f)
        assertEquals(0f, v.offsetX, 1e-3f); assertEquals(0f, v.offsetY, 1e-3f)
        v.panBy(-50000f, -50000f)
        assertEquals(1599, v.toRemoteX(799.9f)); assertEquals(899, v.toRemoteY(599.9f))
        v.zoomBy(0.001f, 10f, 10f)
        assertEquals(v.fitScale, v.scale, 1e-5f); assertFalse(v.isZoomed)
    }

    @Test fun `a képen kívüli érintés a szélső képpontra esik`() {
        val v = vp()
        assertEquals(0, v.toRemoteY(-50f)); assertEquals(899, v.toRemoteY(5000f)); assertEquals(1599, v.toRemoteX(9999f))
    }

    @Test fun `a billentyűzet nem kicsinyít, bezárása után visszaáll a teljes kép`() {
        val v = vp()
        v.setView(800, 250, covered = true)
        assertEquals(0.5f, v.scale, 1e-4f)
        v.ensureVisible(800f, 880f, 40f)
        assertTrue(v.toScreenY(880f) <= 250f)
        v.setView(800, 600)
        assertEquals(0.5f, v.scale, 1e-4f); assertEquals(75f, v.offsetY, 1e-3f)
    }

    @Test fun `a mutató mindig látható marad`() {
        val v = vp(); v.zoomBy(4f, 0f, 0f)
        v.ensureVisible(1500f, 850f, 50f)
        assertTrue(v.toScreenX(1500f) in 0f..800f); assertTrue(v.toScreenY(850f) in 0f..600f)
    }

    @Test fun `egy monitor kitölti a nézetet`() {
        val v = vp(3200, 900, 1600, 900)
        v.showRect(1600, 0, 1600, 900)
        assertEquals(1f, v.scale, 1e-4f); assertEquals(1600, v.toRemoteX(0f)); assertEquals(0, v.toRemoteY(0f))
    }

    @Test fun `kép nélkül sem omlik össze`() {
        val v = Viewport(); v.setView(100, 100)
        assertEquals(0, v.toRemoteX(50f)); assertEquals(0, v.toRemoteY(50f))
    }
}
