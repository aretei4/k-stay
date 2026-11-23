package com.khaga.mobile.kstay

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingRoomEntity
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.RoomType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The availability rule (FR-6) against the real SQL. */
@RunWith(AndroidJUnit4::class)
class BookingDaoTest {

    private lateinit var db: AppDatabase
    private var roomId = 0L
    private var sourceId = 0L
    private var guestId = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()

        roomId = db.roomDao().insert(
            RoomEntity(roomNo = "101", type = RoomType.STANDARD, baseRate = 150_000, maxGuests = 2),
        )
        sourceId = db.bookingSourceDao().insert(BookingSourceEntity(name = "Direct"))
        guestId = db.guestDao().insert(GuestEntity(name = "Test Guest", mobile = "9999999999"))
    }

    @After
    fun tearDown() = db.close()

    private suspend fun book(checkIn: Long, checkOut: Long, status: BookingStatus = BookingStatus.CONFIRMED): Long {
        val id = db.bookingDao().insert(
            BookingEntity(
                bookingNo = "BK-$checkIn-$checkOut",
                sourceId = sourceId,
                otaRef = null,
                guestId = guestId,
                checkInDate = checkIn,
                checkOutDate = checkOut,
                adults = 2,
                children = 0,
                status = status,
                totalAmount = 300_000,
                advanceAmount = 0,
                notes = null,
                createdBy = 1,
                createdAt = 0,
                updatedAt = 0,
            ),
        )
        db.bookingRoomDao().insertAll(
            listOf(BookingRoomEntity(bookingId = id, roomId = roomId, ratePerNight = 150_000, checkInDate = checkIn, checkOutDate = checkOut)),
        )
        return id
    }

    @Test
    fun overlappingStayIsBlocked() = runBlocking {
        book(100, 103)
        assertEquals(1, db.bookingDao().overlapCount(roomId, 101, 104, 0))
    }

    @Test
    fun arrivalOnDepartureDayIsFree() = runBlocking {
        book(100, 103)
        assertEquals(0, db.bookingDao().overlapCount(roomId, 103, 105, 0))
    }

    @Test
    fun cancelledStayReleasesTheRoom() = runBlocking {
        val id = book(100, 103)
        db.bookingDao().setStatus(id, BookingStatus.CANCELLED.name, 0)
        assertEquals(0, db.bookingDao().overlapCount(roomId, 100, 103, 0))
    }

    @Test
    fun editingABookingIgnoresItself() = runBlocking {
        val id = book(100, 103)
        assertEquals(0, db.bookingDao().overlapCount(roomId, 100, 103, id))
    }

    @Test
    fun freeRoomsLeavesOutTheBookedOne() = runBlocking {
        book(100, 103)
        assertTrue(db.bookingDao().freeRooms(101, 102, 0).isEmpty())
        assertFalse(db.bookingDao().freeRooms(110, 112, 0).isEmpty())
    }

    @Test
    fun duplicateOtaRefOnTheSameSourceIsRejected() = runBlocking {
        val otaSource = db.bookingSourceDao().insert(BookingSourceEntity(name = "MakeMyTrip", isOta = true))
        suspend fun insertWithRef(ref: String) = db.bookingDao().insert(
            BookingEntity(
                bookingNo = "BK-$ref",
                sourceId = otaSource,
                otaRef = ref,
                guestId = guestId,
                checkInDate = 200,
                checkOutDate = 201,
                adults = 1,
                children = 0,
                status = BookingStatus.CONFIRMED,
                totalAmount = 100_000,
                advanceAmount = 0,
                notes = null,
                createdBy = 1,
                createdAt = 0,
                updatedAt = 0,
            ),
        )
        insertWithRef("NH123")
        assertEquals(1, db.bookingDao().countByOtaRef(otaSource, "NH123", 0))
    }
}
