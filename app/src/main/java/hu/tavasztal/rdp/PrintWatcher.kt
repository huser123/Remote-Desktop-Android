package hu.tavasztal.rdp

import android.os.FileObserver
import java.io.File

/** A FreeRDP Android nyomtató-háttere a kész PDF-et ebbe a mappába írja. */
class PrintWatcher(private val dir: File, private val onJob: (File) -> Unit) : FileObserver(dir, CLOSE_WRITE) {
    override fun onEvent(event: Int, path: String?) {
        if (path != null && path.endsWith(".pdf")) File(dir, path).takeIf { it.length() > 0 }?.let(onJob)
    }
}
