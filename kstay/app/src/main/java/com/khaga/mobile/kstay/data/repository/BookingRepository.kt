package com.khaga.mobile.kstay.data.repository

import androidx.room.withTransaction
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.dao.AppMetaDao
import com.khaga.mobile.kstay.data.local.dao.BookingDao
import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import com.khaga.mobile.kstay.data.local.dao.BookingRoomDao
import com.khaga.mobile.kstay.data.local.dao.CalendarCell
import com.khaga.mobile.kstay.data.local.dao.ChargeDao
import com.khaga.mobile.kstay.data.local.dao.GuestDao
import com.khaga.mobile.kstay.data.local.dao.IdProofRow
import com.khaga.mobile.kstay.data.local.dao.PaymentDao
import com.khaga.mobile.kstay.data.local.dao.SourceRevenueRow
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingRoomEntity
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.ChargeEntity
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.util.Dates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * All booking data access. Writes that touch more than one table run inside a
 * Room transaction so a booking and its rooms and payment land together (NFR-11).
 */
@Singleton
class BookingRepository @Inject constructor(
    private val database: AppDatabase,
    private val bookingDao: BookingDao,
    private val bookingRoomDao: BookingRoomDao,
    private val guestDao: GuestDao,
    private val chargeDao: ChargeDao,
    private val paymentDao: PaymentDao,
    private val appMetaDao: AppMetaDao,
) {

    /* ---------------- reads ---------------- */

    fun search(
        statuses: List<BookingStatus>,
        query: String = "",
        sourceId: Long? = null,
        fromDate: Long? = null,
        toDate: Long? = null,
        newestFirst: Boolean = false,
    ): Flow<List<BookingListItem>> = bookingDao.search(
        statuses = statuses.map { it.name },
        query = query,
        sourceId = sourceId,
        fromDate = fromDate,
        toDate = toDate,
        newestFirst = newestFirst,
    )

    fun observeArrivals(day: Long = Dates.today()) = bookingDao.observeArrivals(day)
    fun observeDepartures(day: Long = Dates.today()) = bookingDao.observeDepartures(day)
    fun observeInHouse() = bookingDao.observeInHouse()
    fun observeOccupiedRoomIds(day: Long = Dates.today()) = bookingDao.observeOccupiedRoomIds(day)
    fun observeBooking(id: Long) = bookingDao.observeById(id)
    fun observeCharges(bookingId: Long) = chargeDao.observeForBooking(bookingId)
    fun observePayments(bookingId: Long) = paymentDao.observeForBooking(bookingId)
    fun observeCalendar(from: Long, to: Long): Flow<List<CalendarCell>> = bookingDao.observeCalendar(from, to)
    fun observeRevenueBySource(from: Long, to: Long): Flow<List<SourceRevenueRow>> =
        bookingDao.observeRevenueBySource(from, to)
    fun observeRoomNights(from: Long, to: Long): Flow<Long> = bookingDao.observeRoomNights(from, to)
    fun observePendingDues(): Flow<List<BookingListItem>> = bookingDao.observePendingDues()

    suspend fun detail(id: Long): BookingDetail? {
        val item = bookingDao.byId(id) ?: return null
        val guest = guestDao.byId(item.booking.guestId) ?: return null
        return BookingDetail(
            item = item,
            guest = guest,
            rooms = bookingRoomDao.roomsForBooking(id),
            charges = chargeDao.forBooking(id),
            payments = paymentDao.forBooking(id),
        )
    }

    suspend fun bookingsInRange(from: Long, to: Long): List<BookingListItem> = bookingDao.inRange(from, to)

    suspend fun guestByMobile(mobile: String): GuestEntity? = guestDao.byMobile(mobile)

    suspend fun earlierStays(guestId: Long): Int = guestDao.earlierStays(guestId)

    /* ---------------- availability (FR-6) ---------------- */

    suspend fun freeRooms(checkIn: Long, checkOut: Long, excludeBookingId: Long = 0L): List<RoomEntity> =
        bookingDao.freeRooms(checkIn, checkOut, excludeBookingId)

    suspend fun takenRooms(roomIds: List<Long>, checkIn: Long, checkOut: Long, excludeBookingId: Long = 0L): List<Long> =
        roomIds.filter { bookingDao.overlapCount(it, checkIn, checkOut, excludeBookingId) > 0 }

    suspend fun isOtaRefTaken(sourceId: Long, otaRef: String, excludeBookingId: Long = 0L): Boolean =
        bookingDao.countByOtaRef(sourceId, otaRef, excludeBookingId) > 0

    /** Guests whose ID proof is still held on the phone (FR-11). */
    fun observeIdProofs(): Flow<List<IdProofRow>> = guestDao.observeIdProofs()

    /* ---------------- writes ---------------- */

    /** Upserts the guest, the booking, its rooms and any advance in one transaction. */
    suspend fun saveBooking(
        booking: BookingEntity,
        guestName: String,
        guestMobile: String,
        rooms: List<Pair<Long, Long>>, // roomId to ratePerNight
        advance: PaymentEntity?,
    ): Long = database.withTransaction {
        val existingGuest = when {
            guestMobile.isNotBlank() -> guestDao.byMobile(guestMobile)
            // An OTA booking can arrive without a number. Looking one up by a blank
            // mobile would fold every such guest into the first of them, so instead
            // keep the guest this booking already has and make a new one otherwise.
            else -> booking.guestId.takeIf { it != 0L }?.let { guestDao.byId(it) }
        }
        val guestId = when {
            existingGuest == null -> guestDao.insert(GuestEntity(name = guestName, mobile = guestMobile))
            existingGuest.name != guestName -> {
                guestDao.update(existingGuest.copy(name = guestName)); existingGuest.id
            }
            else -> existingGuest.id
        }

        val toSave = booking.copy(guestId = guestId)
        val bookingId = if (toSave.id == 0L) {
            bookingDao.insert(toSave.copy(bookingNo = nextBookingNo()))
        } else {
            bookingDao.update(toSave)
            toSave.id
        }

        bookingRoomDao.deleteForBooking(bookingId)
        bookingRoomDao.insertAll(
            rooms.map { (roomId, rate) ->
                BookingRoomEntity(
                    bookingId = bookingId,
                    roomId = roomId,
                    ratePerNight = rate,
                    checkInDate = toSave.checkInDate,
                    checkOutDate = toSave.checkOutDate,
                )
            },
        )

        if (advance != null && advance.amount > 0 && paymentDao.paidTotal(bookingId) == 0L) {
            paymentDao.insert(advance.copy(bookingId = bookingId))
        }
        bookingId
    }

    suspend fun markCheckedIn(bookingId: Long, arrivedAt: Long, adults: Int, children: Int, guest: GuestEntity) {
        database.withTransaction {
            guestDao.update(guest)
            bookingDao.markCheckedIn(bookingId, arrivedAt, adults, children, Dates.now())
        }
    }

    /**
     * Forgets a guest's ID proof: the files go as well as the columns, so nothing
     * is left behind on disk or in the next backup (NFR-8).
     */
    suspend fun deleteIdPhotos(guestId: Long) {
        val guest = guestDao.byId(guestId) ?: return
        withContext(Dispatchers.IO) {
            listOfNotNull(guest.idPhotoFrontPath, guest.idPhotoBackPath).forEach { File(it).delete() }
        }
        guestDao.clearIdPhotos(guestId)
    }

    suspend fun settleAndCheckOut(
        bookingId: Long,
        charges: List<ChargeEntity>,
        payment: PaymentEntity?,
        gstInvoice: Boolean,
    ) {
        database.withTransaction {
            chargeDao.deleteExtrasForBooking(bookingId)
            if (charges.isNotEmpty()) chargeDao.insertAll(charges)
            if (payment != null && payment.amount > 0) paymentDao.insert(payment)
            bookingDao.markCheckedOut(bookingId, Dates.now(), gstInvoice, Dates.now())
        }
    }

    /**
     * Cancel or no-show. The booking is kept for reports and any retained amount
     * stays recorded as a payment; the rooms are released by the status change,
     * because the overlap rule only looks at CONFIRMED and CHECKED_IN.
     */
    suspend fun cancel(bookingId: Long, status: BookingStatus, retained: PaymentEntity?) {
        database.withTransaction {
            if (retained != null && retained.amount > 0) paymentDao.insert(retained)
            bookingDao.setStatus(bookingId, status.name, Dates.now())
        }
    }

    suspend fun addPayment(payment: PaymentEntity) = paymentDao.insert(payment)

    suspend fun addCharge(charge: ChargeEntity) = chargeDao.insert(charge)

    suspend fun deleteCharge(id: Long) = chargeDao.delete(id)

    /* ---------------- booking numbers ---------------- */

    /** `BK26-0007` — short enough to read out on the phone, unique per install. */
    private suspend fun nextBookingNo(): String {
        val next = (appMetaDao.get(AppMetaEntity.KEY_BOOKING_SEQ)?.toIntOrNull() ?: 0) + 1
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_BOOKING_SEQ, next.toString()))
        val year = LocalDate.now().year % 100
        return "BK%02d-%04d".format(year, next)
    }
}
