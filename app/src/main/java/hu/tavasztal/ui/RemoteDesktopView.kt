package hu.tavasztal.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import hu.tavasztal.R
import hu.tavasztal.data.TouchMode
import hu.tavasztal.input.GestureInterpreter
import hu.tavasztal.input.GestureSink
import hu.tavasztal.input.GestureTimer
import hu.tavasztal.input.KeyboardController
import hu.tavasztal.input.MouseButton
import hu.tavasztal.input.RemoteKey
import hu.tavasztal.input.Viewport
import hu.tavasztal.session.CursorShape
import hu.tavasztal.session.RemoteSession
import hu.tavasztal.tr
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A távoli kép megjelenítése (GPU-gyorsított vászon), érintés, egér, hardveres és képernyő-billentyűzet. */
class RemoteDesktopView(context: Context) : View(context), GestureSink {
    var session: RemoteSession? = null
    var keyboard: KeyboardController? = null
    var haptics = true
    var invertScroll = false
    var sensitivity = 1.2f
    var onKeyboardSwipe: ((Boolean) -> Unit)? = null
    /** A nézet magassága billentyűzet nélkül. */
    var fullHeight = 0

    val viewport = Viewport()
    private val density = resources.displayMetrics.density
    private val handler0 = Handler(Looper.getMainLooper())
    private val gestures = GestureInterpreter(this, object : GestureTimer {
        override fun schedule(delayMs: Long, action: () -> Unit): Any = Runnable(action).also { handler0.postDelayed(it, delayMs) }
        override fun cancel(token: Any) = handler0.removeCallbacks(token as Runnable)
    }, density, longPressMs = ViewConfiguration.getLongPressTimeout().toLong())

