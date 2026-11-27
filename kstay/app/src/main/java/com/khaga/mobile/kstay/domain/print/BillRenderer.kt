package com.khaga.mobile.kstay.domain.print

import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.data.print.PrinterType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Align { LEFT, CENTER, RIGHT }

/**
 * One line of a receipt, still as text. Alignment and emphasis are intentions,
 * not spaces: the ESC/POS writer turns them into commands, and [asPlainText]
 * turns them into padding for a preview or a test.
 */
data class ReceiptLine(
    val text: String,
    val align: Align = Align.LEFT,
    val bold: Boolean = false,
    val doubleHeight: Boolean = false,
)

/**
 * [BillData] to receipt lines at a fixed character width (section 6.1).
 *
 * Pure Kotlin on purpose — no Android, no injection — so the layout a guest ends
 * up holding can be asserted in a plain unit test.
 *
 * Nothing is ever truncated (T4): a label too long to share a line with its
 * amount wraps, and the amount follows on its own right-aligned line.
 */
object BillRenderer {

    private val INDIA = Locale.Builder().setLanguage("en").setRegion("IN").build()
    private val date = DateTimeFormatter.ofPattern("dd-MM-yyyy", INDIA)
    private val time = DateTimeFormatter.ofPattern("h:mm a", INDIA)
    private val shortDate = DateTimeFormatter.ofPattern("dd-MM", INDIA)

    fun render(bill: BillData, settings: PrinterSettings): List<ReceiptLine> {
        val width = settings.paperWidth.chars
        val out = mutableListOf<ReceiptLine>()

        /* ---------------- header ---------------- */
        wrap(bill.hotel.name.uppercase(INDIA), width).forEach {
            out += ReceiptLine(it, Align.CENTER, bold = true)
        }
        wrap(bill.hotel.address, width).forEach { out += ReceiptLine(it, Align.CENTER) }
        if (bill.hotel.phone.isNotBlank()) {
            out += ReceiptLine("Ph: " + bill.hotel.phone, Align.CENTER)
        }
        if (settings.printGstin && !bill.hotel.gstin.isNullOrBlank()) {
            out += ReceiptLine("GSTIN: " + bill.hotel.gstin, Align.CENTER)
        }

        /* ---------------- bill info ---------------- */
        out += rule(width)
        if (bill.duplicate) out += ReceiptLine("DUPLICATE", Align.CENTER, bold = true)
        out += ReceiptLine(spread("Bill: " + bill.billNo, dateOf(bill.printedAt), width))
        out += ReceiptLine("Time: " + timeOf(bill.printedAt))

        /* ---------------- guest and stay ---------------- */
        out += rule(width)
        out += field("Guest", bill.guest.name, width)
        if (bill.guest.mobile.isNotBlank()) out += field("Mobile", bill.guest.mobile, width)
        out += field("Source", sourceLine(bill.guest), width)
        out += field("Room", roomLine(bill.stay), width)
        out += field("In", stamp(bill.stay.checkInDay, bill.stay.arrivedAt), width)
        out += field("Out", stamp(bill.stay.checkOutDay, bill.stay.departedAt), width)
        out += ReceiptLine(
            spread("Nights: " + bill.stay.nights, "Guests: " + bill.stay.guests, width),
        )

        /* ---------------- charges ---------------- */
        out += rule(width)
        bill.lines.forEach { out += row(it.label, amount(it.amount), width) }
        if (bill.discount != 0L) out += row("Discount", amount(-bill.discount), width)

        /* ---------------- totals ---------------- */
        out += rule(width)
        out += row("TOTAL", settings.currency.symbol + " " + amount(bill.total), width, bold = true)
        bill.taxes.forEach { out += row(it.label, amount(it.amount), width) }

        /* ---------------- payments ---------------- */
        bill.payments.forEach {
            out += row("Paid (" + it.modeLabel + ") " + shortDay(it.day), amount(it.amount), width)
        }
        out += row("BALANCE", amount(bill.balance), width, bold = true)
        if (bill.settled) {
            out += ReceiptLine("PAID", Align.CENTER, bold = true)
        } else if (bill.balance < 0) {
            out += ReceiptLine("REFUND DUE", Align.CENTER, bold = true)
        }

        /* ---------------- footer ---------------- */
        out += rule(width)
        settings.footerText.lines().take(FOOTER_LINES).filter { it.isNotBlank() }.forEach { line ->
            wrap(line.trim(), width).forEach { out += ReceiptLine(it, Align.CENTER) }
        }
        return out
    }

