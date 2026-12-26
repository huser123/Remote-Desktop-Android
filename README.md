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

1. Másold a telefonra a `kiadas/TavAsztal-1.1.1-arm64-v8a.apk` fájlt (USB-n, vagy bármilyen fájlküldővel). A `kiadas`
   mappa nem része a git-repónak. A korábbi változatra rátelepíthető, a mentett kapcsolatok megmaradnak.
2. Nyisd meg a **Fájlkezelőben**. Az első alkalommal engedélyezd, hogy a Fájlkezelő ismeretlen appot telepíthessen,
   majd lépj vissza, és koppints a **Telepítés** gombra. A Xiaomi biztonsági ellenőrzése figyelmeztethet, mert az app
   nem az áruházból jön.
3. Az első kapcsolódáskor engedélyezd az értesítést: az tartja életben és onnan bontható a háttérben futó kapcsolat.
4. MIUI/HyperOS alatt a rendszer hajlamos leállítani a háttérben futó appokat. Ha a kapcsolat alkalmazásváltáskor
   megszakad: **Beállítások → Alkalmazások → TávAsztal → Akkumulátorkímélő → Nincs korlátozás**.

Számítógépről, bekapcsolt USB-hibakereséssel: `adb install kiadas/TavAsztal-1.1.1-arm64-v8a.apk` (Xiaomin ehhez a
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
Ctrl+Alt+Del), a vágólap begépelése és a kapcsolat adatai vannak. Bluetooth-billentyűzet és -egér is használható; a
Caps Lockot és a Num Lockot ilyenkor a telefon kezeli, a távoli gép zárjait a speciális billentyűk Caps gombja kapcsolja.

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
| Számok helyett jelek jönnek, vagy a betűk menüt nyitnak | A távoli gépen beragadt egy módosító (Shift, Ctrl, Alt, AltGr vagy Win). Az app ezt gépelés előtt magától feloldja. Ha valaki a távoli gépnél tényleg nyomva tartja a gombot, azt csak ott lehet elengedni. |
| Csak a kis- és nagybetűk cserélődnek fel | A távoli gépen be van kapcsolva a Caps Lock. A speciális billentyűk sorában koppints a **Caps** gombra. |
| Az emodzsi nem íródik be, és az app üzenetet ad | KRdp-n és xrdp-n az emodzsi a távoli vágólapon át megy, ezért a kapcsolat beállításainál a vágólapnak bekapcsolva kell lennie. |
| Régi Windows nem enged be | Biztonság és teljesítmény → Titkosítás: TLS. |

## Változások

### 1.1.1 (2026. december 26.)

**Az 1.1.0 ismert korlátai**

- **Beragadt Alt, AltGr és Win:** ugyanúgy magától feloldódik, mint a Shift és a Ctrl (gépelés előtt, új kapcsolat vagy
  alkalmazásváltás után, illetve 10 másodperc szünetet követően), RDP-n és VNC-n is. A magában leütött Alt a menüsorra
  ugrana, a Win a Start menüt nyitná, ezért a feloldás közben a Ctrl is leütődik: így egyik sem számít magányosnak.
- **Pause gomb RDP-n:** az app hibás kódot küldött. A KRdp és a Windows/xrdp mást vár; most mindkettő a sajátját kapja.
- **Emodzsi KRdp-n:** az app helyesen küldte, a KRdp vágja ketté a 16 bitnél hosszabb jeleket (`a😀b` helyett `a��b`). Az
  app ezeket mostantól a távoli vágólapon át illeszti be, majd visszateszi az eredeti tartalmat. Ugyanígy megy át xrdp-n az
  a jel, amely a munkamenet kiosztásában nincs benne; ezek korábban nyomtalanul elvesztek.

**Az átvizsgálás közben talált és javított hibák**

- Billentyűzet: magyar gépen a Ctrl+Z-ből Ctrl+Y lett RDP-n; VNC-n a nagybetű utáni `ő`, `ű` nagybetűként jött (a TigerVNC
  a Caps Lockot kapcsolta be); külső billentyűzeten a Caps Lock kiütötte önmagát, a számbillentyűzet tizedespontja törölt,
  a Ctrl+számbillentyűzet-plusz elveszett, a halott ékezetek nem működtek.
