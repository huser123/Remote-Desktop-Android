package hu.tavasztal.input

import java.util.Locale

/**
 * A kiszolgálónak bejelentett billentyűzetkiosztás ([id]: Windows-azonosító, 0 = nincs bejelentve). Megmondja, melyik jel
 * melyik gombon van, így a gyorsbillentyűk nem amerikai kiosztású gépen is a jó gombot nyomják (Ctrl+Z, nem Ctrl+Y).
 */
class KeyLayout private constructor(val id: Int, table: Array<String>) {
    /** @param level 0: sima, 1: Shift, 2: AltGr, 3: Shift+AltGr */
    data class Stroke(val scancode: Int, val level: Int) {
        val shift get() = level and 1 != 0
        val altGr get() = level and 2 != 0
    }

    private val strokes: Map<Char, Stroke> = buildMap {
        table.forEachIndexed { level, row -> row.forEachIndexed { i, c -> if (c != ' ') putIfAbsent(c, Stroke(KeyLayoutTables.CODES[i], level)) } }
        put(' ', Stroke(0x39, 0))
    }

    /** null, ha a jel ezen a kiosztáson egyetlen leütéssel nem gépelhető. */
    fun stroke(c: Char): Stroke? = strokes[c]

    companion object {
        /** Nem jelentünk be semmit; a kiszolgálók ilyenkor az amerikait veszik alapul. */
        val UNDECLARED = KeyLayout(0, KeyLayoutTables.TABLES.getValue(0x409))

        fun of(id: Int): KeyLayout = KeyLayoutTables.TABLES[id]?.let { KeyLayout(id, it) } ?: UNDECLARED

        /** A telefon nyelvéhez tartozó kiosztás. A nem latin betűsöknél a latin betűk kedvéért marad az alapértelmezés. */
        fun forLocale(l: Locale): KeyLayout = of(
            when (l.language) {
                "en" -> if (l.country in setOf("GB", "IE")) 0x809 else 0x409
                "hu" -> 0x40E
                "de" -> if (l.country in setOf("CH", "LI")) 0x807 else 0x407
                "fr" -> when (l.country) { "BE" -> 0x80C; "CH" -> 0x100C; "CA" -> 0; else -> 0x40C }
                "it" -> if (l.country == "CH") 0x807 else 0x410
                "es" -> if (l.country in setOf("", "ES")) 0x40A else 0x80A
                "pt" -> if (l.country == "BR") 0x416 else 0x816
                "nl" -> if (l.country == "BE") 0x813 else 0x409
                "cs" -> 0x405
                "pl" -> 0x415
                "sl" -> 0x424
                "da" -> 0x406
                "nb", "nn", "no" -> 0x414
                "sv" -> 0x41D
                "fi" -> 0x40B
                else -> 0
            },
        )
    }
}
