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
class KeyboardController(private val sink: KeySink) {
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

    /** Egy teljes leütés az éppen aktív módosítókkal. */
    fun press(key: RemoteKey, extra: Set<RemoteKey> = emptySet()) {
        val held = MODIFIERS.filter { it in active || it in extra }
        chord(held + key)
        releaseOnce()
    }

    /** Sorban lenyomja, majd fordított sorrendben felengedi a billentyűket. */
    fun chord(keys: List<RemoteKey>) {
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
        val MODIFIERS = listOf(RemoteKey.CTRL, RemoteKey.ALT, RemoteKey.SHIFT, RemoteKey.WIN)
    }
}
