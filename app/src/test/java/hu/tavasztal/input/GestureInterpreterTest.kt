package hu.tavasztal.input

import hu.tavasztal.data.TouchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureInterpreterTest {
    private val log = mutableListOf<String>()
    private var now = 0L
    private val pending = mutableListOf<Triple<Long, Any, () -> Unit>>()

    private val sink = object : GestureSink {
        override fun cursorTo(x: Float, y: Float) { log += "to ${x.toInt()},${y.toInt()}" }
        override fun cursorBy(dx: Float, dy: Float) { log += "by ${dx.toInt()},${dy.toInt()}" }
        override fun button(button: Int, down: Boolean) { log += (if (down) "+" else "-") + button }
        override fun scroll(dx: Float, dy: Float) { log += "scroll ${dx.toInt()},${dy.toInt()}" }
        override fun pan(dx: Float, dy: Float) { log += "pan ${dx.toInt()},${dy.toInt()}" }
        override fun zoom(factor: Float, x: Float, y: Float) { log += if (factor > 1) "zoom+" else "zoom-" }
        override fun haptic() { log += "haptic" }
        override fun threeFingerSwipe(up: Boolean) { log += if (up) "3up" else "3down" }
    }
    private val timer = object : GestureTimer {
        override fun schedule(delayMs: Long, action: () -> Unit): Any = Any().also { pending += Triple(now + delayMs, it, action) }
        override fun cancel(token: Any) { pending.removeAll { it.second === token } }
    }

    private fun g(mode: TouchMode) = GestureInterpreter(sink, timer, 1f, mode)

    private fun pass(ms: Long) {
        now += ms
        while (true) {
            val due = pending.filter { it.first <= now }.minByOrNull { it.first } ?: return
            pending.remove(due); due.third()
        }
    }

    private fun GestureInterpreter.tap(x: Float, y: Float) { down(0, x, y, now); pass(50); up(0, now) }
    private fun GestureInterpreter.to(id: Int, x: Float, y: Float) { move(id, x, y); moved() }
    private fun buttonsBalanced() = (1..4).all { b -> log.count { it == "+$b" } == log.count { it == "-$b" } }

    @Test fun `trackpad koppintás bal kattintás`() {
        g(TouchMode.TRACKPAD).tap(10f, 10f); pass(1000)
        assertEquals(listOf("+1", "-1"), log)
    }

    @Test fun `trackpad dupla koppintás két kattintás`() {
        val g = g(TouchMode.TRACKPAD)
        g.tap(10f, 10f); pass(80); g.tap(10f, 10f); pass(1000)
        assertEquals(listOf("+1", "-1", "+1", "-1"), log)
    }

    @Test fun `trackpad húzás relatív, kattintás nélkül`() {
        val g = g(TouchMode.TRACKPAD)
        g.down(0, 0f, 0f, now); g.to(0, 20f, 0f); g.to(0, 50f, 10f); g.up(0, now + 900)
        assertEquals(listOf("by 30,10"), log)
    }

    @Test fun `trackpad koppintás majd húzás vonszol`() {
        val g = g(TouchMode.TRACKPAD)
        g.tap(0f, 0f); pass(60)
        g.down(0, 0f, 0f, now); g.to(0, 20f, 0f); g.to(0, 60f, 0f); g.up(0, now)
        assertEquals(listOf("+1", "by 40,0", "-1"), log)
    }

    @Test fun `hosszan nyomás jobb kattintás a felengedéskor`() {
        val g = g(TouchMode.TRACKPAD)
        g.down(0, 5f, 5f, now); pass(500); g.up(0, now); pass(1000)
        assertEquals(listOf("haptic", "+2", "-2"), log)
    }

    @Test fun `közvetlen koppintás oda kattint, a dupla ugyanarra a pontra`() {
        val g = g(TouchMode.DIRECT)
        g.tap(100f, 50f); pass(100); g.tap(106f, 53f)
        assertEquals(listOf("to 100,50", "+1", "-1", "to 100,50", "+1", "-1"), log)
    }

    @Test fun `közvetlen húzás a képet mozgatja, hosszan nyomva vonszol`() {
        val g = g(TouchMode.DIRECT)
        g.down(0, 0f, 0f, now); g.to(0, 20f, 0f); g.to(0, 50f, 0f); g.up(0, now)
        assertEquals(listOf("pan 30,0"), log)
        log.clear()
        g.down(0, 0f, 0f, now); pass(500); g.to(0, 40f, 0f); g.to(0, 80f, 5f); g.up(0, now)
        assertEquals(listOf("to 0,0", "haptic", "+1", "to 40,0", "to 80,5", "-1"), log)
    }

    @Test fun `két ujj koppintás jobb kattintás`() {
        val g = g(TouchMode.DIRECT)
        g.down(0, 100f, 100f, now); g.down(1, 160f, 100f, now); pass(80); g.up(1, now); g.up(0, now); pass(1000)
        assertEquals(listOf("to 160,100", "+2", "-2"), log)
    }

    @Test fun `két ujj húzás görget`() {
        val g = g(TouchMode.TRACKPAD)
        g.down(0, 0f, 0f, now); g.down(1, 60f, 0f, now)
        for (y in listOf(20f, 40f, 60f)) { g.move(0, 0f, y); g.move(1, 60f, y); g.moved() }
        g.up(0, now); g.up(1, now); pass(1000)
        assertEquals(listOf("scroll 0,20", "scroll 0,20"), log)
    }

    @Test fun `csippentés nagyít`() {
        val g = g(TouchMode.TRACKPAD)
        g.down(0, 100f, 0f, now); g.down(1, 200f, 0f, now)
        g.move(1, 260f, 0f); g.moved(); g.move(1, 300f, 0f); g.moved()
        g.up(0, now); g.up(1, now); pass(1000)
        assertTrue("zoom+" in log); assertTrue(log.none { it.startsWith("+") || it.startsWith("scroll") })
    }

    @Test fun `görgetés közben letett harmadik ujjtól nem ugrik a kép`() {
        val g = g(TouchMode.TRACKPAD)
        g.down(0, 0f, 0f, now); g.down(1, 60f, 0f, now)
        for (y in listOf(20f, 40f)) { g.move(0, 0f, y); g.move(1, 60f, y); g.moved() }
        log.clear()
        g.down(2, 30f, 640f, now); g.moved()
        assertEquals("a súlypont 200-zal odébb került, de senki nem húzott", emptyList<String>(), log.filter { it != "scroll 0,0" })
        g.up(2, now); g.moved()
        assertEquals(emptyList<String>(), log.filter { it != "scroll 0,0" })
    }

    @Test fun `három ujj koppintás középső gomb, húzás billentyűzet`() {
        val g = g(TouchMode.TRACKPAD)
        repeat(3) { g.down(it, it * 50f, 100f, now) }; repeat(3) { g.up(it, now) }
        assertEquals(listOf("+4", "-4"), log)
        log.clear()
        repeat(3) { g.down(it, it * 50f, 200f, now) }; repeat(3) { g.move(it, it * 50f, 100f) }; g.moved(); repeat(3) { g.up(it, now) }
        assertEquals(listOf("3up"), log)
    }

    @Test fun `megszakításkor nem ragad be gomb`() {
        val g = g(TouchMode.TRACKPAD)
        g.tap(0f, 0f); g.down(0, 0f, 0f, now); g.to(0, 30f, 0f); g.cancel(); pass(1000)
        assertTrue(buttonsBalanced())
        g.down(0, 0f, 0f, now); pass(500); g.to(0, 40f, 0f); g.down(1, 90f, 0f, now); g.up(0, now); g.up(1, now); pass(1000)
        assertTrue("$log", buttonsBalanced())
    }
}
