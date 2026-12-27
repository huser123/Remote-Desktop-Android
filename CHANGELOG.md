# Változások

A kiadott csomagok: [Releases](https://github.com/huser123/Remote-Desktop-Android/releases).

## 1.1.1 (2026. december 27.)

**Az első nyilvános kiadás.** Az eltérések az 1.1.0-s próbaváltozathoz képest:

**Az 1.1.0 megszüntetett korlátai**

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

---

Az alábbi két változat a nyilvános kiadás előtt készült, letölthető csomag nincs hozzájuk.

## 1.1.0 (2026. december 25.)

- **Javítva: csak nagybetű jött, a számok helyett pedig jelek** (hibajelentés Xiaomi 11T Pro telefonról). Pontosan ezt adja,
  ha a távoli gépen beragadt a Shift. A KDE távoli asztala (KRdp, KWin) ezt az állapotot új kapcsolatban is megtartja, és
  csak egy teljes Shift-leütés oldja fel. Az app a szöveget karakterként, Shift nélkül küldi, ezért a hiba magától nem
  múlt el. Az új változat gépelés előtt leüti, majd felengedi a Shiftet és a Ctrl-t: az első leütéskor, új kapcsolat vagy
  alkalmazásváltás után, illetve 10 másodperc szünetet követően. RDP-nél és VNC-nél is így tesz.
- **Javítva:** ha külső billentyűzeten lenyomott gomb mellett váltottál másik appra, a gomb a távoli gépen lenyomva maradt.
- **Új: angol és magyar felület.** A rendszer nyelvét követi, de a Beállításokban kézzel is választható.

## 1.0.0 (2026. december 25.)

Az első elkészült változat.
