package hu.tavasztal.input

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ide érkeznek a kész billentyűesemények (RDP vagy VNC munkamenet). */
interface KeySink {
    fun key(key: RemoteKey, down: Boolean)
    fun text(text: String)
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
     * Feloldja a távoli gépen beragadt Shiftet és Ctrl-t. Ez ott mástól is maradhat: a KWin (KRdp) például akkor ragasztja be,
     * ha lenyomott Shift mellett újraépül a billentyűkiosztása, és ez új kapcsolatban is megmarad. A szöveget karakterként
     * küldjük, Shift nélkül, ezért magától soha nem oldódna fel: a betűk nagybetűként, a számok jelként érkeznének.
     * A szinkronüzenet és a puszta felengedés hatástalan, csak a teljes leütés segít. Alt és Win nem kerülhet ide,
     * mert egymagában mindkettő menüt nyit. A szünethez kötés miatt folyamatos gépelés közben nem megy ki fölösleges billentyű.
     */
    fun settle() {
        val now = clock()
        val last = lastUse
        lastUse = now
        if (last == null || now - last >= IDLE_MS) for (m in listOf(RemoteKey.SHIFT, RemoteKey.CTRL)) { sink.key(m, true); sink.key(m, false) }
    }

    /** Egy teljes leütés az éppen aktív módosítókkal. */
    fun press(key: RemoteKey, extra: Set<RemoteKey> = emptySet()) {
        val held = MODIFIERS.filter { it in active || it in extra }
        chord(held + key)
        releaseOnce()
    }

    /** Sorban lenyomja, majd fordított sorrendben felengedi a billentyűket. */
    fun chord(keys: List<RemoteKey>) {
        settle()
        keys.forEach { sink.key(it, true) }
        keys.asReversed().forEach { sink.key(it, false) }
    }

    fun type(text: String) {
        val held = active
        // Ctrl/Alt/Win mellett valódi billentyű kell (pl. Ctrl+C), nem karakter.
        if (held.any { it != RemoteKey.SHIFT }) {
            for (c in text) {
                val (key, shift) = RemoteKey.forChar(c) ?: continue
                press(key, if (shift && !c.isLetter()) setOf(RemoteKey.SHIFT) else emptySet())
            }
            return
        }
        settle()
        if (RemoteKey.SHIFT in held) {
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
