package com.khaga.mobile.kstay

import com.khaga.mobile.kstay.data.print.CurrencyStyle
import com.khaga.mobile.kstay.data.print.PaperWidth
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.domain.print.BillData
import com.khaga.mobile.kstay.domain.print.BillLine
import com.khaga.mobile.kstay.domain.print.BillRenderer
import com.khaga.mobile.kstay.domain.print.GuestInfo
import com.khaga.mobile.kstay.domain.print.HotelInfo
import com.khaga.mobile.kstay.domain.print.PaymentLine
import com.khaga.mobile.kstay.domain.print.StayInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The receipt layout (section 6.1) and the test cases that go with it.
 *
 * No Android here: the renderer is deliberately pure, so what a guest ends up
 * holding can be asserted without a device.
 */
class BillRendererTest {

    /* ---------------- amounts (T10, PN-6) ---------------- */

    @Test
    fun amountsAlwaysCarryTwoDecimals() {
        assertEquals("3,000.00", BillRenderer.amount(300_000))
        assertEquals("0.00", BillRenderer.amount(0))
        assertEquals("1,800.50", BillRenderer.amount(180_050))
    }

    @Test
    fun amountsUseIndianGrouping() {
        assertEquals("1,00,000.00", BillRenderer.amount(10_000_000))
        assertEquals("999.00", BillRenderer.amount(99_900))
    }

    @Test
    fun discountsPrintNegative() {
        assertEquals("-200.00", BillRenderer.amount(-20_000))
    }

    /* ---------------- width (T4) ---------------- */

    @Test
    fun nothingOverflowsA58mmReceipt() {
        val text = plain(bill(), settings(PaperWidth.MM_58))
        text.lines().forEach { line ->
            assertTrue("too wide (" + line.length + "): " + line, line.length <= 32)
        }
    }

    @Test
    fun nothingOverflowsAn80mmReceipt() {
        val text = plain(bill(), settings(PaperWidth.MM_80))
        text.lines().forEach { line ->
            assertTrue("too wide (" + line.length + "): " + line, line.length <= 48)
        }
    }

    @Test
    fun longNamesWrapInsteadOfBeingCutOff() {
        val longName = "Shree Krishna Grand Residency and Banquet Hall"
        val longGuest = "Venkataramana Subrahmanyam Chandrasekhar"
        val text = plain(
            bill().copy(
                hotel = bill().hotel.copy(name = longName),
                guest = bill().guest.copy(name = longGuest),
            ),
            settings(PaperWidth.MM_58),
        )

        // Every word survives somewhere, and no line is over the paper width.
        longName.uppercase().split(' ').forEach {
            assertTrue("lost " + it, text.contains(it))
        }
        longGuest.split(' ').forEach { assertTrue("lost " + it, text.contains(it)) }
        text.lines().forEach { assertTrue(it.length <= 32) }
    }

    @Test
    fun aSingleUnbrokenWordIsSplitRatherThanLost() {
        val wrapped = BillRenderer.wrap("A".repeat(40), 32)
        assertEquals(2, wrapped.size)
        assertEquals(40, wrapped.sumOf { it.length })
    }

    /* ---------------- totals (T2, PN-5) ---------------- */

    @Test
    fun theTotalIsSubtotalLessDiscount() {
        val bill = bill()
        assertEquals(380_000, bill.subtotal)
        assertEquals(360_000, bill.total)
        assertEquals(360_000, bill.paid)
        assertEquals(0, bill.balance)
    }

    @Test
    fun aSettledBillSaysPaid() {
        val text = plain(bill(), settings(PaperWidth.MM_58))
        assertTrue(text.contains("PAID"))
        assertTrue(text.contains("3,600.00"))
    }

    @Test
    fun anUnpaidBillShowsTheBalanceAndNotPaid() {
        val text = plain(bill().copy(payments = emptyList()), settings(PaperWidth.MM_58))
        assertTrue(text.contains("BALANCE"))
        assertTrue(text.lines().none { it.trim() == "PAID" })
    }

    /* ---------------- reprints (T5) and GST (T9) ---------------- */

    @Test
    fun aReprintIsStamped() {
        val text = plain(bill().copy(duplicate = true), settings(PaperWidth.MM_58))
        assertTrue(text.contains("DUPLICATE"))
    }

    @Test
    fun anOriginalIsNotStamped() {
        assertTrue(!plain(bill(), settings(PaperWidth.MM_58)).contains("DUPLICATE"))
    }

    @Test
    fun gstinIsPrintedOnlyWhenTheSettingIsOn() {
        val on = plain(bill(), settings(PaperWidth.MM_58).copy(printGstin = true))
        val off = plain(bill(), settings(PaperWidth.MM_58).copy(printGstin = false))
        assertTrue(on.contains("21AAAAA0000A1Z5"))
        assertTrue(!off.contains("21AAAAA0000A1Z5"))
    }

