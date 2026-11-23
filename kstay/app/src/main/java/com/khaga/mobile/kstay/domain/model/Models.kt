package com.khaga.mobile.kstay.domain.model

import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import com.khaga.mobile.kstay.data.local.dao.SourceRevenueRow
import com.khaga.mobile.kstay.data.local.entity.ChargeEntity
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.local.entity.RoomEntity

/** Everything the booking detail screen shows, in one object. */
data class BookingDetail(
    val item: BookingListItem,
    val guest: GuestEntity,
    val rooms: List<RoomEntity>,
    val charges: List<ChargeEntity>,
    val payments: List<PaymentEntity>,
) {
    val gross: Long get() = item.grossAmount
    val paid: Long get() = item.paidAmount
    val balance: Long get() = item.balanceAmount
}

/** What the user typed on the booking form. */
data class BookingDraft(
    val id: Long = 0,
    val sourceId: Long,
    val otaRef: String?,
    val guestName: String,
    val guestMobile: String,
    val adults: Int,
    val children: Int,
    val roomIds: List<Long>,
    val checkIn: Long,
    val checkOut: Long,
    val totalAmount: Long,
    val advanceAmount: Long,
    val advanceMode: PaymentMode,
    val notes: String?,
)

sealed interface SaveBookingResult {
    data class Success(val bookingId: Long) : SaveBookingResult
    data class RoomTaken(val roomNumbers: List<String>) : SaveBookingResult
    data object DuplicateOtaRef : SaveBookingResult
    data class Invalid(val message: String) : SaveBookingResult
}

sealed interface CheckInResult {
    data object Success : CheckInResult
    /** An early check-in on a room someone is still in. */
    data class RoomOccupied(val roomNumbers: List<String>) : CheckInResult
    data class Invalid(val message: String) : CheckInResult
}

sealed interface CheckOutResult {
    data class Success(val bookingId: Long) : CheckOutResult
    data class Invalid(val message: String) : CheckOutResult
}

/** The today cards on the dashboard (FR-4). */
data class DashboardSummary(
    val arrivals: List<BookingListItem>,
    val departures: List<BookingListItem>,
    val inHouse: List<BookingListItem>,
    val freeRooms: List<RoomEntity>,
    val totalRooms: Int,
) {
    val occupiedCount: Int get() = totalRooms - freeRooms.size
    val occupancyPercent: Int
        get() = if (totalRooms == 0) 0 else Math.round(occupiedCount * 100f / totalRooms)
}

/** Reports screen (FR-11). */
data class ReportSummary(
    val fromDay: Long,
    val toDay: Long,
    val roomNights: Long,
    val capacityNights: Long,
    val bySource: List<SourceRevenueRow>,
    val pendingDues: List<BookingListItem>,
) {
    val revenue: Long get() = bySource.sumOf { it.revenue }
    val commission: Long get() = bySource.sumOf { Math.round(it.revenue * it.commissionPct / 100.0) }
    val occupancyPercent: Int
        get() = if (capacityNights == 0L) 0 else Math.round(roomNights * 100f / capacityNights)
    val averageRate: Long get() = if (roomNights == 0L) 0 else revenue / roomNights
    val pendingTotal: Long get() = pendingDues.sumOf { it.balanceAmount }
}

/** A booked stretch placed on the calendar grid. */
data class CalendarBar(
    val bookingId: Long,
    val roomId: Long,
    val guestName: String,
    val sourceName: String,
    val startColumn: Int,
    val spanColumns: Int,
)
