# TávAsztal – terv és döntések

Cél: egyetlen Android-alkalmazás (elsősorban Xiaomi 11T Pro, Android 13/14, ARM64), amellyel Windows és Linux gépek
távoli asztala és fájljai is elérhetők, felhős közvetítő és telemetria nélkül, karbantartott nyílt forrású
könyvtárakra építve.

## 1. Protokollválasztás

| Szempont | RDP | VNC (RFB) | SPICE | RustDesk-szerű |
| --- | --- | --- | --- | --- |
| Windows-kiszolgáló | beépített (Pro, Enterprise, Education, Server) | külön program (TightVNC, UltraVNC, TigerVNC) | nincs fizikai géphez, csak virtuális gép konzolja | külön program |
| Linux-kiszolgáló | xrdp, GNOME Távoli asztal, KDE KRdp | TigerVNC, x11vnc, wayvnc, krfb | csak QEMU/KVM virtuális gép | külön program |
| Titkosítás, azonosítás | TLS és NLA (CredSSP) alapból | kiszolgálófüggő: VeNCrypt/TLS vagy semmi | TLS lehetséges | saját kulcscsere |
| Tömörítés | H.264, RemoteFX, progresszív | Tight, ZRLE (JPEG) | saját, videóhoz MJPEG/VP8/H.264 | VP9, AV1, H.264, H.265 |
| Hang, mikrofon | igen | szabványosan nem | igen | igen |
| Fájlok | meghajtó-átirányítás | nincs egységes szabvány | WebDAV-mappa, vendégügynökkel | saját |
| Vágólap | szöveg, kép, fájl | szöveg | szöveg, kép, vendégügynökkel | szöveg, kép, fájl |
| Több monitor, átméretezés | igen, menet közben is | kiszolgálófüggő | igen, vendégügynökkel | részben |
| Nyomtató, USB, soros port | igen | nem | csak USB | részben |
| Beágyazható könyvtár | **FreeRDP** (C, Apache-2.0), hivatalos Android-klienssel | **libvncclient** (C, GPL-2.0+) | spice-gtk: GLib és GStreamer kell hozzá | teljes program (Rust, AGPL-3.0), nem könyvtár |
| Közvetítő kiszolgáló | nem kell | nem kell | nem kell | alapból a projekt nyilvános azonosító- és közvetítőszervere |

### Döntés

1. **RDP a fő protokoll, FreeRDP-vel.** Ez az egyetlen, amit a Windows eleve tud, és Linuxon is van hozzá
   kiszolgáló mindkét nagy asztali környezetben (GNOME, KDE), illetve bármelyikhez az xrdp. A kért funkciók közül a
   legtöbbet maga a protokoll adja: hang, meghajtó, vágólap, nyomtató, több monitor, átméretezés, NLA.
2. **VNC másodikként, libvncclienttel.** Azokhoz a gépekhez, ahol nincs RDP: Windows Home, régi Linux, Raspberry Pi,
   virtuálisgép-konzol, vagy ahol a gép előtt is látható képernyőt kell átvenni.
3. **SSH/SFTP harmadikként, a JSch karbantartott ágával.** A fájlkezelés így protokolltól függetlenül megy, és ugyanez
   az SSH-kapcsolat alagútként titkosítja a védtelen VNC-t, vagy belülről éri el az RDP-t.
4. **SPICE kimarad.** Csak virtuális gépek konzoljához való, fizikai Windows vagy Linux gépet nem ér el. Az ilyen
   konzol QEMU-ban VNC-vel is megnyitható.
5. **RustDesk-szerű megoldás kimarad.** A túloldalra is a saját programja kell, alapból közvetítőszervert használ,
   ami a „semmilyen felhős közvetítő” feltétellel ütközik, és nem könyvtárként készült. NAT mögötti géphez VPN
   (WireGuard, Tailscale) vagy SSH-alagút ajánlott.

## 2. Miért nem egy kész kliens?

- Az **aFreeRDP** (a FreeRDP saját Android-kliense) csak RDP-t tud. A natív részét és a `LibFreeRDP` Java-hidat
  átvettem, a régi Java-felületet nem.
- A VNC-t, RDP-t és SPICE-t is tudó **bVNC/aRDP** család külön alkalmazásokra bomlik, SFTP nélkül, sok örökölt
  kóddal. Átalakítani több munka lett volna, mint a két könyvtárra új felületet tenni.