    /** The receipt as it would come out of the printer — for previews and tests. */
    fun asPlainText(lines: List<ReceiptLine>, width: Int): String =
        lines.joinToString("\n") { line ->
            when (line.align) {
                Align.LEFT -> line.text
                Align.CENTER -> line.text.lines().joinToString("\n") { center(it, width) }
                Align.RIGHT -> line.text.lines().joinToString("\n") { it.padStart(width) }
            }
        }

    /**
     * The advance receipt handed over when money is taken before check-out
     * (PR-2). It acknowledges payments and states what is still owed; it is not
     * a bill, and it deliberately carries no charge breakdown.
     */
    fun advanceReceipt(bill: BillData, settings: PrinterSettings): List<ReceiptLine> {
        val width = settings.paperWidth.chars
        val out = mutableListOf<ReceiptLine>()

        wrap(bill.hotel.name.uppercase(INDIA), width).forEach {
            out += ReceiptLine(it, Align.CENTER, bold = true)
        }
        wrap(bill.hotel.address, width).forEach { out += ReceiptLine(it, Align.CENTER) }
        if (bill.hotel.phone.isNotBlank()) out += ReceiptLine("Ph: " + bill.hotel.phone, Align.CENTER)

        out += rule(width)
        out += ReceiptLine("ADVANCE RECEIPT", Align.CENTER, bold = true)
        if (bill.duplicate) out += ReceiptLine("DUPLICATE", Align.CENTER, bold = true)
        out += ReceiptLine(spread("Ref: " + bill.billNo, dateOf(bill.printedAt), width))
        out += ReceiptLine("Time: " + timeOf(bill.printedAt))

        out += rule(width)
        out += field("Guest", bill.guest.name, width)
        if (bill.guest.mobile.isNotBlank()) out += field("Mobile", bill.guest.mobile, width)
        out += field("Room", roomLine(bill.stay), width)
        out += field(
            "Stay",
            dayText(bill.stay.checkInDay) + " to " + dayText(bill.stay.checkOutDay),
            width,
        )

        out += rule(width)
        out += row("Bill total", amount(bill.total), width)
        bill.payments.forEach {
            out += row("Received (" + it.modeLabel + ") " + shortDay(it.day), amount(it.amount), width)
        }

        out += rule(width)
        out += row(
            "RECEIVED",
            settings.currency.symbol + " " + amount(bill.paid),
            width,
            bold = true,
        )
        out += row("BALANCE", amount(bill.balance), width, bold = true)
        if (bill.settled) out += ReceiptLine("PAID IN FULL", Align.CENTER, bold = true)

        out += rule(width)
        settings.footerText.lines().take(FOOTER_LINES).filter { it.isNotBlank() }.forEach { line ->
            wrap(line.trim(), width).forEach { out += ReceiptLine(it, Align.CENTER) }
        }
        return out
    }

    /** Sample receipt for the Test print button (PR-7). */
    fun testPage(hotelName: String, settings: PrinterSettings, now: Long): List<ReceiptLine> {
        val width = settings.paperWidth.chars
        val target = when (settings.type) {
            PrinterType.BLUETOOTH -> settings.bluetoothName.ifBlank { settings.bluetoothAddress }
            PrinterType.NETWORK -> settings.ip + ":" + settings.port
            PrinterType.USB -> settings.usbName.ifBlank { "USB printer" }
            PrinterType.ANDROID -> "Android print service"
        }
        return buildList {
            wrap(hotelName.uppercase(INDIA), width).forEach {
                add(ReceiptLine(it, Align.CENTER, bold = true))
            }
            add(ReceiptLine("TEST PRINT", Align.CENTER, bold = true))
            add(rule(width))
            add(ReceiptLine(dateOf(now) + "  " + timeOf(now)))
            add(field("Printer", target.ifBlank { "-" }, width))
            add(field("Paper", settings.paperWidth.label + " (" + width + " chars)", width))
            add(rule(width))
            // A full-width ruler: a clipped right edge shows up here immediately.
            add(ReceiptLine((1..width).joinToString("") { (it % 10).toString() }))
            add(row("Sample item", amount(150_000), width))
            add(row("TOTAL", settings.currency.symbol + " " + amount(150_000), width, bold = true))
            add(rule(width))
            add(ReceiptLine("Printing works.", Align.CENTER))
        }
    }