- Kapcsolat: SSH-alagúton át az RDP nem csatlakozott újra; a kapcsolódás közben elforgatott telefon mérete elveszett; az
  újracsatlakozás alatti koppintások utólag, egyszerre játszódtak le; IPv6-cím; a „Mégse” késése; végtelen próbálkozás, ha a
  VNC-kiszolgáló sok hibás jelszó után tiltott; a megjegyzett jelszóhoz a kérdésnél megadott név nem mentődött.
- Biztonság: az automatikus RDP-védelem már nem fogad el régi, a gépet nem igazoló titkosítást; a VNC nem küld jelszót
  olyan gépnek, amely korábban tanúsítvánnyal igazolta magát, most viszont nem; zárolt appból sem billentyű, sem vágólap nem
  jut a távoli gépre.
- Fájlok: a kapcsolatból kilépve vagy az appot bezárva a futó SFTP-átvitel végigmegy (az értesítésből leállítható); két
  gyors váltásnál rossz gép listája jelenhetett meg; azonos nevű fájlok felülírták egymást; túl hosszú nevek.
- Összeomlás: nagyon nagy távoli vágólap vagy kép, ismétlődő kapcsolat az importált fájlban, betelt tárhely.
- Egyéb: a zárolás nem dobja el a félbehagyott szerkesztést; a mikrofon háttérben is szól; több egyidejű munkamenet nyomatai
  nem keverednek; háromujjas mozdulat ugrása.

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

Kipróbálva Android 14-es emulátoron, helyben futó valódi kiszolgálókkal: KRdp és KWin 6.8.2, xrdp 0.10.6, FreeRDP shadow
(NLA), TigerVNC Xvnc 1.16.2, OpenSSH. Az 1.1.1-ben a billentyűzetet, a vágólapot, az újracsatlakozást, az elforgatást, az
SFTP-feltöltést, a zárolást és a frissítést próbáltam újra, a kiadási (R8-cal tömörített) csomaggal; a többi próba az
1.0.0-val készült.

**Működik, kipróbálva**

- RDP: NLA- és TLS-belépés, tanúsítványkérdés, H.264 (szoftveres dekódolás), egér, görgetés, billentyűk, két
  virtuális monitor, átméretezés a telefon elforgatásakor (kapcsolódás közben is), meghajtó-átirányítás mindkét irányban,
  vágólap (szöveg és kép) mindkét irányban, hang és mikrofon, kapcsolódás SSH-alagúton át, újracsatlakozás megszakadás után
  (alagúttal is, akár az SSH, akár csak az RDP-ág szakad meg).
- Beragadt módosítók: a távoli gépen beragasztott Alt, AltGr és Win mellett az 1.1.0 szövege elromlott vagy el sem jutott, az
  1.1.1-é hibátlan KRdp-n és TigerVNC-n, menü és Start menü nyílása nélkül. xrdp-n a Shift, Ctrl, Alt, Win és AltGr
  feloldását külön kliensből mértem.
- Pause: KRdp-n, xrdp-n és VNC-n is megérkezik. Ctrl+Z, Ctrl+Y, Ctrl+A, Ctrl+X magyar kiosztással is a helyén van.
- Emodzsi: KRdp-n (szövegmezőben és Konsole-ban), xrdp-n és VNC-n; összetett emodzsik, zászlók, gyors gépelés közben is
  sorrendben, utána az eredeti vágólap visszakerül.
- Nyelv: angol, magyar és német rendszernyelvvel, kézi választással és újraindítással; frissítés után a mentett
  kapcsolatok és a jelszó megmaradnak (1.0.0-ról és 1.1.0-ról is).
- VNC: titkosítatlan (figyelmeztetéssel) és TLS-es kapcsolat, jelszó, egér, billentyűzet, a távoli kép átméretezése,
  újracsatlakozás, figyelmeztetés megváltozott vagy hiányzó tanúsítványra.
