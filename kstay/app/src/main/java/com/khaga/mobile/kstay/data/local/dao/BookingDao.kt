package com.khaga.mobile.kstay.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingRoomEntity
import com.khaga.mobile.kstay.data.local.entity.ChargeEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import kotlinx.coroutines.flow.Flow

/** Columns every booking list row needs. Kept in one place so the shape never drifts. */
private const val BOOKING_SELECT = """
    SELECT b.*,
           g.name AS guestName,
           g.mobile AS guestMobile,
           s.name AS sourceName,
           s.is_ota AS sourceIsOta,
           (SELECT GROUP_CONCAT(r.room_no, ', ') FROM booking_room br
             JOIN room r ON r.id = br.room_id WHERE br.booking_id = b.id) AS roomNumbers,
           (SELECT IFNULL(SUM(p.amount), 0) FROM payment p WHERE p.booking_id = b.id) AS paidAmount,
           (SELECT IFNULL(SUM(c.amount), 0) FROM charge c WHERE c.booking_id = b.id) AS chargesAmount
    FROM booking b
    JOIN guest g ON g.id = b.guest_id
    JOIN booking_source s ON s.id = b.source_id
"""

/** Overlapping nights of a stay that fall inside [from, to). */
private const val NIGHTS_IN_RANGE = """
    (CASE WHEN br.check_out_date < :to THEN br.check_out_date ELSE :to END) -
    (CASE WHEN br.check_in_date  > :from THEN br.check_in_date ELSE :from END)
"""

@Dao
interface BookingDao {

    /* ---------------- writes ---------------- */

    @Insert
    suspend fun insert(booking: BookingEntity): Long

    @Update
    suspend fun update(booking: BookingEntity)

