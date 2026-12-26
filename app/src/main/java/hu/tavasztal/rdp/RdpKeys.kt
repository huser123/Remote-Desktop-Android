package hu.tavasztal.rdp

import hu.tavasztal.input.KeyLayout
import hu.tavasztal.input.RemoteKey
import hu.tavasztal.input.Unstick

/** A kiszolgálók három, billentyűkezelésben eltérő csoportja. */
enum class RdpServerKind(val unstick: Unstick) {
    /** Mai Windows: minden karaktert átvesz, a gyorsbillentyűkhöz viszont gomb kell. */
    WINDOWS(Unstick.RELEASE),
    /** xrdp (és a hitelesítés nélküli Windows 7): a szöveget is a bejelentett kiosztás gombjaira fordítja, a többi jelet eldobja. */
    LAYOUT_BOUND(Unstick.RELEASE),
    /** KRdp, GNOME: a jelet maga keresi meg, módosítók mellett is; a 16 bitnél hosszabb jeleket (emodzsi) elrontja. */
    UNIX(Unstick.TAP_COMPOSE);

    companion object {
        private const val WINDOWS_OS = 1
        private const val VERSION_5_TO_8_1 = 0x00080004L

        /** @param desc az [RdpExt.server] válasza: "operációs rendszer|protokollváltozat|hálózati szintű hitelesítés" */
        fun of(desc: String): RdpServerKind {
            val f = desc.split('|')
            val os = f.getOrNull(0)?.toIntOrNull() ?: return WINDOWS
            val version = f.getOrNull(1)?.toLongOrNull() ?: 0L
            return when {
                os != WINDOWS_OS -> UNIX
                version <= VERSION_5_TO_8_1 && f.getOrNull(2) != "1" -> LAYOUT_BOUND
                else -> WINDOWS
            }
        }
    }
}

/** Egy elküldendő RDP-billentyűesemény. */
sealed interface RdpKeyEvent {
    /** @param vk Windows virtuális kód, a [RemoteKey.EXT] bittel */
    data class Vk(val vk: Int, val down: Boolean) : RdpKeyEvent
    /** @param prefix [E0], [E1] vagy 0 */
    data class Scan(val prefix: Int, val code: Int, val down: Boolean) : RdpKeyEvent
    data class Unicode(val unit: Int, val down: Boolean) : RdpKeyEvent

    companion object {
        const val E0 = 0x0100
        const val E1 = 0x0200
    }
}

/** Billentyűk és szöveg fordítása RDP-eseményekké, a kiszolgáló fajtája és a bejelentett kiosztás szerint. */
class RdpKeys(val server: RdpServerKind, private val layout: KeyLayout, private val unicode: Boolean) {
    private var ctrl = false

    fun key(key: RemoteKey, down: Boolean): List<RdpKeyEvent> {
        if (key == RemoteKey.CTRL) ctrl = down
        val c = key.char
        return when {
            c != null -> char(c, down)
            key == RemoteKey.PAUSE -> pause(down)
            else -> listOf(RdpKeyEvent.Vk(key.vk, down))
        }
    }

    /**
     * A KRdp a Pause-t E0 46-ként várja. A Windows és az xrdp a valódi billentyűzet E1 1D 45 sorozatát (ez KRdp-n a NumLockot
     * kapcsolná), a Ctrl+Pause (Break) kódja viszont Windowson E0 46.
     */
    private fun pause(down: Boolean): List<RdpKeyEvent> =
        if (server == RdpServerKind.UNIX || server == RdpServerKind.WINDOWS && ctrl) listOf(RdpKeyEvent.Scan(RdpKeyEvent.E0, 0x46, down))
        else listOf(RdpKeyEvent.Scan(RdpKeyEvent.E1, 0x1D, down), RdpKeyEvent.Scan(0, 0x45, down))

