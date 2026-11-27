package com.khaga.mobile.kstay.domain.print

/* ------------------------------------------------------------------ *
 * Conventions, as everywhere else in the app
 *   dates  : epoch day (Long)
 *   money  : paise (Long)
 *   times  : epoch millis (Long)
 * ------------------------------------------------------------------ */

/**
 * Everything that appears on a bill, already resolved — no entities, no DAOs, no
 * Android types. One of these is built once per print and then handed to the
 * receipt renderer, the PDF writer and the on-screen bill alike, which is what
 * makes PN-5 ("same totals on receipt, PDF and screen") true by construction
 * rather than by three places agreeing to do the same arithmetic.
 *
 * Amounts are paise and are never formatted here (PN-6).
 */
data class BillData(
    val hotel: HotelInfo,
    val billNo: String,
    val printedAt: Long,
    val guest: GuestInfo,
    val stay: StayInfo,
    val lines: List<BillLine>,
    /** A positive magnitude; it is subtracted, never added. */
    val discount: Long,
    val taxes: List<TaxLine>,
    val payments: List<PaymentLine>,
    val footer: String,
    val duplicate: Boolean,
) {
    val subtotal: Long get() = lines.sumOf { it.amount }

    val total: Long get() = subtotal - discount

    val paid: Long get() = payments.sumOf { it.amount }

    /** Positive: the guest owes. Negative: the hotel owes a refund. */
    val balance: Long get() = total - paid

    val settled: Boolean get() = balance == 0L
}

data class HotelInfo(
    val name: String,
    val address: String,
    val phone: String,
    val gstin: String?,
)

data class GuestInfo(
    val name: String,
    /** Already masked when the owner asked for masking; renderers print it as-is. */
    val mobile: String,
    val sourceName: String,
    val otaRef: String?,
)

data class StayInfo(
    val roomNumbers: List<String>,
    val roomTypeLabel: String,
    val checkInDay: Long,
    val checkOutDay: Long,
    /** Actual arrival / departure stamps when the booking has them. */
    val arrivedAt: Long?,
    val departedAt: Long?,
    val nights: Int,
    val guests: Int,
)

data class BillLine(val label: String, val amount: Long)

data class TaxLine(val label: String, val amount: Long)

data class PaymentLine(val day: Long, val modeLabel: String, val amount: Long)

/** What a print attempt ended as. Never an exception: staff see a message. */
sealed interface PrintResult {
    data object Success : PrintResult
    data class Failed(val reason: PrintError, val detail: String? = null) : PrintResult
}

enum class PrintError {
    NOT_CONFIGURED,
    PERMISSION_DENIED,
    BLUETOOTH_OFF,
    DEVICE_NOT_FOUND,
    CONNECTION_TIMEOUT,
    PRINTER_ERROR,
    CANCELLED,
}
