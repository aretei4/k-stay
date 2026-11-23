package com.khaga.mobile.kstay.data.local.dao

import androidx.room.Embedded
import com.khaga.mobile.kstay.data.local.entity.BookingEntity

/** One row of the booking list / search results, with everything the UI shows. */
data class BookingListItem(
    @Embedded val booking: BookingEntity,
    val guestName: String,
    val guestMobile: String,
    val sourceName: String,
    val sourceIsOta: Boolean,
    val roomNumbers: String?,
    val paidAmount: Long,
    val chargesAmount: Long,
) {
    /** Room charge plus extras and discounts. */
    val grossAmount: Long get() = booking.totalAmount + chargesAmount
    val balanceAmount: Long get() = grossAmount - paidAmount
}

/** One booked stretch on the room x date grid. */
data class CalendarCell(
    val bookingId: Long,
    val roomId: Long,
    val roomNo: String,
    val cellCheckIn: Long,
    val cellCheckOut: Long,
    val guestName: String,
    val sourceName: String,
    val status: String,
)

/** One guest's ID proof as the reports screen lists it. */
data class IdProofRow(
    val guestId: Long,
    val guestName: String,
    val idType: String?,
    val idNumber: String?,
    val frontPath: String?,
    val backPath: String?,
    val lastStayDay: Long?,
)

/** Revenue and commission for one booking source over a date range. */
data class SourceRevenueRow(
    val sourceId: Long,
    val sourceName: String,
    val commissionPct: Double,
    val bookingCount: Int,
    val roomNights: Long,
    val revenue: Long,
)