    @Query("UPDATE booking SET status = :status, updated_at = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, now: Long)

    @Query("UPDATE booking SET status = 'CHECKED_IN', arrived_at = :arrivedAt, adults = :adults, children = :children, updated_at = :now WHERE id = :id")
    suspend fun markCheckedIn(id: Long, arrivedAt: Long, adults: Int, children: Int, now: Long)

    @Query("UPDATE booking SET status = 'CHECKED_OUT', departed_at = :departedAt, gst_invoice = :gstInvoice, updated_at = :now WHERE id = :id")
    suspend fun markCheckedOut(id: Long, departedAt: Long, gstInvoice: Boolean, now: Long)

    /* ---------------- reads ---------------- */

    @Query("SELECT * FROM booking WHERE id = :id")
    suspend fun entityById(id: Long): BookingEntity?

    @Query("$BOOKING_SELECT WHERE b.id = :id")
    suspend fun byId(id: Long): BookingListItem?

    @Query("$BOOKING_SELECT WHERE b.id = :id")
    fun observeById(id: Long): Flow<BookingListItem?>

    @Query("SELECT COUNT(*) FROM booking WHERE source_id = :sourceId AND ota_ref = :otaRef AND id != :excludeId")
    suspend fun countByOtaRef(sourceId: Long, otaRef: String, excludeId: Long): Int

    @Query("SELECT COUNT(*) FROM booking")
    suspend fun count(): Int

    /**
     * One query behind every tab, the search box and the filter chips.
     * Pass an empty [query] / null filters to skip a condition.
     */
    @Query(
        """
        $BOOKING_SELECT
        WHERE b.status IN (:statuses)
          AND (:query = '' OR g.name LIKE '%' || :query || '%'
                           OR g.mobile LIKE '%' || :query || '%'
                           OR IFNULL(b.ota_ref, '') LIKE '%' || :query || '%'
                           OR b.booking_no LIKE '%' || :query || '%')
          AND (:sourceId IS NULL OR b.source_id = :sourceId)
          AND (:fromDate IS NULL OR b.check_out_date > :fromDate)
          AND (:toDate IS NULL OR b.check_in_date < :toDate)
        ORDER BY (CASE WHEN :newestFirst THEN -b.check_in_date ELSE b.check_in_date END), b.id
        """
    )
    fun search(
        statuses: List<String>,
        query: String,
        sourceId: Long?,
        fromDate: Long?,
        toDate: Long?,
        newestFirst: Boolean,
    ): Flow<List<BookingListItem>>

    /* ---------------- dashboard ---------------- */

    @Query("$BOOKING_SELECT WHERE b.status = 'CONFIRMED' AND b.check_in_date = :day ORDER BY b.id")
    fun observeArrivals(day: Long): Flow<List<BookingListItem>>

    @Query("$BOOKING_SELECT WHERE b.status = 'CHECKED_IN' AND b.check_out_date = :day ORDER BY b.id")
    fun observeDepartures(day: Long): Flow<List<BookingListItem>>

    @Query("$BOOKING_SELECT WHERE b.status = 'CHECKED_IN' ORDER BY b.check_out_date, b.id")
    fun observeInHouse(): Flow<List<BookingListItem>>

    @Query(
        """
        SELECT DISTINCT br.room_id FROM booking_room br
        JOIN booking b ON b.id = br.booking_id
        WHERE b.status IN ('CONFIRMED', 'CHECKED_IN')
          AND br.check_in_date <= :day AND br.check_out_date > :day
        """
    )
    fun observeOccupiedRoomIds(day: Long): Flow<List<Long>>

    /* ---------------- availability (FR-6) ---------------- */

    /**
     * The overlap rule from the design doc: a stay `[in, out)` clashes when another
     * active stay on the same room satisfies `in < other.out AND out > other.in`.
     * The check-out day itself stays free for the next arrival.
     */
    @Query(
        """
        SELECT COUNT(*) FROM booking_room br
        JOIN booking b ON b.id = br.booking_id
        WHERE br.room_id = :roomId
          AND b.status IN ('CONFIRMED', 'CHECKED_IN')
          AND br.check_in_date < :checkOut
          AND br.check_out_date > :checkIn
          AND br.booking_id != :excludeBookingId
        """
    )
    suspend fun overlapCount(roomId: Long, checkIn: Long, checkOut: Long, excludeBookingId: Long): Int

    @Query(
        """
        SELECT * FROM room WHERE active = 1 AND id NOT IN (
            SELECT br.room_id FROM booking_room br
            JOIN booking b ON b.id = br.booking_id
            WHERE b.status IN ('CONFIRMED', 'CHECKED_IN')
              AND br.check_in_date < :checkOut
              AND br.check_out_date > :checkIn
              AND br.booking_id != :excludeBookingId
        )
        ORDER BY sort_order, room_no
        """
    )
    suspend fun freeRooms(checkIn: Long, checkOut: Long, excludeBookingId: Long): List<RoomEntity>

    /* ---------------- calendar ---------------- */

    @Query(
        """
        SELECT br.booking_id AS bookingId, br.room_id AS roomId, r.room_no AS roomNo,
               br.check_in_date AS cellCheckIn, br.check_out_date AS cellCheckOut,
               g.name AS guestName, s.name AS sourceName, b.status AS status
        FROM booking_room br
        JOIN booking b ON b.id = br.booking_id
        JOIN room r ON r.id = br.room_id
        JOIN guest g ON g.id = b.guest_id
        JOIN booking_source s ON s.id = b.source_id
        WHERE b.status IN ('CONFIRMED', 'CHECKED_IN', 'CHECKED_OUT')
          AND br.check_in_date < :to AND br.check_out_date > :from
        ORDER BY r.sort_order, r.room_no, br.check_in_date
        """
    )
    fun observeCalendar(from: Long, to: Long): Flow<List<CalendarCell>>

    /* ---------------- reports (FR-11) ---------------- */

    @Query(
        """
        SELECT s.id AS sourceId, s.name AS sourceName, s.commission_pct AS commissionPct,
               COUNT(b.id) AS bookingCount,
               (SELECT IFNULL(SUM($NIGHTS_IN_RANGE), 0) FROM booking_room br
                  JOIN booking b2 ON b2.id = br.booking_id
                  WHERE b2.source_id = s.id
                    AND b2.status IN ('CONFIRMED', 'CHECKED_IN', 'CHECKED_OUT')
                    AND br.check_in_date < :to AND br.check_out_date > :from) AS roomNights,
               IFNULL(SUM(b.total_amount +
                   (SELECT IFNULL(SUM(c.amount), 0) FROM charge c WHERE c.booking_id = b.id)), 0) AS revenue
        FROM booking b
        JOIN booking_source s ON s.id = b.source_id
        WHERE b.status IN ('CONFIRMED', 'CHECKED_IN', 'CHECKED_OUT')
          AND b.check_in_date < :to AND b.check_out_date > :from
        GROUP BY s.id, s.name, s.commission_pct
        ORDER BY revenue DESC
        """
    )
    fun observeRevenueBySource(from: Long, to: Long): Flow<List<SourceRevenueRow>>

    @Query(
        """
        SELECT IFNULL(SUM($NIGHTS_IN_RANGE), 0) FROM booking_room br
        JOIN booking b ON b.id = br.booking_id
        WHERE b.status IN ('CONFIRMED', 'CHECKED_IN', 'CHECKED_OUT')
          AND br.check_in_date < :to AND br.check_out_date > :from
        """
    )
    fun observeRoomNights(from: Long, to: Long): Flow<Long>

    @Query(
        """
        $BOOKING_SELECT
        WHERE b.status IN ('CONFIRMED', 'CHECKED_IN', 'CHECKED_OUT')
          AND (b.total_amount
               + (SELECT IFNULL(SUM(c.amount), 0) FROM charge c WHERE c.booking_id = b.id)
               - (SELECT IFNULL(SUM(p.amount), 0) FROM payment p WHERE p.booking_id = b.id)) > 0
        ORDER BY b.check_out_date
        """
    )
    fun observePendingDues(): Flow<List<BookingListItem>>

    @Query(
        """
        $BOOKING_SELECT
        WHERE b.check_in_date < :to AND b.check_out_date > :from
        ORDER BY b.check_in_date
        """
    )
    suspend fun inRange(from: Long, to: Long): List<BookingListItem>
}

@Dao
interface BookingRoomDao {
    @Insert
    suspend fun insertAll(rows: List<BookingRoomEntity>)

