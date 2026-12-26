#!/usr/bin/env python3
"""Billentyűkiosztás-táblák előállítása az xrdp km-*.ini fájljaiból.

  python3 -I scripts/gen-keylayouts.py <xrdp-forrás>/instfiles > app/src/main/java/hu/tavasztal/input/KeyLayoutTables.kt

Kiosztásonként négy sor (sima, Shift, AltGr, Shift+AltGr), soronként a CODES scancode-jaihoz tartozó jel;
szóköz: nincs jel, vagy ékezet-előkészítő (halott) billentyű.
"""
import configparser, sys, os
CODES = list(range(0x02, 0x0E)) + list(range(0x10, 0x1C)) + list(range(0x1E, 0x2A)) + list(range(0x2B, 0x36)) + [0x56]
LAYOUTS = {  # Windows-kiosztásazonosító: nyelv
    0x409: "en", 0x809: "en-GB", 0x40E: "hu", 0x407: "de", 0x807: "de-CH", 0x40C: "fr", 0x80C: "fr-BE", 0x100C: "fr-CH",
    0x410: "it", 0x40A: "es", 0x80A: "es-419", 0x816: "pt", 0x416: "pt-BR", 0x405: "cs", 0x415: "pl", 0x424: "sl",
    0x406: "da", 0x414: "nb", 0x41D: "sv", 0x40B: "fi", 0x813: "nl-BE",
}
def key(cp, sym):
    return " " if cp < 33 or cp > 0xFFFF or 0xFE50 <= sym <= 0xFE93 else chr(cp)
def esc(s):
    return s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$")
out = ["package hu.tavasztal.input", "",
       "// A scripts/gen-keylayouts.py készíti az xrdp 0.10.6 (Apache-2.0) kiosztásfájljaiból; kézzel ne módosítsd.",
       "internal object KeyLayoutTables {",
       "    /** Az oszlopokhoz tartozó scancode-ok. */",
       "    val CODES = intArrayOf(" + ", ".join(f"0x{c:02X}" for c in CODES) + ")", "",
       "    /** Windows-kiosztásazonosító → négy szint: sima, Shift, AltGr, Shift+AltGr. Szóköz: nincs közvetlen jel. */",
       "    val TABLES: Map<Int, Array<String>> = mapOf("]
for lcid, lang in LAYOUTS.items():
    c = configparser.RawConfigParser(strict=False); c.read(os.path.join(sys.argv[1], f"km-{lcid:08x}.ini"))
    rows = []
    for sec in ("noshift", "shift", "altgr", "shiftaltgr"):
        row = ""
        for code in CODES:
            v = c.get(sec, f"key{code + 8}", fallback="0:0").split(":")
            row += key(int(v[1]), int(v[0]))
        rows.append(row)
    out.append(f"        0x{lcid:04X} to arrayOf( // {lang}")
    out += [f'            "{esc(r)}",' for r in rows] + ["        ),"]
out += ["    )", "}"]
print("\n".join(out))
