package hu.tavasztal.input

import android.view.KeyEvent

/**
 * Protokollfüggetlen billentyű: Windows virtuális kód (RDP) és X11 keysym (VNC).
 * Az [EXT] bit a kiterjesztett scancode-ot kéri a FreeRDP-től.
 */
enum class RemoteKey(val vk: Int, val keysym: Int, val label: String) {
    ESC(0x1B, 0xFF1B, "Esc"), TAB(0x09, 0xFF09, "Tab"), ENTER(0x0D, 0xFF0D, "Enter"), BACKSPACE(0x08, 0xFF08, "⌫"),
    SPACE(0x20, 0x20, "Space"),
    INSERT(0x12D, 0xFF63, "Ins"), DELETE(0x12E, 0xFFFF, "Del"), HOME(0x124, 0xFF50, "Home"), END(0x123, 0xFF57, "End"),
    PAGE_UP(0x121, 0xFF55, "PgUp"), PAGE_DOWN(0x122, 0xFF56, "PgDn"),
    LEFT(0x125, 0xFF51, "←"), UP(0x126, 0xFF52, "↑"), RIGHT(0x127, 0xFF53, "→"), DOWN(0x128, 0xFF54, "↓"),
    SHIFT(0xA0, 0xFFE1, "Shift"), CTRL(0xA2, 0xFFE3, "Ctrl"), ALT(0xA4, 0xFFE9, "Alt"), WIN(0x15B, 0xFFEB, "Win"),
    ALT_GR(0x1A5, 0xFE03, "AltGr"), MENU(0x15D, 0xFF67, "Menu"),
    CAPS_LOCK(0x14, 0xFFE5, "Caps"), NUM_LOCK(0x90, 0xFF7F, "Num"), SCROLL_LOCK(0x91, 0xFF14, "Scroll"),
    PRINT_SCREEN(0x12C, 0xFF61, "PrtSc"), PAUSE(0x113, 0xFF13, "Pause"),
    /** F17: sem a Windows, sem a Linux nem köt hozzá semmit; csak a [Unstick] használja. */
    NEUTRAL(0x80, 0xFFCE, ""),
    F1(0x70, 0xFFBE, "F1"), F2(0x71, 0xFFBF, "F2"), F3(0x72, 0xFFC0, "F3"), F4(0x73, 0xFFC1, "F4"),
    F5(0x74, 0xFFC2, "F5"), F6(0x75, 0xFFC3, "F6"), F7(0x76, 0xFFC4, "F7"), F8(0x77, 0xFFC5, "F8"),
    F9(0x78, 0xFFC6, "F9"), F10(0x79, 0xFFC7, "F10"), F11(0x7A, 0xFFC8, "F11"), F12(0x7B, 0xFFC9, "F12"),
    A(0x41, 'a'.code, "A"), B(0x42, 'b'.code, "B"), C(0x43, 'c'.code, "C"), D(0x44, 'd'.code, "D"), E(0x45, 'e'.code, "E"),
    F(0x46, 'f'.code, "F"), G(0x47, 'g'.code, "G"), H(0x48, 'h'.code, "H"), I(0x49, 'i'.code, "I"), J(0x4A, 'j'.code, "J"),
    K(0x4B, 'k'.code, "K"), L(0x4C, 'l'.code, "L"), M(0x4D, 'm'.code, "M"), N(0x4E, 'n'.code, "N"), O(0x4F, 'o'.code, "O"),
    P(0x50, 'p'.code, "P"), Q(0x51, 'q'.code, "Q"), R(0x52, 'r'.code, "R"), S(0x53, 's'.code, "S"), T(0x54, 't'.code, "T"),
    U(0x55, 'u'.code, "U"), V(0x56, 'v'.code, "V"), W(0x57, 'w'.code, "W"), X(0x58, 'x'.code, "X"), Y(0x59, 'y'.code, "Y"),
    Z(0x5A, 'z'.code, "Z"),
    D0(0x30, '0'.code, "0"), D1(0x31, '1'.code, "1"), D2(0x32, '2'.code, "2"), D3(0x33, '3'.code, "3"), D4(0x34, '4'.code, "4"),
    D5(0x35, '5'.code, "5"), D6(0x36, '6'.code, "6"), D7(0x37, '7'.code, "7"), D8(0x38, '8'.code, "8"), D9(0x39, '9'.code, "9"),
    MINUS(0xBD, '-'.code, "-"), EQUALS(0xBB, '='.code, "="), LBRACKET(0xDB, '['.code, "["), RBRACKET(0xDD, ']'.code, "]"),
    BACKSLASH(0xDC, '\\'.code, "\\"), SEMICOLON(0xBA, ';'.code, ";"), APOSTROPHE(0xDE, '\''.code, "'"), GRAVE(0xC0, '`'.code, "`"),
    COMMA(0xBC, ','.code, ","), PERIOD(0xBE, '.'.code, "."), SLASH(0xBF, '/'.code, "/");

    /** A betűk, számok és írásjelek alapjele; null a többinél. */
    val char: Char? get() = keysym.takeIf { it in 0x21..0x7E }?.toChar()