    /* ---------------- building blocks ---------------- */

    private fun rule(width: Int) = ReceiptLine("-".repeat(width))

    /**
     * `Guest : Anil Das`, wrapped under the label when the value is long.
     *
     * The label is padded to a common width so the colons line up, but never
     * truncated to it: a label is a word the reader has to recognise, and
     * "Printe" is not one.
     */
    private fun field(label: String, value: String, width: Int): ReceiptLine {
        val tag = label.padEnd(LABEL_WIDTH) + ": "
        val room = (width - tag.length).coerceAtLeast(1)
        val parts = wrap(value, room)
        val continuation = " ".repeat(tag.length)
        return ReceiptLine(
            parts.mapIndexed { i, part -> if (i == 0) tag + part else continuation + part }
                .joinToString("\n"),
        )
    }

    /** `label        amount`, or the label wrapped with the amount beneath it. */
    private fun row(label: String, amount: String, width: Int, bold: Boolean = false): ReceiptLine {
        if (label.length + 1 + amount.length <= width) {
            return ReceiptLine(
                label + " ".repeat(width - label.length - amount.length) + amount,
                bold = bold,
            )
        }
        return ReceiptLine(
            (wrap(label, width) + amount.padStart(width)).joinToString("\n"),
            bold = bold,
        )
    }

    /** Two items pushed to opposite edges of one line. */
    private fun spread(left: String, right: String, width: Int): String {
        val gap = width - left.length - right.length
        return if (gap >= 1) left + " ".repeat(gap) + right else left + " " + right
    }

    private fun center(text: String, width: Int): String =
        if (text.length >= width) text else " ".repeat((width - text.length) / 2) + text

    /** Word wrap that falls back to hard splits for a single over-long word. */
    internal fun wrap(text: String, width: Int): List<String> {
        if (width <= 0) return listOf(text)
        if (text.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var line = StringBuilder()
        text.split(' ').filter { it.isNotEmpty() }.forEach { word ->
            var w = word
            while (w.length > width) {
                if (line.isNotEmpty()) {
                    lines += line.toString()
                    line = StringBuilder()
                }
                lines += w.take(width)
                w = w.drop(width)
            }
            when {
                w.isEmpty() -> Unit
                line.isEmpty() -> line.append(w)
                line.length + 1 + w.length <= width -> line.append(' ').append(w)
                else -> {
                    lines += line.toString()
                    line = StringBuilder(w)
                }
            }
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines.ifEmpty { listOf("") }
    }

    /** `3,000.00` — grouped, always two decimals, no currency symbol. */
    internal fun amount(paise: Long): String {
        val negative = paise < 0
        val abs = Math.abs(paise)
        return (if (negative) "-" else "") + group(abs / 100) + "." + "%02d".format(abs % 100)
    }

    /** Indian grouping: 1,00,000 rather than 100,000. */
    private fun group(value: Long): String {
        val digits = value.toString()
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val tail = digits.takeLast(3)
        return head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
    }

    private fun sourceLine(guest: GuestInfo): String =
        guest.otaRef?.takeIf { it.isNotBlank() }?.let { guest.sourceName + " / " + it }
            ?: guest.sourceName

    private fun roomLine(stay: StayInfo): String {
        val rooms = stay.roomNumbers.joinToString(", ").ifBlank { "-" }
        return if (stay.roomTypeLabel.isBlank()) rooms else rooms + " (" + stay.roomTypeLabel + ")"
    }

    /** The booked day, with the actual clock time when the stay recorded one. */
    private fun stamp(day: Long, at: Long?): String =
        if (at == null) dayText(day) else dayText(day) + " " + timeOf(at)

    private fun dayText(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(date)

    private fun shortDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(shortDate)

    private fun dateOf(millis: Long): String = local(millis).toLocalDate().format(date)

    /** Uppercase: a receipt reads "11:05 AM", not the locale's "11:05 am". */
    private fun timeOf(millis: Long): String = local(millis).format(time).uppercase(INDIA)

    private fun local(millis: Long) =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()

    private const val LABEL_WIDTH = 6
    private const val FOOTER_LINES = 2
}
