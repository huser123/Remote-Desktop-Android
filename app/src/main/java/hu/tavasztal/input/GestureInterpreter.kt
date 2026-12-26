package hu.tavasztal.input

import hu.tavasztal.data.TouchMode
import kotlin.math.abs
import kotlin.math.hypot

object MouseButton { const val LEFT = 1; const val RIGHT = 2; const val MIDDLE = 4 }

/** A felismert mozdulatok címzettje; a koordináták nézet-képpontok. */
interface GestureSink {
    fun cursorTo(x: Float, y: Float)
    fun cursorBy(dx: Float, dy: Float)
    fun button(button: Int, down: Boolean)
    /** Ujjmozgás görgetés közben, képpontban. */
    fun scroll(dx: Float, dy: Float)
    fun pan(dx: Float, dy: Float)
    fun zoom(factor: Float, x: Float, y: Float)
    fun haptic()
    fun threeFingerSwipe(up: Boolean)
}

/** Késleltetett műveletek; a nézetben Handler, tesztben kézi óra. */
interface GestureTimer {
    fun schedule(delayMs: Long, action: () -> Unit): Any
    fun cancel(token: Any)
}

/**
 * Érintésből egér.
 *
 * Mindkét módban: koppintás = bal kattintás; hosszan nyomás = jobb kattintás, ha közben elindul az ujj, akkor húzás;
 * két ujj koppintás = jobb kattintás, két ujj húzás = görgetés, csippentés = nagyítás;
 * három ujj koppintás = középső gomb, három ujj fel/le = billentyűzet.
 * Közvetlen módban egy ujj húzása a képet mozgatja, trackpad módban a mutatót (koppintás-majd-húzás: vonszolás).
 */