    private var curX = 0f // a mutató helye távoli képpontban
    private var curY = 0f
    private var buttons = 0
    private var scrollX0 = 0f
    private var scrollY0 = 0f
    private var cursor: CursorShape? = null

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val matrix0 = Matrix()
    private val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val arrowLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 1.2f; strokeJoin = Paint.Join.ROUND }
    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 16f); lineTo(3.8f, 12.4f); lineTo(6.4f, 18.4f); lineTo(8.8f, 17.4f); lineTo(6.2f, 11.6f); lineTo(11.4f, 11.6f); close()
    }

    var touchMode: TouchMode
        get() = gestures.mode
        set(v) { gestures.cancel(); gestures.mode = v }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false // különben fehér fátyol kerülne a távoli képre
        setBackgroundColor(Color.BLACK)
        contentDescription = tr(R.string.remote_desktop)
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
    }

    fun setCursor(c: CursorShape?) { cursor = c; invalidate() }

    /** Új bitkép (új felbontás) érkezett. */
    fun frameChanged() {
        val b = session?.frame?.value ?: return
        val first = viewport.remoteW == 0
        viewport.setRemote(b.width, b.height)
        if (first) { curX = b.width / 2f; curY = b.height / 2f }
        curX = curX.coerceIn(0f, b.width - 1f); curY = curY.coerceIn(0f, b.height - 1f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        viewport.setView(w, h, covered = h < fullHeight * 0.95f)
        if (viewport.remoteW > 0) viewport.ensureVisible(curX, curY, 48 * density)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val b = session?.frame?.value ?: return
        if (b.width != viewport.remoteW || b.height != viewport.remoteH) frameChanged()
        matrix0.setScale(viewport.scale, viewport.scale)
        matrix0.postTranslate(viewport.offsetX, viewport.offsetY)
        // Egész számú nagyításnál a szűrés csak elmosná a képpontokat.
        paint.isFilterBitmap = viewport.scale != viewport.scale.roundToInt().toFloat()
        canvas.drawBitmap(b, matrix0, paint)
        drawCursor(canvas)
    }

    private fun drawCursor(canvas: Canvas) {
        val x = viewport.toScreenX(curX); val y = viewport.toScreenY(curY)
        val c = cursor
        val bmp = c?.bitmap
        canvas.save()
        canvas.translate(x, y)
        if (bmp != null) {
            val s = viewport.scale.coerceAtLeast(density * 0.8f)
            canvas.scale(s, s)
            canvas.drawBitmap(bmp, -c.hotX.toFloat(), -c.hotY.toFloat(), paint.also { it.isFilterBitmap = true })
        } else if (c == null || touchMode == TouchMode.TRACKPAD) {
            // Trackpadnél a kiszolgáló által elrejtett mutató helyén is kell valami, különben vakon mozogna.
            canvas.scale(density * 1.05f, density * 1.05f)
            arrowFill.alpha = if (c == null) 255 else 130
            canvas.drawPath(arrow, arrowFill)
            canvas.drawPath(arrow, arrowLine)
        }
        canvas.restore()
    }

    // ---- GestureSink ----
    override fun cursorTo(x: Float, y: Float) {
        curX = viewport.toRemoteX(x).toFloat(); curY = viewport.toRemoteY(y).toFloat()
        sendPointer(); invalidate()
    }

    override fun cursorBy(dx: Float, dy: Float) {
        // Gyors mozdulatnál enyhe gyorsítás, hogy a képernyő széle egy húzással elérhető legyen.
        val v = hypot(dx, dy) / density
        val k = sensitivity * (1f + (v / 12f).coerceAtMost(1.6f)) / viewport.scale
        curX = (curX + dx * k).coerceIn(0f, (viewport.remoteW - 1).coerceAtLeast(0).toFloat())
        curY = (curY + dy * k).coerceIn(0f, (viewport.remoteH - 1).coerceAtLeast(0).toFloat())
        viewport.ensureVisible(curX, curY, 56 * density)
        sendPointer(); invalidate()
    }

    override fun button(button: Int, down: Boolean) {
        buttons = if (down) buttons or button else buttons and button.inv()
        sendPointer()
    }

    override fun scroll(dx: Float, dy: Float) {
        val unit = 120f / (26f * density) // kb. 26 dp ujjmozgás egy görgőkattanás
        val dir = if (invertScroll) -1 else 1
        scrollY0 += dy * unit * dir; scrollX0 += -dx * unit * dir
        val sy = (scrollY0 / STEP).toInt() * STEP; val sx = (scrollX0 / STEP).toInt() * STEP
        scrollY0 -= sy; scrollX0 -= sx
        if (sx != 0 || sy != 0) session?.wheel(curX.toInt(), curY.toInt(), sx, sy)
    }

    override fun pan(dx: Float, dy: Float) { viewport.panBy(dx, dy); invalidate() }
    override fun zoom(factor: Float, x: Float, y: Float) { viewport.zoomBy(factor, x, y); invalidate() }
    override fun haptic() { if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    override fun threeFingerSwipe(up: Boolean) { onKeyboardSwipe?.invoke(up) }

    private fun sendPointer() { session?.pointer(curX.toInt(), curY.toInt(), buttons) }

    /** Az eszköztár egérgombjai a mutató aktuális helyén. */
    fun click(button: Int) { button(button, true); button(button, false) }

    // ---- érintés és egér ----
    @SuppressLint("ClickableViewAccessibility") // a kattintás a távoli gépnek szól, helyi művelete nincs
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_MOUSE)) return onMouse(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                gestures.down(e.getPointerId(e.actionIndex), e.getX(e.actionIndex), e.getY(e.actionIndex), e.eventTime)
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) gestures.move(e.getPointerId(i), e.getX(i), e.getY(i))
                gestures.moved()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> gestures.up(e.getPointerId(e.actionIndex), e.eventTime)
            MotionEvent.ACTION_CANCEL -> gestures.cancel()
        }
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean =
        if (e.isFromSource(InputDevice.SOURCE_MOUSE)) onMouse(e) else super.onGenericMotionEvent(e)

    /** Bluetooth/USB egér: közvetlen, abszolút pozíció. */
    private fun onMouse(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
            val dir = if (invertScroll) -1 else 1
            session?.wheel(curX.toInt(), curY.toInt(), (e.getAxisValue(MotionEvent.AXIS_HSCROLL) * 120).toInt() * dir, (e.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120).toInt() * dir)
            return true
        }
        curX = viewport.toRemoteX(e.x).toFloat(); curY = viewport.toRemoteY(e.y).toFloat()
        val s = e.buttonState
        var b = 0
        if (s and MotionEvent.BUTTON_PRIMARY != 0) b = b or MouseButton.LEFT
        if (s and MotionEvent.BUTTON_SECONDARY != 0) b = b or MouseButton.RIGHT
        if (s and MotionEvent.BUTTON_TERTIARY != 0) b = b or MouseButton.MIDDLE
        buttons = b
        sendPointer(); invalidate()
        return true
    }

    // ---- billentyűzet ----
    fun showIme() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0)
    }

    val imeVisible: Boolean get() = ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true

    fun hideIme() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(out: EditorInfo): InputConnection {
        // A jelszó-változat kikapcsolja a javaslatokat és a tanulást: a beírt szöveg nem kerül a billentyűzet szótárába.
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        out.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        return RemoteInputConnection(this)
    }

    /**
     * Az összeállítás alatti (composing) szöveget is azonnal elküldi, és csak a különbséget igazítja,
     * így a hangbevitel és a csúsztatós gépelés is működik.
     */
    private inner class RemoteInputConnection(v: View) : BaseInputConnection(v, false) {
        private var composing = ""

        private fun replace(new: String) {
            val common = composing.commonPrefixWith(new).let { if (it.isNotEmpty() && it.last().isHighSurrogate()) it.dropLast(1) else it }
            val drop = composing.substring(common.length)
            repeat(drop.codePointCount(0, drop.length)) { keyboard?.press(RemoteKey.BACKSPACE) }
            new.substring(common.length).takeIf { it.isNotEmpty() }?.let { keyboard?.type(it) }
            composing = new
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean { replace(text.toString()); return true }
        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean { replace(text.toString()); composing = ""; return true }
        override fun finishComposingText(): Boolean { composing = ""; return true }

        override fun deleteSurroundingText(before: Int, after: Int): Boolean {
            repeat(before) { keyboard?.press(RemoteKey.BACKSPACE) }
            repeat(after) { keyboard?.press(RemoteKey.DELETE) }
            return true
        }
        override fun deleteSurroundingTextInCodePoints(before: Int, after: Int) = deleteSurroundingText(before, after)

        override fun performEditorAction(action: Int): Boolean { keyboard?.press(RemoteKey.ENTER); return true }

        override fun sendKeyEvent(e: KeyEvent): Boolean = handleKey(e) || super.sendKeyEvent(e)
    }

    private val textKeys = mutableSetOf<Int>()

    /** A hardveres billentyűzeten lenyomva tartott, valódi billentyűként elküldött gombok. */
    private val held = linkedSetOf<RemoteKey>()

    private fun hardware(key: RemoteKey, down: Boolean) {
        if (down && held.isEmpty()) keyboard?.settle()
        if (down) held += key else held -= key
        session?.key(key, down)
    }

    /** Hardveres billentyűzet és az IME által küldött billentyűk. false: a rendszeré (hangerő, vissza). */
    fun handleKey(e: KeyEvent): Boolean {
        val k = keyboard ?: return false
        if (session == null) return false
        if (e.isSystem && e.keyCode != KeyEvent.KEYCODE_MENU) return false
        if (e.action == KeyEvent.ACTION_MULTIPLE) return false
        val down = e.action == KeyEvent.ACTION_DOWN
        val key = RemoteKey.fromAndroid(e.keyCode)
        // A Shift és az AltGr a karakterben már benne van; a többi módosító valódi billentyűként megy.
        if (key == RemoteKey.SHIFT || key == RemoteKey.ALT_GR) return true
        if (key != null && key.isModifier) { if (e.repeatCount == 0) hardware(key, down); return true }

        val combo = e.isCtrlPressed || e.isMetaPressed || e.metaState and KeyEvent.META_ALT_LEFT_ON != 0
        val ch = e.unicodeChar
        if (!combo && ch != 0 && ch and android.view.KeyCharacterMap.COMBINING_ACCENT == 0 && !Character.isISOControl(ch)) {
            if (down) { textKeys += e.keyCode; k.type(String(Character.toChars(ch))) }
            return true
        }
        if (!down && textKeys.remove(e.keyCode)) return true
        if (key == null) return false
        if (e.device == null || e.deviceId <= 0) { // képernyő-billentyűzettől: a ragadós módosítók is érvényesek
            if (down) k.press(key)
            return true
        }
        val shift = e.isShiftPressed && down
        if (shift) hardware(RemoteKey.SHIFT, true)
        hardware(key, down)
        if (shift) hardware(RemoteKey.SHIFT, false)
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent) = handleKey(event) || super.onKeyDown(keyCode, event)
    override fun onKeyUp(keyCode: Int, event: KeyEvent) = handleKey(event) || super.onKeyUp(keyCode, event)

    fun showMonitor(r: Rect) {
        viewport.showRect(r.left, r.top, r.width(), r.height())
        curX = r.exactCenterX(); curY = r.exactCenterY()
        invalidate()
    }

    /** Fókuszvesztéskor: a lenyomva tartott gombok felengedése már nem érkezik meg hozzánk, így a távoli gépen beragadnának. */
    fun release() {
        gestures.cancel()
        if (buttons != 0) { buttons = 0; sendPointer() }
        held.toList().asReversed().forEach { session?.key(it, false) }
        held.clear()
    }

    private companion object { const val STEP = 30 }
}
