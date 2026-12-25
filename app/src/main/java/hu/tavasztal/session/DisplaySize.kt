package hu.tavasztal.session

import hu.tavasztal.data.DisplayOptions
import hu.tavasztal.data.ResolutionMode

/** A kért távoli felbontás a nézet méretéből és a profil beállításaiból. */
data class DisplaySize(val width: Int, val height: Int, val desktopScale: Int) {
    companion object {
        fun of(d: DisplayOptions, viewW: Int, viewH: Int): DisplaySize {
            if (d.mode == ResolutionMode.FIXED) return DisplaySize(align(d.width, 4), align(d.height, 2), 100)
            val scale = d.scalePercent.coerceIn(100, 400)
            return if (d.serverScaling) DisplaySize(align(viewW, 4), align(viewH, 2), scale)
            else DisplaySize(align(viewW * 100 / scale, 4), align(viewH * 100 / scale, 2), 100)
        }

        /** Egyes kiszolgálók csak 4-gyel osztható szélességet és páros magasságot fogadnak el. */
        private fun align(v: Int, to: Int) = v.coerceIn(320, 8192) / to * to
    }
}
