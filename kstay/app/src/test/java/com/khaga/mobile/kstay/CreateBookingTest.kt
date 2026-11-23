package com.khaga.mobile.kstay

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.RoomType
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.domain.model.BookingDraft
import com.khaga.mobile.kstay.domain.model.SaveBookingResult
import com.khaga.mobile.kstay.domain.usecase.CreateBooking
import com.khaga.mobile.kstay.util.Dates
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The guest mobile is required for a direct booking, but an OTA masks the
 * guest's number often enough that requiring it would stop the booking being
 * saved at all — there the OTA booking ID identifies the stay instead.
 */
@RunWith(AndroidJUnit4::class)
class CreateBookingTest {

    private lateinit var db: AppDatabase
    private lateinit var createBooking: CreateBooking
    private var roomId = 0L
    private var directId = 0L
    private var otaId = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()

        roomId = db.roomDao().insert(
            RoomEntity(roomNo = "101", type = RoomType.STANDARD, baseRate = 150_000, maxGuests = 2),
        )
        directId = db.bookingSourceDao().insert(BookingSourceEntity(name = "Direct"))
        otaId = db.bookingSourceDao().insert(
            BookingSourceEntity(name = "MakeMyTrip", isOta = true, commissionPct = 18.0),
        )

        createBooking = CreateBooking(
            bookingRepository = BookingRepository(
                database = db,
                bookingDao = db.bookingDao(),
                bookingRoomDao = db.bookingRoomDao(),
                guestDao = db.guestDao(),
                chargeDao = db.chargeDao(),
                paymentDao = db.paymentDao(),
                appMetaDao = db.appMetaDao(),
            ),
            setupRepository = SetupRepository(
                database = db,
                hotelDao = db.hotelDao(),
                userDao = db.userDao(),
                roomDao = db.roomDao(),
                sourceDao = db.bookingSourceDao(),
                appMetaDao = db.appMetaDao(),
            ),
            roomDao = db.roomDao(),
        )
    }

    @After
    fun tearDown() = db.close()

    private fun draft(
        sourceId: Long,
        mobile: String,
        otaRef: String? = null,
        name: String = "Rahul Mehta",
        checkIn: Long = Dates.today(),
    ) = BookingDraft(
        sourceId = sourceId,
        otaRef = otaRef,
        guestName = name,
        guestMobile = mobile,
        adults = 2,
        children = 0,
        roomIds = listOf(roomId),
        checkIn = checkIn,
        checkOut = checkIn + 1,
        totalAmount = 150_000,
        advanceAmount = 0,
        advanceMode = PaymentMode.CASH,
        notes = null,
    )

    @Test
    fun `an OTA booking saves without a mobile number`() = runBlocking {
        val result = createBooking(draft(otaId, mobile = "", otaRef = "MMT-7781"), createdBy = 1)
        assertTrue("$result", result is SaveBookingResult.Success)
    }

    @Test
    fun `a direct booking still needs a mobile number`() = runBlocking {
        val result = createBooking(draft(directId, mobile = ""), createdBy = 1)
        assertEquals(
            SaveBookingResult.Invalid("Enter a 10-digit mobile number"),
            result,
        )
    }

    @Test
    fun `a number that is given is still checked, OTA or not`() = runBlocking {
        val result = createBooking(draft(otaId, mobile = "98765", otaRef = "MMT-7782"), createdBy = 1)
        assertEquals(
            SaveBookingResult.Invalid("Enter a 10-digit mobile number"),
            result,
        )
    }

    @Test
    fun `an OTA booking still needs its booking ID`() = runBlocking {
        val result = createBooking(draft(otaId, mobile = ""), createdBy = 1)
        assertEquals(
            SaveBookingResult.Invalid("MakeMyTrip bookings need the OTA booking ID"),
            result,
        )
    }

    @Test
    fun `two OTA guests with no mobile stay separate people`() = runBlocking {
        val first = createBooking(
            draft(otaId, mobile = "", otaRef = "MMT-1", name = "Priya Nair"),
            createdBy = 1,
        ) as SaveBookingResult.Success
        val second = createBooking(
            draft(otaId, mobile = "", otaRef = "MMT-2", name = "Anil Das", checkIn = Dates.today() + 5),
            createdBy = 1,
        ) as SaveBookingResult.Success

        val repository = BookingRepository(
            db, db.bookingDao(), db.bookingRoomDao(), db.guestDao(),
            db.chargeDao(), db.paymentDao(), db.appMetaDao(),
        )
        val firstGuest = repository.detail(first.bookingId)!!.guest
        val secondGuest = repository.detail(second.bookingId)!!.guest

        assertNotEquals(firstGuest.id, secondGuest.id)
        assertEquals("Priya Nair", firstGuest.name)
        assertEquals("Anil Das", secondGuest.name)
    }
}
