package com.khaga.mobile.kstay

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.util.Dates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * FR-8 and FR-11 — both sides of an ID are stored, the reports list only shows
 * guests whose photos are still held, and deleting takes the files with it.
 */
@RunWith(AndroidJUnit4::class)
class IdProofsTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: BookingRepository
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()

        repository = BookingRepository(
            database = db,
            bookingDao = db.bookingDao(),
            bookingRoomDao = db.bookingRoomDao(),
            guestDao = db.guestDao(),
            chargeDao = db.chargeDao(),
            paymentDao = db.paymentDao(),
            appMetaDao = db.appMetaDao(),
        )
    }

    @After
    fun tearDown() {
        db.close()
        tempFiles.forEach { it.delete() }
    }

    private fun photo(name: String): File =
        // createTempFile insists on a prefix of at least three characters.
        File.createTempFile("id_$name", ".jpg").also {
            it.writeBytes(ByteArray(16))
            tempFiles += it
        }

    private suspend fun guestWithStay(
        name: String,
        front: File?,
        back: File?,
        checkIn: Long = Dates.today(),
    ): Long {
        val guestId = db.guestDao().insert(
            GuestEntity(
                name = name,
                mobile = "90000000${name.length}",
                idType = "Aadhaar",
                idNumber = "1234",
                idPhotoFrontPath = front?.absolutePath,
                idPhotoBackPath = back?.absolutePath,
            ),
        )
        val sourceId = db.bookingSourceDao().insert(BookingSourceEntity(name = "Direct $name"))
        db.bookingDao().insert(
            BookingEntity(
                bookingNo = "BK-$name",
                sourceId = sourceId,
                otaRef = null,
                guestId = guestId,
                checkInDate = checkIn,
                checkOutDate = checkIn + 1,
                adults = 1,
                children = 0,
                status = BookingStatus.CHECKED_IN,
                totalAmount = 100_000,
                advanceAmount = 0,
                notes = null,
                gstInvoice = false,
                arrivedAt = null,
                departedAt = null,
                createdBy = 1,
                createdAt = 0,
                updatedAt = 0,
            ),
        )
        return guestId
    }

    @Test
    fun `both sides of the id are stored on the guest`() = runBlocking {
        val front = photo("front")
        val back = photo("back")
        val guestId = guestWithStay("Rahul", front, back)

        val guest = db.guestDao().byId(guestId)!!
        assertEquals(front.absolutePath, guest.idPhotoFrontPath)
        assertEquals(back.absolutePath, guest.idPhotoBackPath)
    }

    @Test
    fun `the list holds a guest photographed on one side only`() = runBlocking {
        guestWithStay("Priya", photo("front"), null)

        val rows = repository.observeIdProofs().first()
        assertEquals(1, rows.size)
        assertEquals("Priya", rows.first().guestName)
        assertNull(rows.first().backPath)
    }

    @Test
    fun `a guest with no photos is not listed`() = runBlocking {
        guestWithStay("Anil", null, null)

        assertTrue(repository.observeIdProofs().first().isEmpty())
    }

    @Test
    fun `the newest stay comes first`() = runBlocking {
        guestWithStay("Older", photo("a"), null, checkIn = Dates.today() - 10)
        guestWithStay("Newer", photo("b"), null, checkIn = Dates.today())

        assertEquals(
            listOf("Newer", "Older"),
            repository.observeIdProofs().first().map { it.guestName },
        )
    }

    @Test
    fun `deleting takes the files as well as the rows`() = runBlocking {
        val front = photo("front")
        val back = photo("back")
        val guestId = guestWithStay("Rahul", front, back)

        repository.deleteIdPhotos(guestId)

        assertFalse("front file still on disk", front.exists())
        assertFalse("back file still on disk", back.exists())
        val guest = db.guestDao().byId(guestId)!!
        assertNull(guest.idPhotoFrontPath)
        assertNull(guest.idPhotoBackPath)
        assertTrue(repository.observeIdProofs().first().isEmpty())
    }
}
