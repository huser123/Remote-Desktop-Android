package hu.tavasztal.rdp

/** A native/jni/rdp_ext.c függvényei (ugyanabban a libfreerdp-android.so-ban). */
internal object RdpExt {
    @JvmStatic external fun setMonitors(inst: Long, count: Int, width: Int, height: Int): Boolean
    @JvmStatic external fun describe(inst: Long): String
    @JvmStatic external fun lastError(inst: Long): Int
    @JvmStatic external fun sendClipboardUtf8(inst: Long, utf8: ByteArray): Boolean
}