    val isModifier get() = this == SHIFT || this == CTRL || this == ALT || this == WIN || this == ALT_GR

    companion object {
        const val EXT = 0x100

        /** Amerikai kiosztás szerinti billentyű és Shift-állapot; null, ha a jel azon nem gépelhető. */
        fun forChar(c: Char): Pair<RemoteKey, Boolean>? = when (c) {
            in 'a'..'z' -> entries[A.ordinal + (c - 'a')] to false
            in 'A'..'Z' -> entries[A.ordinal + (c - 'A')] to true
            in '0'..'9' -> entries[D0.ordinal + (c - '0')] to false
            else -> US[c]
        }

        private val US: Map<Char, Pair<RemoteKey, Boolean>> = buildMap {
            put(' ', SPACE to false); put('\n', ENTER to false); put('\t', TAB to false)
            val keys = listOf(MINUS, EQUALS, LBRACKET, RBRACKET, BACKSLASH, SEMICOLON, APOSTROPHE, GRAVE, COMMA, PERIOD, SLASH)
            "-=[]\\;'`,./".forEachIndexed { i, c -> put(c, keys[i] to false) }
            "_+{}|:\"~<>?".forEachIndexed { i, c -> put(c, keys[i] to true) }
            ")!@#$%^&*(".forEachIndexed { i, c -> put(c, RemoteKey.entries[D0.ordinal + i] to true) }
        }

        fun fromAndroid(code: Int): RemoteKey? = when (code) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> entries[A.ordinal + code - KeyEvent.KEYCODE_A]
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> entries[D0.ordinal + code - KeyEvent.KEYCODE_0]
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> entries[D0.ordinal + code - KeyEvent.KEYCODE_NUMPAD_0]
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> entries[F1.ordinal + code - KeyEvent.KEYCODE_F1]
            KeyEvent.KEYCODE_ESCAPE -> ESC
            KeyEvent.KEYCODE_TAB -> TAB
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> ENTER
            KeyEvent.KEYCODE_DEL -> BACKSPACE
            KeyEvent.KEYCODE_SPACE -> SPACE
            KeyEvent.KEYCODE_INSERT -> INSERT
            KeyEvent.KEYCODE_FORWARD_DEL -> DELETE
            KeyEvent.KEYCODE_MOVE_HOME -> HOME
            KeyEvent.KEYCODE_MOVE_END -> END
            KeyEvent.KEYCODE_PAGE_UP -> PAGE_UP
            KeyEvent.KEYCODE_PAGE_DOWN -> PAGE_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
            KeyEvent.KEYCODE_DPAD_UP -> UP
            KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> SHIFT
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> CTRL
            KeyEvent.KEYCODE_ALT_LEFT -> ALT
            KeyEvent.KEYCODE_ALT_RIGHT -> ALT_GR
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> WIN
            KeyEvent.KEYCODE_CAPS_LOCK -> CAPS_LOCK
            KeyEvent.KEYCODE_NUM_LOCK -> NUM_LOCK
            KeyEvent.KEYCODE_SCROLL_LOCK -> SCROLL_LOCK
            KeyEvent.KEYCODE_SYSRQ -> PRINT_SCREEN
            KeyEvent.KEYCODE_BREAK -> PAUSE
            KeyEvent.KEYCODE_MENU -> MENU
            KeyEvent.KEYCODE_MINUS -> MINUS
            KeyEvent.KEYCODE_EQUALS -> EQUALS
            KeyEvent.KEYCODE_LEFT_BRACKET -> LBRACKET
            KeyEvent.KEYCODE_RIGHT_BRACKET -> RBRACKET
            KeyEvent.KEYCODE_BACKSLASH -> BACKSLASH
            KeyEvent.KEYCODE_SEMICOLON -> SEMICOLON
            KeyEvent.KEYCODE_APOSTROPHE -> APOSTROPHE
            KeyEvent.KEYCODE_GRAVE -> GRAVE
            KeyEvent.KEYCODE_COMMA -> COMMA
            KeyEvent.KEYCODE_PERIOD -> PERIOD
            KeyEvent.KEYCODE_SLASH -> SLASH
            else -> null
        }

        private val legacyKeysyms: Map<Int, Int> by lazy {
            buildMap { for ((first, row) in KEYSYM_TABLE) row.forEachIndexed { i, c -> if (c != ' ') put(c.code, first + i) } }
        }

        /**
         * Unicode kódpont → X11 keysym: a Latin-1 közvetlenül, a régről ismert jelek (ő, ű, €, cirill, görög …) a saját kódjukkal,
         * a többi a 0x01000000-s tartományban. A kiosztásokban a régi kódok állnak: a TigerVNC a Unicode-osat nem találná meg bennük.
         */
        fun keysymFor(cp: Int): Int = when (cp) {
            '\n'.code, '\r'.code -> ENTER.keysym
            '\t'.code -> TAB.keysym
            in 0x20..0x7E, in 0xA0..0xFF -> cp
            else -> legacyKeysyms[cp] ?: (0x01000000 or cp)
        }
    }
}