    /* ---------------- currency (T10) ---------------- */

    @Test
    fun theCurrencySymbolFollowsTheSetting() {
        val rs = plain(bill(), settings(PaperWidth.MM_58).copy(currency = CurrencyStyle.RS))
        val sign = plain(
            bill(),
            settings(PaperWidth.MM_58).copy(currency = CurrencyStyle.RUPEE_SIGN),
        )
        assertTrue(rs.contains("Rs. 3,600.00"))
        assertTrue(sign.contains("₹ 3,600.00"))
    }

    /* ---------------- the advance receipt (PR-2) ---------------- */

    @Test
    fun theAdvanceReceiptShowsWhatIsStillOwed() {
        val part = bill().copy(payments = listOf(PaymentLine(day(20), "UPI", 180_000)))
        val text = BillRenderer.asPlainText(
            BillRenderer.advanceReceipt(part, settings(PaperWidth.MM_58)),
            32,
        )
        assertTrue(text.contains("ADVANCE RECEIPT"))
        assertTrue(text.contains("Rs. 1,800.00"))
        assertTrue(text.contains("BALANCE"))
        // An advance receipt is not a bill: no charge breakdown on it.
        assertTrue(!text.contains("Laundry"))
    }

    /* ---------------- the test page (PR-7) ---------------- */

    /** The emulator caught this one: a 7-character label came out as "Printe". */
    @Test
    fun fieldLabelsAreNeverTruncated() {
        val text = BillRenderer.asPlainText(
            BillRenderer.testPage("Sea View Residency", settings(PaperWidth.MM_58), STAMP),
            32,
        )
        assertTrue("the label is cut short: " + text, text.contains("Printer"))
        assertTrue(!text.contains("Printe:"))
    }

    @Test
    fun theClockReadsAsUppercaseOnPaper() {
        val text = plain(bill(), settings(PaperWidth.MM_58))
        val time = text.lines().first { it.startsWith("Time:") }
        assertTrue("expected AM/PM uppercase: " + time, time.contains("AM") || time.contains("PM"))
    }

    @Test
    fun theTestPageNamesAUsbPrinter() {
        val settings = PrinterSettings(
            type = com.khaga.mobile.kstay.data.print.PrinterType.USB,
            usbVendorId = 0x1A86,
            usbProductId = 0x7584,
            usbName = "POS58 Printer",
        )
        val text = BillRenderer.asPlainText(
            BillRenderer.testPage("Sea View Residency", settings, STAMP),
            32,
        )
        assertTrue(text.contains("POS58 Printer"))
        text.lines().forEach { assertTrue(it.length <= 32) }
    }

    @Test
    fun theTestPageFitsThePaperAndNamesIt() {
        val settings = settings(PaperWidth.MM_58)
        val text = BillRenderer.asPlainText(
            BillRenderer.testPage("Sea View Residency", settings, STAMP),
            32,
        )
        assertTrue(text.contains("TEST PRINT"))
        assertTrue(text.contains("58 mm"))
        text.lines().forEach { assertTrue(it.length <= 32) }
    }

    /* ---------------- fixtures ---------------- */

    private fun plain(bill: BillData, settings: PrinterSettings) =
        BillRenderer.asPlainText(BillRenderer.render(bill, settings), settings.paperWidth.chars)

    private fun settings(width: PaperWidth) = PrinterSettings(paperWidth = width)

    /** The worked example from the requirements: 3,000 + 600 + 200 - 200. */
    private fun bill() = BillData(
        hotel = HotelInfo(
            name = "Sea View Residency",
            address = "Station Road, Bhubaneswar",
            phone = "+91 9000000000",
            gstin = "21AAAAA0000A1Z5",
        ),
        billNo = "KS-2611-0042",
        printedAt = STAMP,
        guest = GuestInfo(name = "Anil Das", mobile = "98XXXXXX21", sourceName = "Direct", otaRef = null),
        stay = StayInfo(
            roomNumbers = listOf("102"),
            roomTypeLabel = "Standard",
            checkInDay = day(20),
            checkOutDay = day(22),
            arrivedAt = null,
            departedAt = null,
            nights = 2,
            guests = 2,
        ),
        lines = listOf(
            BillLine("Room 2 x 1,500.00", 300_000),
            BillLine("Food", 60_000),
            BillLine("Laundry", 20_000),
        ),
        discount = 20_000,
        taxes = emptyList(),
        payments = listOf(
            PaymentLine(day(20), "UPI", 180_000),
            PaymentLine(day(22), "UPI", 180_000),
        ),
        footer = PrinterSettings.DEFAULT_FOOTER,
        duplicate = false,
    )

    private fun day(dayOfMonth: Int) = LocalDate.of(2026, 11, dayOfMonth).toEpochDay()

    private companion object {
        /** A fixed instant, so the assertions do not depend on the clock. */
        const val STAMP = 1_764_046_500_000L
    }
}