    /** Egy jel gombja, lenyomott módosítók mellett is. */
    fun char(c: Char, down: Boolean): List<RdpKeyEvent> {
        if (server == RdpServerKind.UNIX && unicode) return listOf(RdpKeyEvent.Unicode(c.code, down))
        val s = layout.stroke(c)
        val pad = NUMPAD[c]
        return when {
            // A számjegy gombja francia vagy cseh kiosztáson is ugyanaz a gyorsbillentyű, Shift nélkül.
            s != null && (s.level == 0 || c.isDigit()) -> listOf(RdpKeyEvent.Scan(0, s.scancode, down))
            pad != null -> listOf(pad.copy(down = down))
            s != null -> stroke(s, down)
            else -> emptyList()
        }
    }

    private fun stroke(s: KeyLayout.Stroke, down: Boolean): List<RdpKeyEvent> {
        val mods = listOfNotNull(
            RdpKeyEvent.Vk(RemoteKey.SHIFT.vk, down).takeIf { s.shift },
            RdpKeyEvent.Vk(RemoteKey.ALT_GR.vk, down).takeIf { s.altGr },
        )
        val key = RdpKeyEvent.Scan(0, s.scancode, down)
        return if (down) mods + key else listOf(key) + mods.asReversed()
    }

    sealed interface Part {
        data class Keys(val events: List<RdpKeyEvent>) : Part
        /** Amit a kiszolgáló billentyűként nem tud fogadni; vágólapon át illeszthető be. */
        data class Paste(val text: String) : Part
    }

    /** A szöveg részei sorrendben. */
    fun text(text: String): List<Part> {
        val out = mutableListOf<Part>()
        val events = mutableListOf<RdpKeyEvent>()
        val paste = StringBuilder()
        fun flushKeys() { if (events.isNotEmpty()) { out += Part.Keys(events.toList()); events.clear() } }
        fun flushPaste() { if (paste.isNotEmpty()) { out += Part.Paste(paste.toString()); paste.clear() } }
        for (cluster in clusters(text.replace("\r\n", "\n").replace('\r', '\n'))) {
            val e = type(cluster)
            if (e == null) { flushKeys(); paste.append(cluster) } else { flushPaste(); events += e }
        }
        flushKeys(); flushPaste()
        return out
    }

    /** null: csak beillesztéssel megy. */
    private fun type(cluster: String): List<RdpKeyEvent>? {
        if (cluster == "\n") return tap(RemoteKey.ENTER)
        if (cluster == "\t") return tap(RemoteKey.TAB)
        if (server != RdpServerKind.WINDOWS && cluster.length > 1) return null
        if (!unicode || server == RdpServerKind.LAYOUT_BOUND) {
            val strokes = cluster.map { layout.stroke(it) ?: return null }
            if (!unicode) return strokes.flatMap { stroke(it, true) + stroke(it, false) }
        }
        return cluster.flatMap { listOf(RdpKeyEvent.Unicode(it.code, true), RdpKeyEvent.Unicode(it.code, false)) }
    }

    private fun tap(k: RemoteKey) = listOf(RdpKeyEvent.Vk(k.vk, true), RdpKeyEvent.Vk(k.vk, false))

    companion object {
        /** A számbillentyűzet jelei minden kiosztáson ugyanott vannak (Ctrl++ és Ctrl+-: nagyítás). */
        private val NUMPAD = mapOf(
            '+' to RdpKeyEvent.Scan(0, 0x4E, true), '-' to RdpKeyEvent.Scan(0, 0x4A, true),
            '*' to RdpKeyEvent.Scan(0, 0x37, true), '/' to RdpKeyEvent.Scan(RdpKeyEvent.E0, 0x35, true),
        )

        /** Összetartozó jelek: az emodzsik részei (bőrszín, változatjelző, ZWJ-vel fűzött jelek, zászlók) nem válhatnak szét. */
        internal fun clusters(text: String): List<String> {
            val out = mutableListOf<StringBuilder>()
            var joined = false
            var flag = false
            for (cp in text.codePoints().toArray()) {
                val extends = cp in 0xFE00..0xFE0F || cp == 0x200D || cp == 0x20E3 || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F
                val regional = cp in 0x1F1E6..0x1F1FF
                if (out.isNotEmpty() && (extends || joined || regional && flag)) out.last().appendCodePoint(cp)
                else out += StringBuilder().appendCodePoint(cp)
                flag = regional && !flag
                joined = cp == 0x200D
            }
            return out.map { it.toString() }
        }
    }
}
