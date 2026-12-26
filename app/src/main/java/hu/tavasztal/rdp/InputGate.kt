package hu.tavasztal.rdp

import java.util.concurrent.Executor

/**
 * A bemenet sorrendjét őrzi. Alapesetben minden azonnal, a hívó szálán megy ki; amíg viszont egy hosszabb művelet
 * (vágólapos beillesztés) tart a [worker] szálon, minden későbbi esemény sorban megvárja.
 * @param insert a beillesztés; az egymás után várakozó szövegek egyetlen hívásba kerülnek
 */
internal class InputGate(private val worker: Executor, private val insert: (String) -> Unit) {
    private sealed interface Item
    private class Action(val action: () -> Unit) : Item
    private class Text(val text: StringBuilder) : Item

    private val lock = Any()
    private val waiting = ArrayDeque<Item>()
    private var busy = false

    fun send(action: () -> Unit) {
        synchronized(lock) {
            if (busy) { waiting += Action(action); return }
            action()
        }
    }

    /** A [job] a háttérben fut, és csak a befejezése után mehet tovább a többi. */
    fun hold(job: () -> Unit) = enqueue { waiting += Action(job) }

    fun paste(text: String) = enqueue {
        val last = waiting.lastOrNull()
        if (last is Text) last.text.append(text) else waiting += Text(StringBuilder(text))
    }

    /** A kapcsolat megszűnt: ami még várt, már nem mehet ki. */
    fun clear() = synchronized(lock) { waiting.clear() }

    private inline fun enqueue(add: () -> Unit) {
        synchronized(lock) {
            add()
            if (busy) return
            busy = true
        }
        worker.execute(::drain)
    }

    private fun drain() {
        while (true) {
            val next = synchronized(lock) { waiting.removeFirstOrNull().also { if (it == null) busy = false } } ?: return
            // Egy elromlott beillesztés miatt a többi leütés nem akadhat el.
            try {
                when (next) {
                    is Action -> next.action()
                    is Text -> insert(next.text.toString())
                }
            } catch (_: RuntimeException) {
            }
        }
    }
}
