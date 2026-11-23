package com.khaga.mobile.kstay.domain.usecase

import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.ChargeEntity
import com.khaga.mobile.kstay.data.local.entity.ChargeType
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.domain.model.CheckOutResult
import com.khaga.mobile.kstay.util.Dates
import javax.inject.Inject

/** FR-9. Extra charges and discounts, the balance, then the room is free. */
class CheckOutBooking @Inject constructor(
    private val bookingRepository: BookingRepository,
) {

    /** One line the front desk added on the check-out screen. */
    data class ChargeLine(val type: ChargeType, val label: String, val amountPaise: Long)

    suspend operator fun invoke(
        bookingId: Long,
        lines: List<ChargeLine>,
        collected: Long,
        mode: PaymentMode,
        gstInvoice: Boolean,
    ): CheckOutResult {
        val detail = bookingRepository.detail(bookingId)
            ?: return CheckOutResult.Invalid("This booking no longer exists")

        if (detail.item.booking.status != BookingStatus.CHECKED_IN) {
            return CheckOutResult.Invalid("Only an in-house booking can be checked out")
        }
        if (collected < 0) return CheckOutResult.Invalid("The collected amount cannot be negative")

        val now = Dates.now()
        val charges = lines
            .filter { it.amountPaise != 0L }
            .map {
                ChargeEntity(
                    bookingId = bookingId,
                    type = it.type,
                    // A discount is stored negative so totals stay a plain sum.
                    amount = if (it.type == ChargeType.DISCOUNT) -Math.abs(it.amountPaise) else it.amountPaise,
                    note = it.label,
                    createdAt = now,
                )
            }

        val payment = collected
            .takeIf { it > 0 }
            ?.let {
                PaymentEntity(
                    bookingId = bookingId,
                    amount = it,
                    mode = mode,
                    paidAt = now,
                    note = "Settlement",
                )
            }

        bookingRepository.settleAndCheckOut(bookingId, charges, payment, gstInvoice)
        return CheckOutResult.Success(bookingId)
    }
}
