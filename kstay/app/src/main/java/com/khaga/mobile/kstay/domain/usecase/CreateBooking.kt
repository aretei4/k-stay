package com.khaga.mobile.kstay.domain.usecase

import com.khaga.mobile.kstay.data.local.dao.RoomDao
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.domain.model.BookingDraft
import com.khaga.mobile.kstay.domain.model.SaveBookingResult
import com.khaga.mobile.kstay.util.Dates
import javax.inject.Inject

/**
 * Adds or edits a booking (FR-5), with the validation the design doc calls for:
 * an OTA source needs its booking id, a duplicate OTA ref on the same source is
 * rejected, and every room is re-checked against the overlap rule before saving.
 */
class CreateBooking @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val setupRepository: SetupRepository,
    private val roomDao: RoomDao,
) {

    suspend operator fun invoke(draft: BookingDraft, createdBy: Long): SaveBookingResult {
        if (draft.guestName.isBlank()) return SaveBookingResult.Invalid("Enter the guest name")
        if (draft.roomIds.isEmpty()) return SaveBookingResult.Invalid("Pick at least one room")
        if (draft.checkOut <= draft.checkIn) {
            return SaveBookingResult.Invalid("Check-out must be after check-in")
        }
        if (draft.adults < 1) return SaveBookingResult.Invalid("At least one adult is needed")
        if (draft.advanceAmount > draft.totalAmount) {
            return SaveBookingResult.Invalid("The advance is more than the total")
        }

        val source = setupRepository.sourceById(draft.sourceId)
            ?: return SaveBookingResult.Invalid("Pick a booking source")
        val otaRef = draft.otaRef?.trim()?.takeIf { it.isNotEmpty() }

        // An OTA usually masks the guest's number, and the OTA booking ID identifies
        // the stay instead, so the mobile is only required for a direct booking.
        val mobileDigits = draft.guestMobile.filter { it.isDigit() }
        if (mobileDigits.isEmpty() && !source.isOta) {
            return SaveBookingResult.Invalid("Enter a 10-digit mobile number")
        }
        if (mobileDigits.isNotEmpty() && mobileDigits.length < 10) {
            return SaveBookingResult.Invalid("Enter a 10-digit mobile number")
        }

        if (source.isOta && otaRef == null) {
            return SaveBookingResult.Invalid("${source.name} bookings need the OTA booking ID")
        }
        if (otaRef != null && bookingRepository.isOtaRefTaken(source.id, otaRef, draft.id)) {
            return SaveBookingResult.DuplicateOtaRef
        }

        val taken = bookingRepository.takenRooms(draft.roomIds, draft.checkIn, draft.checkOut, draft.id)
        if (taken.isNotEmpty()) {
            val numbers = taken.mapNotNull { roomDao.byId(it)?.roomNo }
            return SaveBookingResult.RoomTaken(numbers)
        }

        val existing = draft.id.takeIf { it != 0L }?.let { bookingRepository.detail(it)?.item?.booking }
        val now = Dates.now()
        val nights = Dates.nights(draft.checkIn, draft.checkOut).coerceAtLeast(1)

        val rooms = draft.roomIds.map { roomId ->
            val baseRate = roomDao.byId(roomId)?.baseRate ?: 0L
            // Split an edited total across the rooms so the bill lines add up.
            val perNight = draft.totalAmount / (nights.toLong() * draft.roomIds.size)
            roomId to (if (perNight > 0) perNight else baseRate)
        }

        val booking = BookingEntity(
            id = draft.id,
            bookingNo = existing?.bookingNo ?: "",
            sourceId = source.id,
            otaRef = otaRef,
            guestId = existing?.guestId ?: 0L,
            checkInDate = draft.checkIn,
            checkOutDate = draft.checkOut,
            adults = draft.adults,
            children = draft.children,
            status = existing?.status ?: BookingStatus.CONFIRMED,
            totalAmount = draft.totalAmount,
            advanceAmount = draft.advanceAmount,
            notes = draft.notes?.takeIf { it.isNotBlank() },
            gstInvoice = existing?.gstInvoice ?: false,
            arrivedAt = existing?.arrivedAt,
            departedAt = existing?.departedAt,
            createdBy = existing?.createdBy ?: createdBy,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )

        val advance = draft.advanceAmount
            .takeIf { it > 0 }
            ?.let {
                PaymentEntity(
                    bookingId = draft.id,
                    amount = it,
                    mode = draft.advanceMode,
                    paidAt = now,
                    note = "Advance",
                )
            }

        val id = bookingRepository.saveBooking(
            booking = booking,
            guestName = draft.guestName.trim(),
            guestMobile = draft.guestMobile.trim(),
            rooms = rooms,
            advance = advance,
        )
        return SaveBookingResult.Success(id)
    }
}