    @Query("DELETE FROM booking_room WHERE booking_id = :bookingId")
    suspend fun deleteForBooking(bookingId: Long)

    @Query("SELECT * FROM booking_room WHERE booking_id = :bookingId")
    suspend fun forBooking(bookingId: Long): List<BookingRoomEntity>

    @Query(
        """
        SELECT r.* FROM booking_room br JOIN room r ON r.id = br.room_id
        WHERE br.booking_id = :bookingId ORDER BY r.sort_order, r.room_no
        """
    )
    suspend fun roomsForBooking(bookingId: Long): List<RoomEntity>
}

@Dao
interface ChargeDao {
    @Insert
    suspend fun insert(charge: ChargeEntity): Long

    @Insert
    suspend fun insertAll(charges: List<ChargeEntity>)

    @Query("DELETE FROM charge WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM charge WHERE booking_id = :bookingId AND type != 'ROOM'")
    suspend fun deleteExtrasForBooking(bookingId: Long)

    @Query("SELECT * FROM charge WHERE booking_id = :bookingId ORDER BY id")
    fun observeForBooking(bookingId: Long): Flow<List<ChargeEntity>>

    @Query("SELECT * FROM charge WHERE booking_id = :bookingId ORDER BY id")
    suspend fun forBooking(bookingId: Long): List<ChargeEntity>
}

@Dao
interface PaymentDao {
    @Insert
    suspend fun insert(payment: PaymentEntity): Long

    @Query("SELECT * FROM payment WHERE booking_id = :bookingId ORDER BY paid_at, id")
    fun observeForBooking(bookingId: Long): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payment WHERE booking_id = :bookingId ORDER BY paid_at, id")
    suspend fun forBooking(bookingId: Long): List<PaymentEntity>

    @Query("SELECT IFNULL(SUM(amount), 0) FROM payment WHERE booking_id = :bookingId")
    suspend fun paidTotal(bookingId: Long): Long
}
