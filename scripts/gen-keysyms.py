#!/usr/bin/env python3
"""A nem latin-1 jelek hagyományos X11-keysymjei a rendszer libxkbcommon könyvtárából.

  python3 -I scripts/gen-keysyms.py > app/src/main/java/hu/tavasztal/input/KeysymTable.kt
"""
import ctypes, unicodedata
xkb = ctypes.CDLL("libxkbcommon.so.0"); xkb.xkb_utf32_to_keysym.restype = ctypes.c_uint32
by_keysym = {}
for cp in range(0x100, 0x3100):
    if 0x1100 <= cp < 0x1200 or 0x2500 <= cp < 0x2800: continue  # hangul elemek, rajzjelek: ezeket a megvalósítások eltérően kódolják
    k = xkb.xkb_utf32_to_keysym(cp)
    if 0 < k < 0x1000000: by_keysym[k] = chr(cp)
rows, last = [], None
for k in sorted(by_keysym):
    if last is None or k - last > 4: rows.append([k, ""])
    else: rows[-1][1] += " " * (k - last - 1)
    rows[-1][1] += by_keysym[k]; last = k
def esc(c):  # jobbról balra író és rátett jelek kódként, hogy a forrás olvasható maradjon
    return f"\\u{ord(c):04X}" if unicodedata.category(c)[0] in "MCZ" and c != " " or unicodedata.bidirectional(c) in ("R", "AL", "AN") else c
print("package hu.tavasztal.input\n")
print("// A scripts/gen-keysyms.py készíti a libxkbcommon alapján; kézzel ne módosítsd.")
print("/** Kezdő keysym → az onnan sorban következő keysymek jelei. Szóköz: nincs jel. */")
print("internal val KEYSYM_TABLE: Map<Int, String> = mapOf(")
for k, r in rows: print(f'    0x{k:04X} to "' + "".join(map(esc, r)) + '",')
print(")")
