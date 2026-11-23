package com.khaga.mobile.kstay.domain.usecase

import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.repository.BookingRepository
import javax.inject.Inject

/**
 * FR-6. Only free rooms are offered, and an overlapping stay on the same room is
 * blocked. The check-out day is free for the next arrival, so `[in, out)` clashes
 * only when `in < other.out AND out > other.in`.
 */
class CheckAvailability @Inject constructor(
    private val bookingRepository: BookingRepository,
) {

    suspend fun freeRooms(checkIn: Long, checkOut: Long, excludeBookingId: Long = 0L): List<RoomEntity> =
        bookingRepository.freeRooms(checkIn, checkOut, excludeBookingId)

    suspend fun taken(
        roomIds: List<Long>,
        checkIn: Long,
        checkOut: Long,
        excludeBookingId: Long = 0L,
    ): List<Long> = bookingRepository.takenRooms(roomIds, checkIn, checkOut, excludeBookingId)
}
