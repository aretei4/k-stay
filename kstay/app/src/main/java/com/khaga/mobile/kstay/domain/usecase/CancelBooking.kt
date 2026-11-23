package com.khaga.mobile.kstay.domain.usecase

import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.util.Dates
import javax.inject.Inject

/**
 * Cancel or no-show. The booking is kept so reports stay honest, any retained
 * amount is recorded as a payment, and the rooms are released — the overlap rule
 * only counts CONFIRMED and CHECKED_IN stays.
 */
class CancelBooking @Inject constructor(
    private val bookingRepository: BookingRepository,
) {

    suspend operator fun invoke(
        bookingId: Long,
        noShow: Boolean,
        retainedPaise: Long,
        mode: PaymentMode = PaymentMode.CASH,
    ): Boolean {
        val detail = bookingRepository.detail(bookingId) ?: return false
        if (detail.item.booking.status == BookingStatus.CHECKED_OUT) return false

        val retained = retainedPaise
            .takeIf { it > 0 }
            ?.let {
                PaymentEntity(
                    bookingId = bookingId,
                    amount = it,
                    mode = mode,
                    paidAt = Dates.now(),
                    note = if (noShow) "Retained on no-show" else "Retained on cancellation",
                )
            }

        bookingRepository.cancel(
            bookingId = bookingId,
            status = if (noShow) BookingStatus.NO_SHOW else BookingStatus.CANCELLED,
            retained = retained,
        )
        return true
    }
}
