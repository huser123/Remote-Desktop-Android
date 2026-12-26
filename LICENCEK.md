# Licencek

A TávAsztal **GPL-3.0-or-later** licencű; teljes szövege a [`LICENSE`](LICENSE) fájlban van. Azért ez, mert a
libvncclient GPL-2.0-or-later, és az Apache-2.0-s összetevők (FreeRDP, OpenSSL) a GPL 3-as változatával férnek össze.

| Összetevő | Verzió | Licenc | Szövege |
| --- | --- | --- | --- |
| FreeRDP, WinPR | 3.35.0, a `native/patches` foltjaival | Apache-2.0 | `Apache-2.0.txt` |
| `LibFreeRDP.java` (a FreeRDP-ből, módosítva) | 3.35.0 | MPL-2.0 | `MPL-2.0.txt` |
| LibVNCClient (LibVNCServer) | `54b537f` (2026-12-22), a `native/patches` foltjával | GPL-2.0-or-later | `libvncclient.txt` |
| OpenSSL | 3.5.10 | Apache-2.0 | `Apache-2.0.txt` |
| FFmpeg (csak dekóderek, GPL-részek nélkül) | n8.1 | LGPL-2.1-or-later | `LGPL-2.1.txt` |
| JSch (mwiede), benne JZlib és jBCrypt | 2.28.10 | BSD-3-Clause, ISC | `jsch.txt` |
| Bouncy Castle | 1.87 | MIT jellegű | `bouncycastle.txt` |
| libjpeg-turbo | 3.1.4.1 | IJG, BSD-3-Clause, zlib | `libjpeg-turbo.txt` |
| libpng | 1.6.58 | libpng-2.0 | `libpng.txt` |
| Opus | 1.5.2 | BSD-3-Clause | `opus.txt` |
| cJSON | 1.7.19 | MIT | `cjson.txt` |
| uriparser | 1.0.2 | BSD-3-Clause | `uriparser.txt` |
| Billentyűkiosztás-táblák (`KeyLayoutTables.kt`), az xrdp fájljaiból előállítva | xrdp 0.10.6 | Apache-2.0 | `Apache-2.0.txt` |
| AndroidX, Jetpack Compose, Kotlin, kotlinx | lásd `app/build.gradle.kts` | Apache-2.0 | `Apache-2.0.txt` |

A licencszövegek az `app/src/main/assets/licencek/` mappában vannak, és az alkalmazásban is olvashatók:
Beállítások → Felhasznált programkönyvtárak.

A libjpeg-turbo révén a program részben az Independent JPEG Group munkáján alapul.

Az APK továbbadásakor a GPL szerint a forrást is elérhetővé kell tenni: ez a könyvtár a `scripts/fetch-sources.sh`
által letöltött, rögzített verziójú forrásokkal együtt a teljes forrás.
