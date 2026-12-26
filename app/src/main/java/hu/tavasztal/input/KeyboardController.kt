package hu.tavasztal.input

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ide érkeznek a kész billentyűesemények (RDP vagy VNC munkamenet). */
interface KeySink {
    fun key(key: RemoteKey, down: Boolean)
    fun text(text: String)
    /** Egy jel gombja lenyomott módosítók mellett (Ctrl+Z, Ctrl++): a jel számít, nem a helye a billentyűzeten. */
    fun char(c: Char, down: Boolean)
    /** Így oldhatók fel a kiszolgálón beragadt módosítók. */
    val unstick: Unstick get() = Unstick.TAP
}

/**
 * A képernyő-billentyűzet ragadós módosítói: egy koppintás a következő billentyűre szól, kettő rögzít, a harmadik felold.
 */
class KeyboardController(private val sink: KeySink, private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    enum class Mod { OFF, ONCE, LOCKED }

    private val _mods = MutableStateFlow(MODIFIERS.associateWith { Mod.OFF })
    val mods: StateFlow<Map<RemoteKey, Mod>> = _mods

    private val active get() = _mods.value.filterValues { it != Mod.OFF }.keys

    fun toggle(key: RemoteKey) {
        require(key in MODIFIERS)
        val next = when (_mods.value.getValue(key)) { Mod.OFF -> Mod.ONCE; Mod.ONCE -> Mod.LOCKED; Mod.LOCKED -> Mod.OFF }
        _mods.value = _mods.value + (key to next)
    }

    fun clear() { _mods.value = MODIFIERS.associateWith { Mod.OFF } }

    private var lastUse: Long? = null

    /** A távoli gép állapota közben megváltozhatott (új kapcsolat, visszatérés a képernyőre): a következő leütés előtt rendezni kell. */
    fun resync() { lastUse = null }

    /**
     * Feloldja a távoli gépen beragadt módosítókat. Ezek ott mástól is maradhatnak: a KWin (KRdp) például akkor ragasztja be
     * őket, ha lenyomott módosító mellett újraépül a billentyűkiosztása, és ez új kapcsolatban is megmarad. A szöveget
     * karakterként küldjük, módosítók nélkül, ezért maguktól soha nem oldódnának fel: Shifttel a betűk nagybetűként, AltGr-rel
     * jelként érkeznének, Ctrl, Alt vagy Win mellett pedig parancs lenne belőlük. A mellékhatás nélküli sorozatot lásd: [Unstick].
     * A szünethez kötés miatt folyamatos gépelés közben nem megy ki fölösleges billentyű.
     */
    fun settle() {
        val now = clock()
        val last = lastUse
        lastUse = now
        if (last == null || now - last >= IDLE_MS) for ((key, down) in sink.unstick.steps) sink.key(key, down)
    }

    /** Egy teljes leütés az éppen aktív módosítókkal. */
    fun press(key: RemoteKey) {
        chord(MODIFIERS.filter { it in active } + key)
        releaseOnce()
    }

    private fun pressChar(c: Char) {
        val held = MODIFIERS.filter { it in active }
        settle()
        held.forEach { sink.key(it, true) }
        sink.char(c, true); sink.char(c, false)
        held.asReversed().forEach { sink.key(it, false) }
        releaseOnce()
    }

    /** Sorban lenyomja, majd fordított sorrendben felengedi a billentyűket. */
    fun chord(keys: List<RemoteKey>) {
        settle()
        keys.forEach { sink.key(it, true) }
        keys.asReversed().forEach { sink.key(it, false) }
    }

    tailrec fun type(text: String) {
        if (text.isEmpty()) return
        // Ctrl/Alt/Win mellett valódi billentyű kell (pl. Ctrl+C), nem karakter. Ha közben az egyszeri módosító elfogy, a többi már szöveg.
        if (active.any { it != RemoteKey.SHIFT }) {
            when (val c = text[0]) {
                '\n' -> press(RemoteKey.ENTER)
                '\t' -> press(RemoteKey.TAB)
                ' ' -> press(RemoteKey.SPACE)
                else -> if (!c.isSurrogate() && !c.isISOControl()) pressChar(c.lowercaseChar())
            }
            return type(text.substring(1))
        }
        settle()
        if (RemoteKey.SHIFT in active) {
            sink.text(text.uppercase())
            releaseOnce()
        } else {
            sink.text(text)
        }
    }

    private fun releaseOnce() {
        if (_mods.value.any { it.value == Mod.ONCE }) _mods.value = _mods.value.mapValues { if (it.value == Mod.ONCE) Mod.OFF else it.value }
    }

    companion object {
        /** Ennyi szünet után számítunk arra, hogy közben más is használta a távoli gépet. */
        const val IDLE_MS = 10_000L
        val MODIFIERS = listOf(RemoteKey.CTRL, RemoteKey.ALT, RemoteKey.SHIFT, RemoteKey.WIN)
    }
}
