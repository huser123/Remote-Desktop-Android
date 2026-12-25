package hu.tavasztal.input

import kotlin.math.max
import kotlin.math.min

/** A távoli kép elhelyezése a nézetben: nagyítás és eltolás, mindig a kép határain belül. */
class Viewport {
    var remoteW = 0; private set
    var remoteH = 0; private set
    var viewW = 0; private set
    var viewH = 0; private set
    var scale = 1f; private set
    var offsetX = 0f; private set
    var offsetY = 0f; private set
    private var fitted = true

    val fitScale: Float get() = if (remoteW == 0 || remoteH == 0 || viewW == 0 || viewH == 0) 1f else min(viewW / remoteW.toFloat(), viewH / remoteH.toFloat())
    private val maxScale get() = max(fitScale * 8f, 4f)
    val isZoomed get() = scale > fitScale * 1.01f

    /** Teljes szélesség kitöltése magasságban lefedve is (álló telefonon a fekvő asztal felnagyítva). */
    val coverScale: Float get() = if (remoteW == 0 || remoteH == 0) 1f else max(viewW / remoteW.toFloat(), viewH / remoteH.toFloat())

    fun setRemote(w: Int, h: Int) {
        if (w == remoteW && h == remoteH) return
        remoteW = w; remoteH = h
        fit()
    }

    /** @param covered a billentyűzet takar a nézetből: ilyenkor a nagyítás marad, csak a látható rész lesz kisebb */
    fun setView(w: Int, h: Int, covered: Boolean = false) {
        if (w == viewW && h == viewH) return
        viewW = w; viewH = h
        if (covered && scale > 0f) clamp()
        else if (fitted) fit() else { scale = scale.coerceIn(fitScale, maxScale); clamp() }
    }

    fun fit() { scale = fitScale; offsetX = 0f; offsetY = 0f; fitted = true; clamp() }

    fun zoomTo(target: Float, focusX: Float, focusY: Float) {
        val s = target.coerceIn(fitScale, maxScale)
        val rx = (focusX - offsetX) / scale
        val ry = (focusY - offsetY) / scale
        scale = s
        offsetX = focusX - rx * s
        offsetY = focusY - ry * s
        fitted = !isZoomed
        clamp()
    }

    fun zoomBy(factor: Float, focusX: Float, focusY: Float) = zoomTo(scale * factor, focusX, focusY)

    fun panBy(dx: Float, dy: Float) { offsetX += dx; offsetY += dy; clamp() }

    fun toRemoteX(sx: Float) = ((sx - offsetX) / scale).toInt().coerceIn(0, max(0, remoteW - 1))
    fun toRemoteY(sy: Float) = ((sy - offsetY) / scale).toInt().coerceIn(0, max(0, remoteH - 1))
    fun toScreenX(rx: Float) = rx * scale + offsetX
    fun toScreenY(ry: Float) = ry * scale + offsetY

    /** Úgy tolja a képet, hogy a pont legalább [margin] képpontra legyen a nézet szélétől. */
    fun ensureVisible(rx: Float, ry: Float, margin: Float) {
        val mx = min(margin, viewW / 3f); val my = min(margin, viewH / 3f)
        val sx = toScreenX(rx); val sy = toScreenY(ry)
        if (sx < mx) offsetX += mx - sx else if (sx > viewW - mx) offsetX -= sx - (viewW - mx)
        if (sy < my) offsetY += my - sy else if (sy > viewH - my) offsetY -= sy - (viewH - my)
        clamp()
    }

    /** Egy távoli téglalap (pl. egyetlen monitor) kitöltse a nézetet. */
    fun showRect(x: Int, y: Int, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        scale = min(viewW / w.toFloat(), viewH / h.toFloat()).coerceIn(fitScale, maxScale)
        offsetX = viewW / 2f - (x + w / 2f) * scale
        offsetY = viewH / 2f - (y + h / 2f) * scale
        fitted = !isZoomed
        clamp()
    }

    private fun clamp() {
        val w = remoteW * scale; val h = remoteH * scale
        offsetX = if (w <= viewW) (viewW - w) / 2f else offsetX.coerceIn(viewW - w, 0f)
        offsetY = if (h <= viewH) (viewH - h) / 2f else offsetY.coerceIn(viewH - h, 0f)
    }
}
