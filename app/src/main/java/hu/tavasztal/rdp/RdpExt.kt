package hu.tavasztal.rdp

/** A native/jni/rdp_ext.c függvényei (ugyanabban a libfreerdp-android.so-ban). */
internal object RdpExt {
    @JvmStatic external fun setMonitors(inst: Long, count: Int, width: Int, height: Int): Boolean
    @JvmStatic external fun describe(inst: Long): String
    @JvmStatic external fun lastError(inst: Long): Int
    /** "operációs rendszer|protokollváltozat|NLA", lásd [RdpServerKind.of]. */
    @JvmStatic external fun server(inst: Long): String
    /** @param prefix 0x100: E0, 0x200: E1 */
    @JvmStatic external fun scancode(inst: Long, prefix: Int, code: Int, down: Boolean): Boolean
    /** 20 bites számlálók alulról: kiszolgált adatkérések, elért jelölők, megválaszolt korlátok ([clipboardSignal]). */
    @JvmStatic external fun clipboardCounters(inst: Long): Long
    /**
     * Visszajelzést kér arról, hol tart a kiszolgáló a vágólapüzeneteinkkel.
     * @param fence hamis: jelölő, akkor teljesül, ha minden eddigi ajánlatunkat nyugtázta; igaz: korlát, üres adatkérés,
     * amelynek válasza igazolja, hogy a korábban átadott tartalmat is feldolgozta
     */
    @JvmStatic external fun clipboardSignal(inst: Long, fence: Boolean): Boolean
    @JvmStatic external fun sendClipboardUtf8(inst: Long, utf8: ByteArray): Boolean
}
