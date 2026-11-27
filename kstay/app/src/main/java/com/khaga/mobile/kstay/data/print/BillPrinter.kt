package com.khaga.mobile.kstay.data.print

import android.app.Activity
import com.khaga.mobile.kstay.domain.print.PrintResult
import com.khaga.mobile.kstay.domain.print.ReceiptLine
import java.io.File

/**
 * One thing to print, carried in both forms a printer might want.
 *
 * Thermal printers take [receipt]; the Android print framework takes a PDF. The
 * PDF is a lambda so that nothing is rendered for a job that goes to a receipt
 * printer, which is the common case.
 */
class PrintDocument(
    val jobName: String,
    val receipt: List<ReceiptLine>,
    val pdf: suspend () -> File,
)

/**
 * A destination for a bill (section 8.1).
 *
 * [activity] is only ever used by the Android print framework, which genuinely
 * needs one to put its dialog on screen; a socket does not, and the thermal
 * implementations ignore it. Passing it through the interface is less pretence
 * than a provider that secretly holds an Activity for the lifetime of a
 * singleton.
 */
interface BillPrinter {

    /** As `print_log.printer_type` records it. */
    val typeTag: String

    suspend fun print(
        document: PrintDocument,
        settings: PrinterSettings,
        activity: Activity?,
    ): PrintResult
}
