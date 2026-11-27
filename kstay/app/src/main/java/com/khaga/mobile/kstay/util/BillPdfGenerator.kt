package com.khaga.mobile.kstay.util

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.domain.print.BillData
import com.khaga.mobile.kstay.domain.print.BillRenderer
import com.khaga.mobile.kstay.domain.print.ReceiptLine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The bill as a PDF, written with the platform PdfDocument so the app needs no
 * PDF library (FR-9, section 6.2).
 *
 * The same file is what Share sends and what the Android print framework prints
 * (PR-5), and it is laid out from the same [BillData] the receipt renderer and
 * the on-screen bill use, so the three cannot drift apart (PN-5).
 */
@Singleton
class BillPdfGenerator @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /** The invoice-style bill, at the paper size in settings. */
    suspend fun create(bill: BillData, settings: PrinterSettings): File = withContext(Dispatchers.IO) {
        val size = settings.pdfPaperSize
        val document = PdfDocument()
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(size.widthPt, size.heightPt, 1).create(),
        )
        val canvas = page.canvas

        val title = paint(15f, bold = true)
        val body = paint(9.5f)
        val bodyBold = paint(9.5f, bold = true)
        val small = paint(8f).also { it.color = MUTED }

        val left = MARGIN
        val right = size.widthPt - MARGIN
        var y = MARGIN + 14f

        /* ---------------- header ---------------- */
        canvas.drawText(bill.hotel.name, left, y, title)
        if (bill.duplicate) {
            val tag = "DUPLICATE"
            canvas.drawText(tag, right - bodyBold.measureText(tag), y, bodyBold)
        }
        y += 15f
        canvas.drawText(bill.hotel.address, left, y, small)
        if (bill.hotel.phone.isNotBlank()) {
            y += 12f
            canvas.drawText("Phone " + bill.hotel.phone, left, y, small)
        }
        if (settings.printGstin && !bill.hotel.gstin.isNullOrBlank()) {
            y += 12f
            canvas.drawText("GSTIN " + bill.hotel.gstin, left, y, small)
        }

        y += 20f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 20f

        /* ---------------- bill and guest ---------------- */
        canvas.drawText(bill.guest.name, left, y, bodyBold)
        val billLabel = "Bill " + bill.billNo
        canvas.drawText(billLabel, right - body.measureText(billLabel), y, body)
        y += 13f
        if (bill.guest.mobile.isNotBlank()) canvas.drawText(bill.guest.mobile, left, y, small)
        val dateLabel = Dates.timestamp(bill.printedAt)
        canvas.drawText(dateLabel, right - small.measureText(dateLabel), y, small)
        y += 13f
        canvas.drawText(sourceText(bill), left, y, small)

        y += 20f
        canvas.drawText(stayText(bill), left, y, small)

        y += 22f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 20f

        /* ---------------- charges ---------------- */
        bill.lines.forEach { line ->
            y = row(canvas, left, right, y, line.label, money(line.amount, settings), body)
        }
        if (bill.discount != 0L) {
            y = row(canvas, left, right, y, "Discount", money(-bill.discount, settings), body)
        }
        bill.taxes.forEach { tax ->
            y = row(canvas, left, right, y, tax.label, money(tax.amount, settings), small)
        }

        y += 6f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 18f
        y = row(canvas, left, right, y, "Total", money(bill.total, settings), bodyBold)

        /* ---------------- payments ---------------- */
        bill.payments.forEach { payment ->
            y = row(
                canvas,
                left,
                right,
                y,
                Dates.dayMonth(payment.day) + " · " + payment.modeLabel,
                money(payment.amount, settings),
                small,
            )
        }

        y += 6f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 18f
        row(
            canvas,
            left,
            right,
            y,
            when {
                bill.balance > 0 -> "Balance due"
                bill.balance < 0 -> "Refund due"
                else -> "Paid in full"
            },
            money(if (bill.balance == 0L) bill.paid else Math.abs(bill.balance), settings),
            bodyBold,
        )

        bill.footer.lines().firstOrNull()?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText(it, left, size.heightPt - MARGIN, small)
        }

        document.finishPage(page)
        writeOut(document, "bill_" + bill.billNo + ".pdf")
    }

    /**
     * A receipt rendered as monospaced text on paper — the test print for an
     * ordinary printer, where the ESC/POS path does not apply.
     */
    suspend fun createReceiptSheet(
        lines: List<ReceiptLine>,
        width: Int,
        settings: PrinterSettings,
        fileName: String,
    ): File = withContext(Dispatchers.IO) {
        val size = settings.pdfPaperSize
        val document = PdfDocument()
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(size.widthPt, size.heightPt, 1).create(),
        )
        val mono = Paint().apply {
            isAntiAlias = true
            textSize = 9f
            color = INK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        var y = MARGIN + 10f
        BillRenderer.asPlainText(lines, width).lines().forEach { line ->
            page.canvas.drawText(line, MARGIN, y, mono)
            y += 11f
        }
        document.finishPage(page)
        writeOut(document, fileName)
    }

    fun shareUri(file: File) =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    private fun writeOut(document: PdfDocument, fileName: String): File {
        val dir = File(context.cacheDir, "bills").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun sourceText(bill: BillData): String =
        bill.guest.otaRef?.takeIf { it.isNotBlank() }
            ?.let { bill.guest.sourceName + " · " + it }
            ?: bill.guest.sourceName

    private fun stayText(bill: BillData): String {
        val stay = bill.stay
        return "Room " + stay.roomNumbers.joinToString(", ") + " · " +
            Dates.dayMonthYear(stay.checkInDay) + " to " + Dates.dayMonthYear(stay.checkOutDay) +
            " · " + stay.nights + " night(s) · " + stay.guests + " guest(s)"
    }

    /** Receipt-style digits with the owner's chosen symbol, not the locale's. */
    private fun money(paise: Long, settings: PrinterSettings): String =
        settings.currency.symbol + " " + BillRenderer.amount(paise)

    private fun row(
        canvas: android.graphics.Canvas,
        left: Float,
        right: Float,
        y: Float,
        label: String,
        amount: String,
        paint: Paint,
    ): Float {
        canvas.drawText(label, left, y, paint)
        canvas.drawText(amount, right - paint.measureText(amount), y, paint)
        return y + 16f
    }

    private fun paint(size: Float, bold: Boolean = false) = Paint().apply {
        isAntiAlias = true
        textSize = size
        color = INK
        typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun linePaint() = Paint().apply {
        color = 0xFFE6EAF0.toInt()
        strokeWidth = 1f
    }

    private companion object {
        const val MARGIN = 36f
        const val INK = 0xFF111827.toInt()
        const val MUTED = 0xFF6B7280.toInt()
    }
}
