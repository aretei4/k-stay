package com.khaga.mobile.kstay.util

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.khaga.mobile.kstay.data.local.entity.ChargeType
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.domain.model.BookingDetail
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The check-out bill as an A4 PDF, written with the platform PdfDocument so the
 * app needs no PDF library. Shared on WhatsApp or sent to a printer (FR-9).
 */
@Singleton
class BillPdfGenerator @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun create(hotel: HotelEntity, detail: BookingDetail): File = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, 1).create())
        val canvas = page.canvas

        val title = paint(16f, bold = true)
        val body = paint(10f)
        val bodyBold = paint(10f, bold = true)
        val small = paint(8.5f).also { it.color = 0xFF6B7280.toInt() }

        var y = 56f
        val left = 44f
        val right = A4_WIDTH - 44f

        canvas.drawText(hotel.name, left, y, title)
        y += 16f
        canvas.drawText(hotel.address, left, y, small)
        y += 13f
        canvas.drawText("Phone ${hotel.phone}", left, y, small)
        if (detail.item.booking.gstInvoice && !hotel.gstin.isNullOrBlank()) {
            y += 13f
            canvas.drawText("GSTIN ${hotel.gstin}", left, y, small)
        }

        y += 26f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 22f

        val booking = detail.item.booking
        canvas.drawText(detail.guest.name, left, y, bodyBold)
        canvas.drawText(
            if (booking.gstInvoice) "Tax invoice ${booking.bookingNo}" else "Bill ${booking.bookingNo}",
            right - 150f,
            y,
            body,
        )
        y += 14f
        if (detail.guest.mobile.isNotBlank()) canvas.drawText(detail.guest.mobile, left, y, small)
        canvas.drawText(Dates.dayMonthYear(Dates.today()), right - 150f, y, small)

        y += 22f
        val nights = Dates.nights(booking.checkInDate, booking.checkOutDate)
        canvas.drawText(
            "Room ${detail.rooms.joinToString { it.roomNo }} · " +
                "${Dates.dayMonthYear(booking.checkInDate)} to ${Dates.dayMonthYear(booking.checkOutDate)} · " +
                "$nights night(s) · ${booking.adults} adult(s)",
            left,
            y,
            small,
        )

        y += 26f
        val roomNights = nights * detail.rooms.size.coerceAtLeast(1)
        val perNight = if (roomNights == 0) 0 else booking.totalAmount / roomNights
        y = row(canvas, left, right, y, "Room charges ($roomNights x ${Money.format(perNight)})", Money.format(booking.totalAmount), body)

        detail.charges.forEach { charge ->
            val label = charge.note ?: charge.type.name
            y = row(canvas, left, right, y, label, Money.format(charge.amount), body)
        }

        if (booking.gstInvoice) {
            val taxable = Math.round(detail.gross / (1 + GST_RATE / 100.0))
            y = row(canvas, left, right, y, "Taxable value", Money.format(taxable), small)
            y = row(canvas, left, right, y, "GST @ ${GST_RATE.toInt()}%", Money.format(detail.gross - taxable), small)
        }

        y += 6f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 20f
        y = row(canvas, left, right, y, "Total", Money.format(detail.gross), bodyBold)

        detail.payments.forEach { payment ->
            y = row(canvas, left, right, y, "${Dates.dayMonth(Dates.localDay(payment.paidAt))} · ${payment.mode.name}", Money.format(payment.amount), small)
        }

        y += 6f
        canvas.drawLine(left, y, right, y, linePaint())
        y += 20f
        val due = detail.balance
        row(canvas, left, right, y, if (due > 0) "Balance due" else "Paid in full", Money.format(if (due > 0) due else detail.paid), bodyBold)

        canvas.drawText("Thank you for staying with us.", left, A4_HEIGHT - 60f, small)

        document.finishPage(page)

        val dir = File(context.cacheDir, "bills").apply { mkdirs() }
        val file = File(dir, "bill_${booking.bookingNo}.pdf")
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        file
    }

    fun shareUri(file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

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
        val width = paint.measureText(amount)
        canvas.drawText(amount, right - width, y, paint)
        return y + 18f
    }

    private fun paint(size: Float, bold: Boolean = false) = Paint().apply {
        isAntiAlias = true
        textSize = size
        color = 0xFF111827.toInt()
        typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun linePaint() = Paint().apply {
        color = 0xFFE6EAF0.toInt()
        strokeWidth = 1f
    }

    companion object {
        /** A4 at 72 dpi, which is what PdfDocument works in. */
        private const val A4_WIDTH = 595
        private const val A4_HEIGHT = 842
        const val GST_RATE = 12.0
    }
}

/** Charge types never print their enum name on a bill. */
fun ChargeType.printable(): String = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
