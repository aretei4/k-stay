package com.khaga.mobile.kstay.domain.usecase

import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.domain.model.CheckInResult
import com.khaga.mobile.kstay.util.Dates
import javax.inject.Inject

/** FR-8. Records the ID proof, the real guest count and the arrival time. */
class CheckInBooking @Inject constructor(
    private val bookingRepository: BookingRepository,
) {

    suspend operator fun invoke(
        bookingId: Long,
        idType: String,
        idNumber: String,
        idPhotoFront: String?,
        idPhotoBack: String?,
        adults: Int,
        children: Int,
    ): CheckInResult {
        val detail = bookingRepository.detail(bookingId)
            ?: return CheckInResult.Invalid("This booking no longer exists")

        if (detail.item.booking.status != BookingStatus.CONFIRMED) {
            return CheckInResult.Invalid("Only a confirmed booking can be checked in")
        }
        if (idNumber.isBlank()) return CheckInResult.Invalid("Enter the ID number")
        if (adults < 1) return CheckInResult.Invalid("At least one adult is needed")

        val maxGuests = detail.rooms.sumOf { it.maxGuests }
        if (maxGuests > 0 && adults + children > maxGuests) {
            return CheckInResult.Invalid("These rooms hold $maxGuests guests")
        }

        // An early arrival onto a room someone is still in is blocked: check the
        // stretch from today to check-out, ignoring this booking itself.
        val today = Dates.today()
        val from = minOf(today, detail.item.booking.checkInDate)
        val clashing = bookingRepository.takenRooms(
            roomIds = detail.rooms.map { it.id },
            checkIn = from,
            checkOut = detail.item.booking.checkOutDate,
            excludeBookingId = bookingId,
        )
        if (clashing.isNotEmpty()) {
            val numbers = detail.rooms.filter { it.id in clashing }.map { it.roomNo }
            return CheckInResult.RoomOccupied(numbers)
        }

        bookingRepository.markCheckedIn(
            bookingId = bookingId,
            arrivedAt = Dates.now(),
            adults = adults,
            children = children,
            guest = detail.guest.copy(
                idType = idType,
                idNumber = idNumber.trim(),
                idPhotoFrontPath = idPhotoFront ?: detail.guest.idPhotoFrontPath,
                idPhotoBackPath = idPhotoBack ?: detail.guest.idPhotoBackPath,
            ),
        )
        return CheckInResult.Success
    }
}