- SFTP: belépés jelszóval és jelmondatos kulccsal, listázás, le- és feltöltés, mappa letöltése, névütközés kezelése,
  új mappa, átnevezés, törlés, feltöltés más app Megosztás menüjéből, az app bezárása után is.
- Kapcsolatkezelés: felvétel, szerkesztés, próba, export és import; titkosított jelszótárolás; alkalmazászár;
  háttérben futó munkamenet értesítéssel.

**Bizonyítottan külső korlátok**

- **A KRdp és az emodzsi:** a kiszolgáló a Unicode-eseményeket 16 bites egységenként alakítja át
  (`InputHandler::unicodeKeyboardEvent`), ezért a párban küldött jelekből két hibás karakter lesz. Az app helyesen küldi:
  egy külön, csak ezt a két eseményt elküldő FreeRDP-klienssel is ugyanez az eredmény. Az app a vágólapon át megkerüli;
  ha a kapcsolatnál a vágólap ki van kapcsolva, a jelet nem lehet átküldeni, és az app ezt jelzi.
- **Vágólap beillesztés után:** az app a szöveget vagy képet teszi vissza. Ha a távoli vágólapon formázott szöveg volt,
  abból a sima szöveg marad. Olyan terminálban (pl. xterm), ahol a Shift+Insert nem a vágólapot, hanem a kijelölést illeszti
  be, az emodzsi nem jelenik meg.
- **Caps Lock a távoli gépen:** a KRdp nem jelzi az állapotát, és a karaktereket is felcseréli tőle, ezért az app nem
  tudja magától észrevenni. A **Caps** gomb kikapcsolja.
- **PrtSc KDE-n:** a gomb megérkezik, de a Plasma maga használja: a képernyőfotó-programot nyitja meg.
- **Halvány színes szegély xrdp-n:** H.264 nélkül a kép jobb és alsó szélén az xrdp RemoteFX-kódolója hagyja; a FreeRDP
  asztali kliensében ugyanígy látszik.

**Kimaradt**

- USB-, soros- és intelligenskártya-átirányítás: root nélküli telefonon nem reális, vagy nincs hozzá eszköz.
- Fájlok másolása vágólapon át: helyette a „Telefon” meghajtó vagy az SFTP.
- VNC-hang és VNC-fájlátvitel: nincs rá egységes szabvány; fájlokhoz az SFTP.
- SPICE és RustDesk-szerű protokoll: az indoklás a [`TERV.md`](TERV.md)-ben.
- Felhőn át való elérés: szándékosan nincs.

**Nem volt kipróbálható**

Ezekről nem tudok hibát, de eszköz vagy kiszolgáló híján nem is igazoltam őket:

- Az 1.1.1-es változat valódi telefonon: az 1.0.0 egy Xiaomi 11T Pro telefonon már futott és kapcsolódott. A valós
  sebességről, az akkumulátorhasználatról és a HyperOS háttérkezeléséről nincs adat.
- Valódi Windows és GNOME kiszolgáló. A Pause és a módosítók ottani kezelése a protokoll-leíráson, illetve a GNOME
  forrásán alapul.
- Bluetooth-billentyűzet és -egér (a billentyűzetet az emulátor hardveres billentyűzetével próbáltam), valódi érintőképernyő
  (a többujjas mozdulatokat szimulált érintéssel próbáltam).
- Hardveres H.264-dekódolás a Snapdragon dekóderén: az emulátoréval jó képet ad, de alapból ki van kapcsolva.
- Nyomtatás végig: az app a nyomtatót átadja, és a beérkező PDF-re megnyílik az Android nyomtatási ablaka, de a próbához
  használt xrdp nem támogatja a nyomtatást.
- Az 1.1.1 néhány javítása, amelyet csak kódból vagy egységteszttel ellenőriztem: IPv6-cím, betelt tárhely, két egyidejű
  munkamenet nyomtatója, mikrofon a háttérben, halott ékezetek külső billentyűzeten.
- Távoli asztali átjáró, egyetlen távoli program futtatása, terheléselosztó: beállítható, a FreeRDP támogatja.
- Wake-on-LAN valódi gépen: a csomag kimegy, és a tartalma helyes (elfogva ellenőriztem).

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