class GestureInterpreter(
    private val sink: GestureSink,
    private val timer: GestureTimer,
    density: Float,
    var mode: TouchMode = TouchMode.TRACKPAD,
    private val longPressMs: Long = LONG_PRESS,
) {
    private val slop = 9f * density
    private val pinchSlop = 22f * density
    private val sameSpot = 28f * density

    private enum class S { IDLE, PENDING, MOVING, HELD, DRAGGING, MULTI, SCROLLING, PINCHING, THREE, DONE }

    private class P(val startX: Float, val startY: Float) { var x = startX; var y = startY }

    private val pointers = LinkedHashMap<Int, P>()
    private var state = S.IDLE
    private var downAt = 0L
    private var lastX = 0f; private var lastY = 0f
    private var startDist = 0f; private var lastDist = 0f
    private var longPress: Any? = null
    private var tapRelease: Any? = null
    private var tapHeld = false      // trackpad: a koppintás bal gombja még lenyomva
    private var secondTap = false
    private var lastTapAt = -1000L; private var lastTapX = 0f; private var lastTapY = 0f

    fun down(id: Int, x: Float, y: Float, time: Long) {
        pointers[id] = P(x, y)
        when (pointers.size) {
            1 -> {
                state = S.PENDING
                downAt = time; lastX = x; lastY = y
                secondTap = false
                tapRelease?.let { timer.cancel(it); tapRelease = null; secondTap = tapHeld }
                longPress = timer.schedule(longPressMs) { onLongPress() }
            }
            2 -> if (state == S.PENDING || state == S.MOVING) {
                cancelLongPress(); releaseTap()
                state = S.MULTI
                startDist = distance(); lastDist = startDist
                centroid { cx, cy -> lastX = cx; lastY = cy }
            }
            3 -> if (state == S.MULTI || state == S.SCROLLING || state == S.PINCHING) {
                if (state == S.MULTI) state = S.THREE
                // Görgetés és csippentés közben is új súlyponttól számolunk, különben a kép az új ujj felé ugrana.
                centroid { cx, cy -> lastX = cx; lastY = cy }
            }
            else -> { finishDrag(); state = S.DONE }
        }
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return
        p.x = x; p.y = y
    }

    /** Az összes ujj új helyzete után egyszer hívandó. */
    fun moved() {
        if (pointers.isEmpty()) return
        when (state) {
            S.PENDING -> {
                val p = pointers.values.first()
                if (hypot(p.x - p.startX, p.y - p.startY) < slop) return
                cancelLongPress()
                if (secondTap && mode == TouchMode.TRACKPAD) state = S.DRAGGING // a gomb a koppintás óta lent van
                else { releaseTap(); state = S.MOVING }
                lastX = p.x; lastY = p.y
            }
            S.MOVING -> follow { dx, dy, _, _ -> if (mode == TouchMode.TRACKPAD) sink.cursorBy(dx, dy) else sink.pan(dx, dy) }
            S.HELD -> {
                val p = pointers.values.first()
                if (hypot(p.x - p.startX, p.y - p.startY) < slop) return
                sink.button(MouseButton.LEFT, true)
                state = S.DRAGGING
                follow { dx, dy, x, y -> if (mode == TouchMode.TRACKPAD) sink.cursorBy(dx, dy) else sink.cursorTo(x, y) }
            }
            S.DRAGGING -> follow { dx, dy, x, y -> if (mode == TouchMode.TRACKPAD) sink.cursorBy(dx, dy) else sink.cursorTo(x, y) }
            S.MULTI -> {
                val d = distance()
                centroid { cx, cy ->
                    if (abs(d - startDist) > pinchSlop) { state = S.PINCHING; lastDist = d; lastX = cx; lastY = cy }
                    else if (hypot(cx - lastX, cy - lastY) > slop) { state = S.SCROLLING; lastX = cx; lastY = cy }
                }
            }
            S.SCROLLING -> centroid { cx, cy -> sink.scroll(cx - lastX, cy - lastY); lastX = cx; lastY = cy }
            S.PINCHING -> centroid { cx, cy ->
                val d = distance()
                sink.pan(cx - lastX, cy - lastY)
                if (lastDist > 0f && d > 0f) sink.zoom(d / lastDist, cx, cy)
                lastDist = d; lastX = cx; lastY = cy
            }
            S.THREE -> centroid { _, cy ->
                if (abs(cy - lastY) > slop * 5) { sink.threeFingerSwipe(cy < lastY); state = S.DONE }
            }
            S.IDLE, S.DONE -> Unit
        }
    }

    fun up(id: Int, time: Long) {
        val p = pointers.remove(id) ?: return
        val quick = time - downAt < TAP_MAX
        when (state) {
            S.PENDING -> { cancelLongPress(); if (time - downAt < longPressMs) tap(p.x, p.y, time) else releaseTap(); state = S.IDLE }
            S.HELD -> { click(MouseButton.RIGHT); state = S.IDLE }
            S.DRAGGING -> { finishDrag(); state = S.IDLE }
            S.MULTI -> {
                if (quick) { if (mode == TouchMode.DIRECT) sink.cursorTo(p.startX, p.startY); click(MouseButton.RIGHT) }
                state = S.DONE
            }
            S.THREE -> { if (quick) click(MouseButton.MIDDLE); state = S.DONE }
            else -> if (pointers.isNotEmpty()) state = S.DONE
        }
        if (pointers.isEmpty()) state = S.IDLE
    }

    fun cancel() {
        cancelLongPress(); finishDrag(); releaseTap()
        pointers.clear(); state = S.IDLE
    }

    private fun tap(x: Float, y: Float, time: Long) {
        if (mode == TouchMode.DIRECT) {
            // Dupla koppintásnál a második is pontosan ugyanoda menjen, különben a gép két külön kattintásnak látja.
            val again = time - lastTapAt < DOUBLE_TAP && hypot(x - lastTapX, y - lastTapY) < sameSpot
            if (!again) { lastTapX = x; lastTapY = y }
            sink.cursorTo(lastTapX, lastTapY)
            click(MouseButton.LEFT)
            lastTapAt = time
        } else if (secondTap) {
            releaseTap()
            click(MouseButton.LEFT)
        } else {
            sink.button(MouseButton.LEFT, true)
            tapHeld = true
            tapRelease = timer.schedule(TAP_DRAG) { tapRelease = null; releaseTap() }
        }
    }

    private fun onLongPress() {
        longPress = null
        if (state != S.PENDING) return
        releaseTap()
        val p = pointers.values.first()
        if (mode == TouchMode.DIRECT) sink.cursorTo(p.startX, p.startY)
        sink.haptic()
        state = S.HELD
    }

    private fun click(button: Int) { sink.button(button, true); sink.button(button, false) }

    private fun releaseTap() {
        tapRelease?.let { timer.cancel(it); tapRelease = null }
        if (tapHeld) { tapHeld = false; sink.button(MouseButton.LEFT, false) }
    }

    private fun finishDrag() {
        if (state == S.DRAGGING) { tapHeld = false; sink.button(MouseButton.LEFT, false) }
    }

    private fun cancelLongPress() { longPress?.let(timer::cancel); longPress = null }

    private inline fun follow(block: (Float, Float, Float, Float) -> Unit) {
        val p = pointers.values.first()
        val dx = p.x - lastX; val dy = p.y - lastY
        if (dx == 0f && dy == 0f) return
        lastX = p.x; lastY = p.y
        block(dx, dy, p.x, p.y)
    }

    private inline fun centroid(block: (Float, Float) -> Unit) {
        var sx = 0f; var sy = 0f
        for (p in pointers.values) { sx += p.x; sy += p.y }
        block(sx / pointers.size, sy / pointers.size)
    }

    private fun distance(): Float {
        val it = pointers.values.iterator()
        val a = it.next(); if (!it.hasNext()) return 0f
        val b = it.next()
        return hypot(a.x - b.x, a.y - b.y)
    }

    companion object {
        const val LONG_PRESS = 450L
        const val TAP_MAX = 350L
        const val TAP_DRAG = 170L
        const val DOUBLE_TAP = 320L
    }
}
