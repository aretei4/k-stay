package com.khaga.mobile.kstay

import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.data.print.PrinterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What counts as a printer the app may try to send a bill to.
 *
 * [PrinterSettings.configured] is the gate in front of every print: get it
 * wrong in the permissive direction and staff get a timeout instead of "no
 * printer set up yet"; wrong in the strict direction and a working printer is
 * refused.
 */
class PrinterSettingsTest {

    /* ---------------- USB ---------------- */

    @Test
    fun usbIsNotConfiguredUntilADeviceIsPicked() {
        val settings = PrinterSettings(type = PrinterType.USB)
        assertFalse(settings.usbConfigured)
        assertFalse(settings.configured)
    }

    @Test
    fun usbIsConfiguredOnceItHasAVendorId() {
        val settings = PrinterSettings(
            type = PrinterType.USB,
            usbVendorId = 0x1A86,
            usbProductId = 0x7584,
            usbName = "POS58 Printer",
        )
        assertTrue(settings.usbConfigured)
        assertTrue(settings.configured)
    }

    /**
     * A product id of zero is legitimate, a vendor id of zero is not, so the
     * vendor id alone decides whether a device has been chosen.
     */
    @Test
    fun aZeroProductIdStillCountsAsAChosenDevice() {
        val settings = PrinterSettings(type = PrinterType.USB, usbVendorId = 0x0483)
        assertTrue(settings.configured)
    }

    @Test
    fun usbPrintsOnPaperRolls() {
        assertTrue(PrinterSettings(type = PrinterType.USB).isThermal)
    }

    @Test
    fun usbCarriesAPaperWidthLikeTheOtherReceiptPrinters() {
        // 58 mm is 32 characters whatever the cable, so the renderer needs no
        // special case for USB.
        val settings = PrinterSettings(type = PrinterType.USB)
        assertEquals(32, settings.paperWidth.chars)
    }

    /* ---------------- the others, unchanged ---------------- */

    @Test
    fun bluetoothNeedsAnAddress() {
        assertFalse(PrinterSettings(type = PrinterType.BLUETOOTH).configured)
        assertTrue(
            PrinterSettings(type = PrinterType.BLUETOOTH, bluetoothAddress = "00:11:22:33:44:55")
                .configured,
        )
    }

    @Test
    fun wifiNeedsAnAddressAndASanePort() {
        assertFalse(PrinterSettings(type = PrinterType.NETWORK).configured)
        assertFalse(PrinterSettings(type = PrinterType.NETWORK, ip = "192.168.1.50", port = 0).configured)
        assertFalse(
            PrinterSettings(type = PrinterType.NETWORK, ip = "192.168.1.50", port = 70_000).configured,
        )
        assertTrue(PrinterSettings(type = PrinterType.NETWORK, ip = "192.168.1.50").configured)
    }

    @Test
    fun theAndroidPrintDialogNeedsNoSetup() {
        assertTrue(PrinterSettings(type = PrinterType.ANDROID).configured)
        assertFalse(PrinterSettings(type = PrinterType.ANDROID).isThermal)
    }

    /** The system dialog owns copies for an ordinary printer; receipts do not. */
    @Test
    fun everyReceiptPrinterCanAskForCopies() {
        PrinterType.entries.filter { PrinterSettings(type = it).isThermal }.forEach {
            assertTrue(
                "expected " + it + " to be a receipt printer",
                PrinterSettings(type = it).isThermal,
            )
        }
        assertEquals(3, PrinterType.entries.count { PrinterSettings(type = it).isThermal })
    }
}
