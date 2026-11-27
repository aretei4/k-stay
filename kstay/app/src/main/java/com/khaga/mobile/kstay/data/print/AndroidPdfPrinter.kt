package com.khaga.mobile.kstay.data.print

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.khaga.mobile.kstay.domain.print.PrintError
import com.khaga.mobile.kstay.domain.print.PrintResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Ordinary Wi-Fi printers through the Android print framework (PR-5, 8.5).
 *
 * The app renders a PDF and hands it over; Android shows the print dialog and
 * the phone's print service (built-in, Mopria, or the maker's plugin) does the
 * rest. That is why this path needs no permission and no printer setup, and why
 * copies are chosen in the system dialog rather than here.
 */
@Singleton
class AndroidPdfPrinter @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillPrinter {

    override val typeTag = "ANDROID_PDF"

    override suspend fun print(
        document: PrintDocument,
        settings: PrinterSettings,
        activity: Activity?,
    ): PrintResult {
        if (activity == null) return PrintResult.Failed(PrintError.CANCELLED)

        val file = runCatching { document.pdf() }
            .getOrElse { return PrintResult.Failed(PrintError.PRINTER_ERROR, it.message) }

        val attributes = PrintAttributes.Builder()
            .setMediaSize(
                when (settings.pdfPaperSize) {
                    PdfPaperSize.A4 -> PrintAttributes.MediaSize.ISO_A4
                    PdfPaperSize.A5 -> PrintAttributes.MediaSize.ISO_A5
                },
            )
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

        // PrintManager puts a dialog on screen, so it has to be the main thread.
        return withContext<PrintResult>(Dispatchers.Main) {
            val manager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return@withContext PrintResult.Failed(PrintError.PRINTER_ERROR, "No print service")

            suspendCancellableCoroutine { continuation ->
                val adapter = PdfAdapter(file, document.jobName) { printed ->
                    if (continuation.isActive) {
                        continuation.resume(
                            if (printed) PrintResult.Success
                            else PrintResult.Failed(PrintError.CANCELLED),
                        )
                    }
                }
                runCatching { manager.print(document.jobName, adapter, attributes) }
                    .onFailure {
                        if (continuation.isActive) {
                            continuation.resume(PrintResult.Failed(PrintError.PRINTER_ERROR, it.message))
                        }
                    }
            }
        }
    }

    /**
     * Streams an existing PDF file to whatever the user picked.
     *
     * Android has no built-in adapter for "print this PDF", only for printing a
     * view, so every app that prints a generated PDF writes this class.
     */
    private class PdfAdapter(
        private val file: File,
        private val jobName: String,
        private val onFinished: (printed: Boolean) -> Unit,
    ) : PrintDocumentAdapter() {

        private var wrote = false

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(jobName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            try {
                FileInputStream(file).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        input.copyTo(output)
                    }
                }
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                wrote = true
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (io: IOException) {
                callback.onWriteFailed(io.message)
            }
        }

        override fun onFinish() {
            onFinished(wrote)
        }
    }
}