## 3. Felépítés

```
ui/        Compose-képernyők, RemoteDesktopView (rajzolás, érintés, billentyűzet)
session/   RemoteSession (közös felület), SessionManager, előtér-szolgáltatás, vágólap, kérdések a felhasználónak
rdp/       RdpSession  →  LibFreeRDP (JNI)  →  FreeRDP 3 + FFmpeg + OpenSSL
vnc/       VncSession  →  VncNative (JNI)   →  libvncclient + OpenSSL
ssh/       SshConnector (JSch), SftpClient, SshTunnel
files/     megosztott mappa, DocumentsProvider, átvitelek
data/      profilok, titoktár, megbízott ujjlenyomatok, beállítások
input/     mozdulatok, nézetablak, billentyűk (Android-függőség nélkül, egységtesztelve)
net/       kapcsolatpróba, Wake-on-LAN
native/    a JNI-kód, a CMake-projekt és a könyvtárfoltok
```

- A `RemoteSession` mögött az RDP és a VNC egyformán viselkedik, így a képernyő, az eszköztár és a mozdulatok közösek.
- A munkamenet nem a képernyőhöz, hanem az alkalmazáshoz tartozik: előtér-szolgáltatás tartja életben, ezért
  alkalmazásváltás közben sem szakad meg. Egyszerre több kapcsolat is nyitva lehet.
- A hálózati szálak a `Prompter`-en át kérdeznek (jelszó, tanúsítvány), és a válaszig várnak; a bontás minden
  várakozást felold.

## 4. Fontosabb döntések

