package com.khaga.mobile.kstay

import com.khaga.mobile.kstay.data.print.EscPos
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.data.print.PrinterType
import com.khaga.mobile.kstay.domain.print.Align
import com.khaga.mobile.kstay.domain.print.ReceiptLine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The bytes that actually reach a thermal printer (section 8.2). */
class EscPosTest {

    private val lines = listOf(
        ReceiptLine("SEA VIEW RESIDENCY", Align.CENTER, bold = true),
        ReceiptLine("Room 2 x 1,500.00       3,000.00"),
        ReceiptLine("PAID", Align.CENTER, bold = true),
    )

    /**
     * The whole point of building the document separately from the transport:
     * a receipt is the same bytes whether it goes out over Bluetooth, a socket
     * or a USB cable. Only the pipe differs.
     */
    @Test
    fun theSameReceiptGoesDownEveryCable() {
        val base = PrinterSettings(bluetoothAddress = "00:11:22:33:44:55")
        val bluetooth = EscPos.document(lines, base.copy(type = PrinterType.BLUETOOTH))
        val wifi = EscPos.document(lines, base.copy(type = PrinterType.NETWORK, ip = "192.168.1.50"))
        val usb = EscPos.document(lines, base.copy(type = PrinterType.USB, usbVendorId = 0x1A86))

        assertArrayEquals(bluetooth, wifi)
        assertArrayEquals(bluetooth, usb)
    }

    @Test
    fun everyReceiptStartsWithAnInitialise() {
        val bytes = EscPos.document(lines, PrinterSettings())
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals(0x40.toByte(), bytes[1])
    }

    @Test
    fun cuttingIsTheOwnersChoice() {
        val cut = EscPos.document(lines, PrinterSettings(cutPaper = true))
        val torn = EscPos.document(lines, PrinterSettings(cutPaper = false))
        assertTrue(cut.endsWith(byteArrayOf(0x1D, 0x56, 0x42, 0x00)))
        assertTrue(!torn.endsWith(byteArrayOf(0x1D, 0x56, 0x42, 0x00)))
        // Either way the paper is fed clear of the tear bar first.
        assertTrue(torn.endsWith(byteArrayOf(0x1B, 0x64, 0x04)))
    }

    @Test
    fun aCodePageIsSelectedOnlyWhenOneIsChosen() {
        val default = EscPos.document(lines, PrinterSettings(codePage = null))
        val chosen = EscPos.document(lines, PrinterSettings(codePage = 437))
        assertTrue(!default.contains(byteArrayOf(0x1B, 0x74)))
        assertTrue(chosen.contains(byteArrayOf(0x1B, 0x74, 437.toByte())))
    }

    @Test
    fun boldIsTurnedBackOffAfterTheLineItEmboldens() {
        val bytes = EscPos.document(listOf(ReceiptLine("TOTAL", bold = true)), PrinterSettings())
        assertTrue(bytes.contains(byteArrayOf(0x1B, 0x45, 0x01)))
        assertTrue(bytes.contains(byteArrayOf(0x1B, 0x45, 0x00)))
    }

    /** A line the renderer wrapped must still come out as separate printed lines. */
    @Test
    fun anEmbeddedNewlineBecomesTwoPrintedLines() {
        val bytes = EscPos.document(listOf(ReceiptLine("Guest : Very Long\n        Name")), PrinterSettings())
        assertEquals(2, bytes.count { it == 0x0A.toByte() })
    }

    /**
     * The receipt must survive a character the printer has never heard of.
     * The rupee sign is the one that matters here, and it is why "Rs." is the
     * default currency style.
     */
    @Test
    fun anUnprintableCharacterDoesNotFailTheBill() {
        val bytes = EscPos.document(
            listOf(ReceiptLine("TOTAL ₹ 3,400.00")),
            PrinterSettings(codePage = 437),
        )
        assertTrue("the rest of the line must survive", String(bytes).contains("3,400.00"))
    }

    /* ---------------- chunking (section 8.2) ---------------- */

    @Test
    fun aLongReceiptIsSentInSeveralChunks() {
        val big = ByteArray(1500) { 0x41 }
        val out = ByteArrayOutputStream()
        var pauses = 0
        EscPos.writeSlowly(out, big) { pauses++ }

        assertArrayEquals(big, out.toByteArray())
        // 1500 bytes at 512 per chunk is three writes, so two pauses between.
        assertEquals(2, pauses)
    }

    @Test
    fun aShortReceiptNeedsNoPause() {
        var pauses = 0
        EscPos.writeSlowly(ByteArrayOutputStream(), ByteArray(10)) { pauses++ }
        assertEquals(0, pauses)
    }

    private fun ByteArray.contains(needle: ByteArray): Boolean =
        indices.any { i -> i + needle.size <= size && copyOfRange(i, i + needle.size).contentEquals(needle) }

    private fun ByteArray.endsWith(needle: ByteArray): Boolean =
        size >= needle.size && copyOfRange(size - needle.size, size).contentEquals(needle)
}
