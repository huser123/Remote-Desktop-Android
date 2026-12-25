# TávAsztal

*Remote desktop and file manager for Android: **RDP** (Windows, xrdp, GNOME, KDE), **VNC** and **SSH/SFTP** in one app,
with no cloud relay, sign-up or telemetry. The user interface is available in English and Hungarian. Building from
source: see [Fordítás forrásból](#fordítás-forrásból); the commands are the same in any language. License: GPL-3.0 or
later.*

Távoli asztal és fájlkezelés Androidra, Windows és Linux gépekhez. Egy alkalmazásban van benne az **RDP** (Windows,
xrdp, GNOME, KDE), a **VNC** és az **SSH/SFTP**. Közvetlenül a megadott géphez csatlakozik: nincs benne felhős
közvetítő, regisztráció vagy telemetria.

Elsődleges célkészülék a Xiaomi 11T Pro (Android 13/14, ARM64), de minden 64 bites, legalább Android 10-es telefonon
telepíthető. A protokollválasztás és a döntések indoklása: [`TERV.md`](TERV.md).

## Telepítés a telefonra

1. Másold a telefonra a `kiadas/TavAsztal-1.1.0-arm64-v8a.apk` fájlt (USB-n, vagy bármilyen fájlküldővel). A `kiadas`
   mappa nem része a git-repónak. A korábbi változatra rátelepíthető, a mentett kapcsolatok megmaradnak.
2. Nyisd meg a **Fájlkezelőben**. Az első alkalommal engedélyezd, hogy a Fájlkezelő ismeretlen appot telepíthessen,
   majd lépj vissza, és koppints a **Telepítés** gombra. A Xiaomi biztonsági ellenőrzése figyelmeztethet, mert az app
   nem az áruházból jön.
3. Az első kapcsolódáskor engedélyezd az értesítést: az tartja életben és onnan bontható a háttérben futó kapcsolat.
4. MIUI/HyperOS alatt a rendszer hajlamos leállítani a háttérben futó appokat. Ha a kapcsolat alkalmazásváltáskor
   megszakad: **Beállítások → Alkalmazások → TávAsztal → Akkumulátorkímélő → Nincs korlátozás**.

Számítógépről, bekapcsolt USB-hibakereséssel: `adb install kiadas/TavAsztal-1.1.0-arm64-v8a.apk` (Xiaomin ehhez a
fejlesztői beállításokban a „Telepítés USB-n keresztül” is kell).

## A távoli gép előkészítése

| Gép | Mit kapcsolj be | Protokoll, port |
| --- | --- | --- |
| Windows Pro, Enterprise, Education, Server | Gépház → Rendszer → Távoli asztal | RDP, 3389 |
| Windows Home | nincs beépített RDP-kiszolgálója; VNC-kiszolgáló kell (pl. TightVNC, UltraVNC) | VNC, 5900 |
| Linux, KDE Plasma 6 | Rendszerbeállítások → Távoli asztal | RDP, 3389 |
| Linux, GNOME | Beállítások → Rendszer → Távoli asztal | RDP, 3389 |
| Linux, külön munkamenet | `xrdp` csomag telepítése és indítása | RDP, 3389 |
| Linux, VNC | TigerVNC, x11vnc vagy wayvnc, lehetőleg TLS-sel | VNC, 5900+ |
| Fájlok bármelyikről | OpenSSH-kiszolgáló (Windowson választható összetevő) | SSH, 22 |

Távoli asztalt vagy VNC-t **ne nyiss ki közvetlenül az internetre.** Otthonon kívülről VPN-en (WireGuard, Tailscale)
vagy SSH-alagúton át csatlakozz; az utóbbit az app is tudja.

## Használat

### Kapcsolat felvétele

**Új kapcsolat** → protokoll, gépnév vagy IP-cím, felhasználó → **Kapcsolat tesztelése** (megmondja, válaszol-e a gép
a megadott porton, és milyen védelmet kínál) → **Mentés**. A jelszó elhagyható, ekkor kapcsolódáskor kéri.

Tartományi felhasználó: `TARTOMÁNY\nev`, Microsoft-fiók: az e-mail-cím.

Az első kapcsolódáskor az app megmutatja a gép tanúsítványának vagy SSH-kulcsának ujjlenyomatát. Ha elfogadod,
megjegyzi. Ha később más jelentkezik ugyanazon a címen, piros figyelmeztetést kapsz.

### Mozdulatok

| Mozdulat | Trackpad mód (alap) | Közvetlen mód |
| --- | --- | --- |
| Koppintás | bal kattintás a mutatónál | bal kattintás az ujjad alatt |
| Dupla koppintás | dupla kattintás | dupla kattintás |
| Egy ujj húzása | a mutató mozog | a nagyított kép mozog |
| Hosszan nyomás, felengedés | jobb kattintás | jobb kattintás |
| Hosszan nyomás, húzás | vonszolás | vonszolás |
| Koppintás, majd azonnal húzás | vonszolás | – |
| Két ujj koppintás | jobb kattintás | jobb kattintás |
| Két ujj húzása | görgetés | görgetés |
| Csippentés | nagyítás | nagyítás |
| Három ujj koppintás | középső gomb | középső gomb |
| Három ujj fel / le | billentyűzet be / ki | billentyűzet be / ki |

### Eszköztár

A felső kis fül nyitja: billentyűzet, speciális billentyűk (Esc, Tab, Ctrl, Alt, Win, nyilak, F1–F12 stb.),
trackpad/közvetlen váltás, teljes kép, monitorok, további műveletek, kilépés. A módosító billentyűk egy koppintásra a
következő leütésig, kettőre tartósan bekapcsolva maradnak. A további műveletek között gyorsbillentyűk (pl.
Ctrl+Alt+Del), a vágólap begépelése és a kapcsolat adatai vannak. Bluetooth-billentyűzet és -egér is használható.

A telefon Vissza gombja kilépés előtt rákérdez. Ha csak másik appra váltasz, a munkamenet az értesítéssel együtt
tovább él.

### Fájlok

- **RDP-meghajtó:** a távoli gépen „Telefon” néven megjelenik az app megosztott mappája (kérésre a telefon teljes
  tárhelye). A mappa az appban és a telefon Fájlok alkalmazásában is elérhető.
- **SFTP:** vegyél fel egy SSH-kapcsolatot; koppintásra fájlkezelő nyílik: feltöltés, letöltés (mappák is), új mappa,
  átnevezés, törlés. Belépés jelszóval vagy privát kulccsal.
- **Megosztás más appból:** képnél, dokumentumnál **Megosztás → TávAsztal**, majd célnak a megosztott mappa vagy egy
  SSH-kapcsolat.

### Egyéb

- **Nyelv:** magyar rendszernyelvnél magyar, minden más esetben angol a felület. A Beállítások → Nyelv pontban kézzel
  is választhatsz; a választás megmarad.
- **Vágólap:** RDP-nél szöveg és kép mindkét irányban, VNC-nél szöveg. A jelszókezelőből másolt, bizalmasnak jelölt
  szöveget az app magától nem küldi át; arra a „Vágólap begépelése” való.
- **Hang és mikrofon:** RDP-nél a kapcsolat beállításainál.
- **Több monitor:** RDP-nél 2–4 egymás melletti virtuális monitor; az eszköztárról ugorhatsz közöttük.
- **Nyomtató:** bekapcsolva a távoli gépen „TavAsztal” nyomtató jelenik meg; a nyomat PDF-ként érkezik a telefonra.
- **Ébresztés (Wake-on-LAN):** add meg a gép MAC-címét. A csomag csak a helyi hálózaton (vagy azt továbbító VPN-en) ér
  célba, és a gépen is engedélyezni kell.
- **SSH-alagút:** a kapcsolat szerkesztésénél válassz egy mentett SSH-kapcsolatot. A gépcím ekkor az SSH-gépről nézve
  értendő, tehát magához az SSH-géphez `127.0.0.1`.
- **Alkalmazászár, képernyőkép tiltása, export/import:** a Beállításokban. Az export jelszót és kulcsot nem tartalmaz.

### Ha valami nem megy

| Jelenség | Teendő |
| --- | --- |
| „A gép nem érhető el” | Fut-e a kiszolgáló, átengedi-e a tűzfal, és ugyanazon a hálózaton vagy VPN-en vagy-e? |
| Hibás vagy szaggató kép | A szerkesztőben kapcsold ki a hardveres dekódolást, majd ha kell, a H.264-et; vagy válaszd a **Lassú hálózat** minőséget. |
| Túl apró minden | Kijelző → Méretarány, például 200%. |
| Az xrdp fekete képet ad | Ugyanaz a felhasználó a gépnél is be van jelentkezve; jelentkeztesd ki, vagy használj KRdp-t, GNOME-ot. |
| Csak nagybetű, számok helyett jelek jönnek | A távoli gépen beragadt a Shift. Az 1.1.0-s változat ezt magától feloldja, amikor gépelni kezdesz. Ha közben valaki a távoli gépnél tényleg nyomva tartja a Shiftet, azt csak ott lehet elengedni. |
| Csak furcsa jelek jönnek (AltGr), vagy a betűk menüt nyitnak (Alt, Win) | Ezeket az app nem oldja fel magától, mert a puszta Alt vagy Win menüt nyitna. A speciális billentyűk sorában koppints az AltGr-re, illetve az Alt vagy a Win után egy nyílra. |
| Régi Windows nem enged be | Biztonság és teljesítmény → Titkosítás: TLS. |

## Változások

### 1.1.0 (2026. december 25.)

- **Javítva: csak nagybetű jött, a számok helyett pedig jelek** (hibajelentés Xiaomi 11T Pro telefonról). Pontosan ezt adja,
  ha a távoli gépen beragadt a Shift. A KDE távoli asztala (KRdp, KWin) ezt az állapotot új kapcsolatban is megtartja, és
  csak egy teljes Shift-leütés oldja fel. Az app a szöveget karakterként, Shift nélkül küldi, ezért a hiba magától nem
  múlt el. Az új változat gépelés előtt leüti, majd felengedi a Shiftet és a Ctrl-t: az első leütéskor, új kapcsolat vagy
  alkalmazásváltás után, illetve 10 másodperc szünetet követően. RDP-nél és VNC-nél is így tesz.
- **Javítva:** ha külső billentyűzeten lenyomott gomb mellett váltottál másik appra, a gomb a távoli gépen lenyomva maradt.
- **Új: angol és magyar felület.** A rendszer nyelvét követi, de a Beállításokban kézzel is választható.

### 1.0.0 (2026. december 25.)

Az első kiadás.

## Mi működik, mi nem

Kipróbálva Android 14-es emulátoron, a kiadási (R8-cal tömörített) csomaggal vagy ugyanennek a kódnak a hibakereső
változatával, helyben futó valódi kiszolgálókkal: xrdp 0.10.6, FreeRDP shadow (NLA), KRdp (KWin 6.8.2), TigerVNC
Xvnc, OpenSSH. Az 1.1.0-ban a változásokat próbáltam újra a kiadási csomaggal: gépelés KRdp-n és VNC-n, nyelvváltás,
frissítés az 1.0.0-ról; a többi próba az 1.0.0-val készült.

**Működik, kipróbálva**

- RDP: NLA- és TLS-belépés, tanúsítványkérdés, H.264 (szoftveres dekódolás), egér, görgetés, billentyűk, két
  virtuális monitor, átméretezés a telefon elforgatásakor, meghajtó-átirányítás mindkét irányban, vágólap (szöveg és kép) mindkét
  irányban, hang és mikrofon, újracsatlakozás megszakadás után, kapcsolódás SSH-alagúton át.
- Beragadt Shift feloldása: a KRdp-n beragasztott Shift mellett az `a b 1 2` koppintásokból az 1.0.0-val `AB'"` lett, az
  1.1.0-val `ab12`; munkamenet közben beragadt Shiftnél és VNC-n is helyes. A szándékos nagybetű megmarad.
- Nyelv: angol, magyar és német rendszernyelvvel, kézi választással és újraindítással; a frissítés után a mentett
  kapcsolatok és a jelszó megmaradtak.
- VNC: titkosítatlan (figyelmeztetéssel) és TLS-es kapcsolat, jelszó, egér, billentyűzet, a távoli kép átméretezése,
  újracsatlakozás, figyelmeztetés megváltozott tanúsítványra.
- SFTP: belépés jelszóval és jelmondatos kulccsal, listázás, le- és feltöltés, mappa letöltése, névütközés kezelése,
  új mappa, átnevezés, törlés, feltöltés más app Megosztás menüjéből.
- Kapcsolatkezelés: felvétel, szerkesztés, próba, export és import; titkosított jelszótárolás; alkalmazászár;
  háttérben futó munkamenet értesítéssel.

**Részleges vagy kísérleti**

- **Hardveres H.264-dekódolás:** az emulátor dekóderével jó képet ad, a Xiaomi (Snapdragon) dekóderén nem volt
  próbálható, ezért alapból ki van kapcsolva.
- **Nyomtató:** az app átadja, és a beérkező PDF-re megnyílik az Android nyomtatási ablaka. Azt viszont, hogy a Windows
  valóban PDF-et küld-e, nem tudtam ellenőrizni, mert a próbához használt xrdp nem támogatja a nyomtatást.
- **Távoli asztali átjáró, egyetlen távoli program futtatása, terheléselosztó:** beállítható, a FreeRDP támogatja, de nem volt
  hozzá kiszolgáló.
- **Wake-on-LAN:** a csomag kimegy, és a tartalma helyes (elfogva ellenőriztem), de valódi gépet nem ébresztettem vele.

- **Emoji KRdp-n:** RDP-n a KRdp hibásan jeleníti meg; ez a kiszolgáló oldalán dől el. Az ékezetes betűk jók.
- **Pause billentyű RDP-n:** a kódja nem jut át helyesen, a gomb nem csinál semmit.

**Kimaradt**

- USB-, soros- és intelligenskártya-átirányítás: root nélküli telefonon nem reális, vagy nincs hozzá eszköz.
- Fájlok másolása vágólapon át: helyette a „Telefon” meghajtó vagy az SFTP.
- VNC-hang és VNC-fájlátvitel: nincs rá egységes szabvány; fájlokhoz az SFTP.
- SPICE és RustDesk-szerű protokoll: az indoklás a [`TERV.md`](TERV.md)-ben.
- Felhőn át való elérés: szándékosan nincs.

**Nem volt kipróbálható**

- Az 1.1.0-s változat valódi telefonon: az 1.0.0 egy Xiaomi 11T Pro telefonon már futott és kapcsolódott, az ottani hiba
  javítását viszont csak emulátoron, az x86_64-es csomaggal tudtam ellenőrizni. A valós sebességről, az
  akkumulátorhasználatról és a HyperOS háttérkezeléséről nincs adat.
- Valódi Windows és GNOME kiszolgáló.
- Bluetooth-billentyűzet és -egér, valódi érintőképernyő (a többujjas mozdulatokat szimulált érintéssel próbáltam).

## Fordítás forrásból

Szükséges: Linux, JDK (a kiadás a 25-össel készült), Android SDK (platform 37.2, build-tools 37.0.0, NDK 29, CMake), valamint `git`, `curl`, `perl`,
`make`, `pkg-config`. A szkriptek a projekten belüli `.tools/` könyvtárat használják; ha az SDK máshol van, állítsd be az
`ANDROID_HOME` változót.

```bash
source scripts/env.sh                  # ANDROID_HOME, GRADLE_USER_HOME, PATH
scripts/fetch-sources.sh               # natív források, SHA-256 ellenőrzéssel
scripts/build-native.sh arm64-v8a      # FreeRDP, libvncclient, OpenSSL, FFmpeg …
scripts/build-native.sh x86_64         # csak emulátorhoz
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:connectedDebugAndroidTest   # nyelvváltás, csatlakoztatott készüléken vagy emulátoron
./gradlew :app:assembleRelease         # app/build/outputs/apk/release/
```

A kiadási aláíráshoz a projekt gyökerében `keystore.properties` kell (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`). Enélkül a csomagot a debug kulcs írja alá. A kulcstár és a jelszava nincs a repóban; frissítést csak
ugyanazzal a kulccsal aláírva fogad el a telefon.

### A git-történetről

A nyilvános közzététel előtt a teljes történetet átnéztem jelszó, kulcs, token, aláírókulcs, belső cím és személyes adat
után. Titok nem volt benne. A commitokban szereplő e-mail-címet a GitHub „noreply” címére, a `.gitignore` egyik belső
mappanevét általános bejegyzésre cseréltem; a történet többi része, a commitok sorrendje és dátuma változatlan. Azért
nem kezdtem tiszta repóval, mert a két apróság eltávolítása után a fejlesztés menete is nyilvános lehet.

## Licenc

GPL-3.0 vagy újabb ([`LICENSE`](LICENSE)). A felhasznált könyvtárak: [`LICENCEK.md`](LICENCEK.md).
