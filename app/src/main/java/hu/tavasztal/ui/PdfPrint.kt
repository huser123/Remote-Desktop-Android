package hu.tavasztal.ui

import android.app.Activity
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import hu.tavasztal.R
import hu.tavasztal.tr
import java.io.File

/** A távoli gépről érkezett kész PDF átadása az Android nyomtatási párbeszédablakának (ott PDF-be is menthető). */
class PdfPrint(private val pdf: File, private val title: String) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, cb: LayoutResultCallback, extras: Bundle?) {
        if (cancel.isCanceled) return cb.onLayoutCancelled()
        cb.onLayoutFinished(PrintDocumentInfo.Builder(title).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
    }

    override fun onWrite(pages: Array<out PageRange>, dest: ParcelFileDescriptor, cancel: CancellationSignal, cb: WriteResultCallback) {
        try {
            pdf.inputStream().use { i -> ParcelFileDescriptor.AutoCloseOutputStream(dest).use { i.copyTo(it) } }
            cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: java.io.IOException) {
            cb.onWriteFailed(e.message)
        }
    }

    override fun onFinish() { pdf.delete() }

    companion object {
        fun show(a: Activity, pdf: File, from: String) {
            val title = tr(R.string.print_title, from)
            a.getSystemService(PrintManager::class.java).print(title, PdfPrint(pdf, "$title.pdf"), null)
        }
    }
}
