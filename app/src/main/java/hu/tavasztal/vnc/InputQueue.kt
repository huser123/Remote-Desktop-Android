package hu.tavasztal.vnc

/**
 * Egér- és billentyűesemények sora. Az egymás utáni, azonos gombállású mozgásokat összevonja, így lassú
 * hálózaton sem gyűlik fel a késés; kattintás és billentyű soha nem vész el.
 */
internal class InputQueue(private val send: (Event) -> Boolean) {
    sealed interface Event {
        data class Pointer(val x: Int, val y: Int, val buttons: Int) : Event
        data class Key(val keysym: Int, val down: Boolean) : Event
    }

    private val lock = Object()
    private val queue = ArrayDeque<Event>()
    private var closed = false
    private var thread: Thread? = null

    fun add(e: Event) = synchronized(lock) {
        if (closed) return@synchronized
        val last = queue.lastOrNull()
        // Csak akkor cserélhető a sor vége, ha előtte is ugyanez a gombállás ment: így a lenyomás helye megmarad.
        val before = if (queue.size >= 2) queue[queue.size - 2] else null
        if (e is Event.Pointer && last is Event.Pointer && last.buttons == e.buttons && before is Event.Pointer && before.buttons == e.buttons) {
            queue[queue.size - 1] = e
        } else queue.addLast(e)
        lock.notifyAll()
    }

    fun start() {
        thread = Thread({
            while (true) {
                val e = synchronized(lock) {
                    while (queue.isEmpty() && !closed) lock.wait()
                    if (closed) return@Thread
                    queue.removeFirst()
                }
                if (!send(e)) return@Thread
            }
        }, "vnc-bemenet").also { it.start() }
    }

    /** Megvárja a futó küldést; utána a natív példány biztonsággal felszabadítható. */
    fun close() {
        synchronized(lock) { closed = true; queue.clear(); lock.notifyAll() }
        thread?.join()
    }
}