| Kérdés | Döntés | Indok |
| --- | --- | --- |
| Android-verziók | minSdk 29, targetSdk 36 | Android 10-től minden készülék jó. A 37-es cél új helyi hálózati engedélyt hozna, haszon nélkül. |
| Processzor | arm64-v8a, próbához x86_64 | A telefon 64 bites. A 32 bites változat csak a karbantartást növelné. |
| Felület | Kotlin, Jetpack Compose, Material 3 | A távoli kép saját `View`, mert ott a rajzolás és az érintés közvetlen kezelése a lényeg. |
| Jelszavak | AES-256-GCM, a kulcs az Android Keystore-ban | Az `EncryptedSharedPreferences` elavult; ez ugyanaz az elv, külső könyvtár nélkül. A titkok a biztonsági mentésbe és az exportba sem kerülnek bele. |
| Tanúsítvány, gépkulcs | első alkalommal kérdez és megjegyzi, változáskor külön figyelmeztet | Otthoni és céges gépeken a tanúsítvány szinte mindig önaláírt, ezért a láncellenőrzés önmagában nem elég. |
| Titkosítatlan VNC | csak külön megerősítés után | A jelszó és a leütések lehallgathatók lennének. |
| H.264 | alapból szoftveres (FFmpeg), hardveres opcionális | Az FFmpeg minden képméretnél és AVC444-gyel is működik. A MediaCodec gyártófüggő, ezért kísérleti kapcsoló. |
| Több monitor | 1–4 egymás melletti virtuális monitor | A telefonnak egy kijelzője van, ezért a monitorok között ugrani lehet, vagy az egészet áttekinteni. |
| Fájlvágólap | nincs, helyette meghajtó-átirányítás | A távoli gépen „Telefon” meghajtóként látszó mappa másolásra ugyanazt adja, kevesebb hibalehetőséggel. |
| Nyomtatás | a távoli gép PDF-et ad, azt az Android nyomtatja | Nem kell telefonra való nyomtatóillesztő; a PDF menthető is. |
| Szövegbevitel | karakterként (RDP: Unicode, VNC: keysym), Shift nélkül | Így a távoli kiosztástól függetlenül az érkezik, amit a telefonon leütöttél. Ezért a távoli gépen beragadt módosító magától nem oldódna fel; az app gépelés előtt mind az ötöt (Shift, Ctrl, Alt, Win, AltGr) elengedteti. |
| Beragadt módosítók feloldása | kiszolgálófajtánként más sorozat (`Unstick.kt`) | A KWin (KRdp) és a TigerVNC csak teljes leütésre enged el, a Windows és az xrdp puszta felengedésre is. Az Alt magában a menüsorra ugrana, a Win a Start menüt nyitná, ezért közben mindig leütődik a Ctrl is. A Shift külön és elsőként megy, mert Alttal vagy Ctrllal együtt kiosztást váltana; ez csak akkor fordulhat elő, ha épp az Alt ragadt be, és a gépen az Alt+Shift a kiosztásváltó. KRdp-n a jobb Alt „compose” billentyű is lehet, amely a következő betűt elnyelné; egy jel nélküli gomb (F17) zárja le. |
| Gyorsbillentyűk | a jel gombja, nem az amerikai helye | A telefon nyelvének kiosztását az app bejelenti, és Windowson, xrdp-n eszerint választ gombot; a KRdp a jelet maga keresi meg. Enélkül magyar gépen a Ctrl+Z-ből Ctrl+Y lenne. |
| Pause (RDP) | KRdp, GNOME: E0 46; Windows, xrdp: E1 1D 45 | A két csoport mást vár, és a másik kódja NumLockot kapcsolna. Az xrdp gyors útvonala az E1 előtagot eldobja, ezért ott a FreeRDP foltja a lassú útvonalon küldi. |
| Nagybetű és ékezet (VNC) | a nagybetűhöz a Shift is lemegy; a régi X11-kóddal rendelkező jelek azzal mennek | Shift nélküli nagybetűhöz a TigerVNC egyes kiosztásokon a Caps Lockot kapcsolja be, a Unicode-kódú ő-t pedig nem találja meg a kiosztásban; a kettő együtt `Bő` helyett `BŐ`-t adott. A noVNC és a TigerVNC saját nézője is így küldi. |
| Külső billentyűzet zárjai | a Caps Lock és a Num Lock a telefonon marad | Az Android a karaktert már eszerint adja; ha a távoli gép is átváltana, a kettő kioltaná egymást. |
| Emodzsi, a kiosztásból hiányzó jel | vágólapon át, Shift+Inserttel | A KRdp a 16 bitnél hosszabb jeleket két hibás félként írja be, az xrdp a kiosztásból hiányzó jelet eldobja. Az app megvárja, amíg a kiszolgáló igazoltan átvette a tartalmat, utána visszateszi az eredeti vágólapot. Windowsra ezek is karakterként mennek. |
| Nyelv | angol alap, magyar fordítás, a választás az appon belül | Az Android saját alkalmazásonkénti nyelvváltója csak a 13-as verziótól van, és két helyen lehetne állítani ugyanazt. |
| Hang | a FreeRDP androidos hanghátterei | Karbantartott, a fő projekt része; lejátszás és mikrofon is megy vele. |
| OpenSSL | 3.5 LTS, modulok nélkül, saját fordításban | A VNC-jelszóhoz DES kell, ami az OpenSSL 3-ban a „legacy” szolgáltatóban van; ez most a könyvtár része. |

### Kimaradt, és miért

- **USB-átirányítás:** root nélkül az alkalmazás csak olyan eszközhöz férne hozzá, amelyet a felhasználó egyenként
  engedélyez, és a FreeRDP `urbdrc` csatornájának nincs Android-háttere.
- **Soros port:** telefonon nincs ilyen eszköz.
- **Intelligens kártya, kamera:** nem volt a kérésben, és mindkettő külön natív hátteret kívánna.
- **VNC-fájlátvitel és -hang:** nincs egységes szabvány. Fájlokhoz ott az SFTP.
- **Felhős elérés, telemetria:** szándékosan nincs. A FreeRDP telemetriacsatornája is ki van kapcsolva.

## 5. Biztonság

- Az alkalmazás csak a megadott gépekhez csatlakozik; nincs benne analitika, hibajelentő vagy frissítéskereső.
- RDP: alapból TLS + NLA. A régi RDP-titkosítás csak kézzel választható.
- A jelszó sem naplóba, sem exportba nem kerül. A vágólapról a bizalmasnak jelölt tartalom magától nem megy át.
- Opcionális ujjlenyomatos zár és képernyőkép-tiltás.
- A natív források rögzített verziójúak, SHA-256 ellenőrzéssel töltődnek le.

## 6. Licenc

Az alkalmazás **GPL-3.0-or-later**, mert a libvncclient GPL. Az összetevők listája az alkalmazásban
(Beállítások → Felhasznált programkönyvtárak) és a [`LICENCEK.md`](LICENCEK.md) fájlban van.
