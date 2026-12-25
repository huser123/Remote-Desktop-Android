package hu.tavasztal.vnc

import android.graphics.Bitmap

/** A natív réteg (vnc_jni.c) ezeket hívja, mindig a hálózati szálon. A nevek és aláírások kötöttek. */
internal interface VncCallbacks {
    fun onSize(width: Int, height: Int)
    fun onUpdate(x: Int, y: Int, width: Int, height: Int)
    fun onCursor(argb: IntArray?, width: Int, height: Int, hotX: Int, hotY: Int)
    fun onClipboard(data: ByteArray, utf8: Boolean)
    fun onBell()
    fun onCertificate(subject: ByteArray, from: Long, until: Long, sha256: ByteArray): Boolean
    /** { felhasználó, jelszó } UTF-8-ban, vagy null, ha a felhasználó megszakította. */
    fun onCredentials(needUser: Boolean): Array<ByteArray>?
    fun onScreens(xywh: IntArray)
}

internal object VncNative {
    init { System.loadLibrary("tavasztal-vnc") }

    @JvmStatic external fun nativeCreate(cb: VncCallbacks, depth: Int): Long
    @JvmStatic external fun nativeConfigure(h: Long, host: ByteArray, port: Int, encodings: ByteArray, compress: Int, quality: Int, remoteCursor: Boolean, fingerprint: ByteArray?, timeout: Int)
    @JvmStatic external fun nativeConnect(h: Long): Int
    @JvmStatic external fun nativePoll(h: Long, timeoutMs: Int): Boolean
    @JvmStatic external fun nativeStop(h: Long)
    @JvmStatic external fun nativeDestroy(h: Long)
    @JvmStatic external fun nativePointer(h: Long, x: Int, y: Int, buttons: Int): Boolean
    @JvmStatic external fun nativeKey(h: Long, keysym: Int, down: Boolean): Boolean
    @JvmStatic external fun nativeClipboard(h: Long, utf8: ByteArray, latin1: ByteArray): Boolean
    @JvmStatic external fun nativeResize(h: Long, w: Int, height: Int): Boolean
    @JvmStatic external fun nativeRefresh(h: Long): Boolean
    @JvmStatic external fun nativeCopy(h: Long, bitmap: Bitmap, x: Int, y: Int, w: Int, height: Int): Boolean
    @JvmStatic external fun nativeInfo(h: Long): IntArray
    @JvmStatic external fun nativeDesktopName(h: Long): ByteArray
    @JvmStatic external fun nativeLastLog(h: Long): ByteArray

    const val OK = 0
    const val NETWORK = 1
    const val HANDSHAKE = 2
    const val CERT_REJECTED = 3
    const val CANCELLED = 4
}
