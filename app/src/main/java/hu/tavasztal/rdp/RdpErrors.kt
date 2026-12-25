package hu.tavasztal.rdp

/** A FreeRDP hibakódjai (freerdp/error.h) magyarul. */
object RdpErrors {
    private const val INFO = 0x10000
    private const val CONNECT = 0x20000

    fun isBadLogin(code: Int) = code in setOf(CONNECT or 0x14, CONNECT or 0x15, CONNECT or 0x09, CONNECT or 0x1B)
    fun isCancelled(code: Int) = code == CONNECT or 0x0B

    fun message(code: Int, fallback: String): String? = when (code) {
        0, INFO or 0x0B, INFO or 0x0C, INFO or 0x02 -> null // rendes kijelentkezés
        INFO or 0x01 -> "A távoli gép bontotta a kapcsolatot (rendszergazdai művelet)."
        INFO or 0x03, INFO or 0x1C -> "Tétlenség miatt a távoli gép bontotta a kapcsolatot."
        INFO or 0x04 -> "Letelt a bejelentkezésre adott idő."
        INFO or 0x05 -> "Máshonnan is bejelentkeztek ezzel a felhasználóval, ezért ez a kapcsolat megszakadt."
        INFO or 0x07 -> "A távoli gép elutasította a kapcsolatot."
        INFO or 0x09 -> "Ennek a felhasználónak nincs joga távoli bejelentkezéshez."
        INFO or 0x0A -> "A távoli gép nem fogad el mentett jelszót."
        INFO or 0x19 -> "A távoli gép leáll."
        INFO or 0x1A -> "A távoli gép újraindul."
        CONNECT or 0x04, CONNECT or 0x05 -> "A gépnév nem oldható fel."
        CONNECT or 0x06 -> "A gép nem érhető el. Be van kapcsolva, és engedélyezett rajta a Távoli asztal?"
        CONNECT or 0x07 -> "Az RDP-kapcsolat felépítése nem sikerült. Próbálj más felbontást vagy színmélységet."
        CONNECT or 0x08 -> "A TLS-kapcsolat nem jött létre, vagy a tanúsítványt nem fogadtad el."
        CONNECT or 0x0A, CONNECT or 0x16, CONNECT or 0x1A -> "Ennek a felhasználónak nincs joga távoli bejelentkezéshez."
        CONNECT or 0x0C -> "Nincs közös biztonsági mód. A profil Biztonság beállításánál válaszd az Automatikust."
        CONNECT or 0x0D -> "A hálózati kapcsolat megszakadt a kapcsolódás közben."
        CONNECT or 0x0E, CONNECT or 0x0F, CONNECT or 0x13 -> "A jelszó lejárt; előbb a gépnél kell megváltoztatni."
        CONNECT or 0x11 -> "A tartományvezérlő nem érhető el."
        CONNECT or 0x12 -> "A felhasználói fiók le van tiltva."
        CONNECT or 0x14, CONNECT or 0x15, CONNECT or 0x09, CONNECT or 0x1B -> "Hibás felhasználónév vagy jelszó."
        CONNECT or 0x17 -> "A fiók korlátozása nem engedi a belépést (például üres jelszó)."
        CONNECT or 0x18 -> "A fiók zárolva van a túl sok hibás próbálkozás miatt."
        CONNECT or 0x19 -> "A fiók lejárt."
        CONNECT or 0x1C -> "A távoli gép nem válaszolt időben."
        CONNECT or 0x1D -> "A távoli gép még indul, próbáld újra kicsit később."
        CONNECT or 0x1E -> "A távoli gép NLA-t követel. A profil Biztonság beállításánál válaszd az Automatikust."
        CONNECT or 0x1F -> "A távoli gép nem engedi az NTLM-hitelesítést."
        else -> "A kapcsolat megszakadt: ${fallback.ifBlank { "0x%08X".format(code) }}"
    }
}
