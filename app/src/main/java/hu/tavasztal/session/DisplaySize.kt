package hu.tavasztal.session

import hu.tavasztal.data.DisplayOptions
import hu.tavasztal.data.ResolutionMode
import kotlin.math.sqrt

/** A kért távoli felbontás a nézet méretéből és a profil beállításaiból. */
data class DisplaySize(val width: Int, val height: Int, val desktopScale: Int) {
    companion object {
        fun of(d: DisplayOptions, viewW: Int, viewH: Int): DisplaySize {
            val scale = d.scalePercent.coerceIn(100, 400)
            return when {
                d.mode == ResolutionMode.FIXED -> fit(d.width, d.height, 100, d.monitors)
                d.serverScaling -> fit(viewW, viewH, scale, d.monitors)
                else -> fit(viewW * 100 / scale, viewH * 100 / scale, 100, d.monitors)
            }
        }

        private fun fit(w: Int, h: Int, desktopScale: Int, monitors: Int): DisplaySize {
            val pixels = w.toDouble() * h * monitors.coerceAtLeast(1)
            val shrink = if (pixels > MAX_PIXELS) sqrt(MAX_PIXELS / pixels) else 1.0
            return DisplaySize(align((w * shrink).toInt(), 4), align((h * shrink).toInt(), 2), desktopScale)
        }

        /** Az Android 100 MB-nál nagyobb bitképet nem rajzol ki, hanem leállítja az alkalmazást. */
        const val MAX_PIXELS = 25_000_000
        fun drawable(w: Int, h: Int, bytesPerPixel: Int = 4) = w.toLong() * h * bytesPerPixel <= MAX_PIXELS * 4L

        /** Egyes kiszolgálók csak 4-gyel osztható szélességet és páros magasságot fogadnak el. */
        private fun align(v: Int, to: Int) = v.coerceIn(320, 8192) / to * to
    }
}
