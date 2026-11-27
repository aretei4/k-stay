package com.khaga.mobile.kstay.data.print

import android.app.Activity
import com.khaga.mobile.kstay.data.local.dao.AppMetaDao
import com.khaga.mobile.kstay.data.local.dao.BillDao
import com.khaga.mobile.kstay.data.local.dao.PrintLogDao
import com.khaga.mobile.kstay.data.local.dao.PrintLogRow
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.data.local.entity.BillEntity
import com.khaga.mobile.kstay.data.local.entity.PrintLogEntity
import com.khaga.mobile.kstay.data.repository.AuthRepository
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.domain.print.BillData
import com.khaga.mobile.kstay.domain.print.BillDataFactory
import com.khaga.mobile.kstay.domain.print.BillRenderer
import com.khaga.mobile.kstay.domain.print.PrintError
import com.khaga.mobile.kstay.domain.print.PrintResult
import com.khaga.mobile.kstay.util.BillPdfGenerator
import com.khaga.mobile.kstay.util.Dates
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Everything between "staff tapped Print" and paper.
 *
 * It owns the three things a single printer implementation must not: which
 * number this bill carries, whether this is a reprint, and what went into the
 * print log (PR-8, PR-9).
 */
@Singleton
class PrintRepository @Inject constructor(
    private val billDao: BillDao,
    private val printLogDao: PrintLogDao,
    private val appMetaDao: AppMetaDao,
    private val bookingRepository: BookingRepository,
    private val setupRepository: SetupRepository,
    private val authRepository: AuthRepository,
    private val settingsStore: PrinterSettingsStore,
    private val pdfGenerator: BillPdfGenerator,
    private val bluetoothPrinter: BluetoothEscPosPrinter,
    private val networkPrinter: NetworkEscPosPrinter,
    private val usbPrinter: UsbEscPosPrinter,
    private val androidPrinter: AndroidPdfPrinter,
) {

    val settings: StateFlow<PrinterSettings> get() = settingsStore.settings

    fun save(value: PrinterSettings) = settingsStore.save(value)

    fun printHistory(bookingId: Long): Flow<List<PrintLogRow>> =
        printLogDao.observeForBooking(bookingId)

    /* ---------------- bill assembly ---------------- */

    /**
     * The bill for a booking, with its number allocated if it did not have one.
     *
     * [duplicate] is set from the print log, so the screen, the PDF and the
     * receipt all agree about whether this is a reprint.
     */
    suspend fun billFor(bookingId: Long): BillData? {
        val detail = bookingRepository.detail(bookingId) ?: return null
        val hotel = setupRepository.hotel() ?: return null
        val settings = settingsStore.current

        val provisional = BillDataFactory.build(
            hotel = hotel,
            detail = detail,
            settings = settings,
            billNo = "",
            printedAt = Dates.now(),
            duplicate = false,
        )

        val row = billRow(bookingId, provisional.total)
        val printedBefore = printLogDao.countBillPrints(row.id) > 0

        return provisional.copy(billNo = row.billNo, duplicate = printedBefore)
    }

    /** The existing bill row, or a new one with the next number in the series. */
    private suspend fun billRow(bookingId: Long, total: Long): BillEntity {
        billDao.byBooking(bookingId)?.let { existing ->
            // Charges edited after the first bill: keep the number, refresh the
            // total so the row still matches what was last handed over.
            if (existing.totalPaise != total) {
                billDao.updateTotal(existing.id, total)
                return existing.copy(totalPaise = total)
            }
            return existing
        }
        val billNo = nextBillNo()
        val entity = BillEntity(
            bookingId = bookingId,
            billNo = billNo,
            createdAt = Dates.now(),
            totalPaise = total,
        )
        return entity.copy(id = billDao.insert(entity))
    }

    /**
     * `KS-2611-0042` — one continuous series per install.
     *
     * The month is part of the label, not a reset point: a series that restarts
     * would repeat numbers that are already on paper in a guest's hand, and the
     * column is unique. Whether to reset each financial year is still open
     * (requirements section 13) and is a one-line change here.
     */
    private suspend fun nextBillNo(): String {
        val next = (appMetaDao.get(AppMetaEntity.KEY_BILL_SEQ)?.toIntOrNull() ?: 0) + 1
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_BILL_SEQ, next.toString()))
        val now = LocalDate.now()
        return "KS-%02d%02d-%04d".format(now.year % 100, now.monthValue, next)
    }

    /** The PDF for Share, built from the same data a print would use. */
    suspend fun pdfFor(bookingId: Long): File? {
        val bill = billFor(bookingId) ?: return null
        return pdfGenerator.create(bill, settingsStore.current)
    }

    /** A content:// uri for the share sheet; a file:// one would be rejected. */
    fun shareUri(file: File) = pdfGenerator.shareUri(file)

    /* ---------------- printing ---------------- */

    /**
     * Prints a booking bill and logs the attempt.
     *
     * Only a successful attempt is logged, so a failed print does not make the
     * next one say DUPLICATE on a bill the guest never received.
     */
    suspend fun printBill(bookingId: Long, activity: Activity?): PrintResult {
        val settings = settingsStore.current
        if (!settings.configured) return PrintResult.Failed(PrintError.NOT_CONFIGURED)

        val bill = billFor(bookingId)
            ?: return PrintResult.Failed(PrintError.PRINTER_ERROR, "Bill not found")
        val row = billDao.byBooking(bookingId)
            ?: return PrintResult.Failed(PrintError.PRINTER_ERROR, "Bill not found")

        val printer = printerFor(settings)
        val document = PrintDocument(
            jobName = "K-Stay bill " + bill.billNo,
            receipt = BillRenderer.render(bill, settings),
            pdf = { pdfGenerator.create(bill, settings) },
        )

        val result = printer.print(document, settings, activity)
        if (result is PrintResult.Success) {
            printLogDao.insert(
                PrintLogEntity(
                    billId = row.id,
                    printedAt = Dates.now(),
                    printerType = printer.typeTag,
                    printerName = printerName(settings),
                    copies = loggedCopies(settings),
                    userId = authRepository.currentUser.value?.id,
                    isDuplicate = bill.duplicate,
                    docKind = PrintLogEntity.DOC_BILL,
                ),
            )
        }
        return result
    }

    /**
     * The advance receipt for money already taken (PR-2).
     *
     * Logged as [PrintLogEntity.DOC_ADVANCE], so it never makes the final bill
     * print as a duplicate.
     */
    suspend fun printAdvanceReceipt(bookingId: Long, activity: Activity?): PrintResult {
        val settings = settingsStore.current
        if (!settings.configured) return PrintResult.Failed(PrintError.NOT_CONFIGURED)

        val bill = billFor(bookingId)
            ?: return PrintResult.Failed(PrintError.PRINTER_ERROR, "Booking not found")
        val row = billDao.byBooking(bookingId)
            ?: return PrintResult.Failed(PrintError.PRINTER_ERROR, "Booking not found")

        val lines = BillRenderer.advanceReceipt(bill, settings)
        val printer = printerFor(settings)
        val document = PrintDocument(
            jobName = "K-Stay advance receipt " + bill.billNo,
            receipt = lines,
            pdf = {
                pdfGenerator.createReceiptSheet(
                    lines = lines,
                    width = settings.paperWidth.chars,
                    settings = settings,
                    fileName = "advance_" + bill.billNo + ".pdf",
                )
            },
        )

        val result = printer.print(document, settings, activity)
        if (result is PrintResult.Success) {
            printLogDao.insert(
                PrintLogEntity(
                    billId = row.id,
                    printedAt = Dates.now(),
                    printerType = printer.typeTag,
                    printerName = printerName(settings),
                    copies = loggedCopies(settings),
                    userId = authRepository.currentUser.value?.id,
                    isDuplicate = false,
                    docKind = PrintLogEntity.DOC_ADVANCE,
                ),
            )
        }
        return result
    }

    /** The sample receipt from the Test print button (PR-7). */
    suspend fun testPrint(activity: Activity?): PrintResult {
        val settings = settingsStore.current
        if (!settings.configured) return PrintResult.Failed(PrintError.NOT_CONFIGURED)

        val hotelName = setupRepository.hotel()?.name ?: "K-Stay"
        val lines = BillRenderer.testPage(hotelName, settings, Dates.now())
        val document = PrintDocument(
            jobName = "K-Stay test print",
            receipt = lines,
            pdf = {
                pdfGenerator.createReceiptSheet(
                    lines = lines,
                    width = settings.paperWidth.chars,
                    settings = settings,
                    fileName = "test_print.pdf",
                )
            },
        )
        return printerFor(settings).print(document, settings, activity)
    }

    /**
     * How many copies this app asked for.
     *
     * The Android print dialog owns that number for an ordinary printer, so
     * recording the app setting there would log something that never happened.
     */
    private fun loggedCopies(settings: PrinterSettings): Int =
        if (settings.isThermal) settings.copies.coerceIn(1, PrinterSettings.MAX_COPIES) else 1

    private fun printerFor(settings: PrinterSettings): BillPrinter = when (settings.type) {
        PrinterType.BLUETOOTH -> bluetoothPrinter
        PrinterType.NETWORK -> networkPrinter
        PrinterType.USB -> usbPrinter
        PrinterType.ANDROID -> androidPrinter
    }

    private fun printerName(settings: PrinterSettings): String = when (settings.type) {
        PrinterType.BLUETOOTH -> settings.bluetoothName.ifBlank { settings.bluetoothAddress }
        PrinterType.NETWORK -> settings.ip + ":" + settings.port
        PrinterType.USB -> settings.usbName.ifBlank { "USB printer" } + " (" +
            "%04x:%04x".format(settings.usbVendorId, settings.usbProductId) + ")"
        PrinterType.ANDROID -> "Android print service"
    }

    /* ---------------- Bluetooth setup helpers ---------------- */

    fun pairedPrinters(): List<PairedPrinter> = bluetoothPrinter.pairedPrinters()

    /* ---------------- USB setup helpers ---------------- */

    fun attachedUsbPrinters(): List<UsbPrinter> = usbPrinter.attachedPrinters()

    fun usbAvailable(): Boolean = usbPrinter.usbAvailable()

    /** False once the cable is pulled, which is also when access is withdrawn. */
    fun usbAttached(): Boolean = usbPrinter.isAttached(settingsStore.current)

    fun hasUsbPermission(): Boolean = usbPrinter.hasPermission(settingsStore.current)

    /** Asks for access to the chosen printer; returns false if it is unplugged. */
    suspend fun requestUsbPermission(): Boolean {
        val device = usbPrinter.deviceFor(settingsStore.current) ?: return false
        return usbPrinter.requestPermission(device)
    }

    fun bluetoothAvailable(): Boolean = bluetoothPrinter.bluetoothAvailable()

    fun bluetoothOn(): Boolean = bluetoothPrinter.bluetoothOn()

    fun hasBluetoothPermission(): Boolean = bluetoothPrinter.hasConnectPermission()
}
