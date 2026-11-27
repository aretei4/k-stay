package com.khaga.mobile.kstay

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseChecker
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.license.LicenseStatus
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.util.SecurePrefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Which hotel this install claims to be (NFR-10).
 *
 * Every build shipped so far sent `HotelEntity.HOTEL_ID`, the constant 1, so
 * the licence server could not tell two hotels apart: one licence decided the
 * fate of every install. These tests pin the replacement down.
 */
@RunWith(AndroidJUnit4::class)
class LicenseHotelIdTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: LicenseRepository
    private lateinit var checker: RecordingChecker

    /** Remembers what it was asked, and answers whatever it is told to. */
    private class RecordingChecker(var answer: LicenseStatus) : LicenseChecker {
        val asked = mutableListOf<Pair<String, String>>()

        override suspend fun fetchStatus(deviceId: String, hotelId: String): LicenseStatus {
            asked += deviceId to hotelId
            return answer
        }
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()

        checker = RecordingChecker(LicenseStatus(AppAccess.ACTIVE, null, null, 0L))
        repository = LicenseRepository(
            appMetaDao = db.appMetaDao(),
            checker = checker,
            securePrefs = SecurePrefs(ApplicationProvider.getApplicationContext()),
        )
    }

    @After
    fun tearDown() = db.close()

    /* ---------------- no id ---------------- */

    @Test
    fun aFreshInstallHasNoLicenceId() = runBlocking {
        assertNull(repository.hotelId())
    }

    /**
     * The heart of it. With no id the app must not invent one: asking about
     * hotel "1" is what let a single licence govern every install.
     */
    @Test
    fun withNoIdTheServerIsNeverAsked() = runBlocking {
        repository.refresh()
        assertTrue("the server should not have been called: " + checker.asked, checker.asked.isEmpty())
    }

    @Test
    fun withNoIdTheAppKeepsWorking() = runBlocking {
        assertEquals(AppAccess.ACTIVE, repository.refresh().access)
        assertEquals(AppAccess.ACTIVE, repository.access.value)
    }

    @Test
    fun theConstantOneIsNeverSentOnItsOwn() = runBlocking {
        repository.refresh()
        assertTrue(checker.asked.none { it.second == "1" })
    }

    /* ---------------- with an id ---------------- */

    @Test
    fun theStoredIdIsWhatGetsSent() = runBlocking {
        repository.setHotelId("sea-pearl")
        repository.refresh()

        assertEquals(1, checker.asked.size)
        assertEquals("sea-pearl", checker.asked.single().second)
    }

    @Test
    fun theDeviceIsIdentifiedSeparatelyFromTheHotel() = runBlocking {
        repository.setHotelId("sea-pearl")
        repository.refresh()

        val (deviceId, hotelId) = checker.asked.single()
        assertEquals("sea-pearl", hotelId)
        // A per-install UUID, so one hotel's several phones stay distinguishable.
        assertEquals(36, deviceId.length)
        assertTrue(deviceId != hotelId)
    }

    @Test
    fun twoInstallsOfTheSameHotelShareItsId() = runBlocking {
        repository.setHotelId("sea-pearl")
        repository.refresh()
        repository.refresh()

        assertEquals(listOf("sea-pearl", "sea-pearl"), checker.asked.map { it.second })
        assertEquals(1, checker.asked.map { it.first }.distinct().size)
    }

    @Test
    fun theServersAnswerIsApplied() = runBlocking {
        repository.setHotelId("sea-pearl")
        checker.answer = LicenseStatus(AppAccess.DISABLED, "Subscription ended", null, 0L)

        assertEquals(AppAccess.DISABLED, repository.refresh().access)
        assertEquals(AppAccess.DISABLED, repository.access.value)
        assertEquals("Subscription ended", repository.message.value)
    }

    /* ---------------- editing it ---------------- */

    @Test
    fun theIdSurvivesAndIsTrimmed() = runBlocking {
        repository.setHotelId("  sea-pearl  ")
        assertEquals("sea-pearl", repository.hotelId())
    }

    @Test
    fun clearingTheIdStopsTheCallsAgain() = runBlocking {
        repository.setHotelId("sea-pearl")
        repository.refresh()
        assertEquals(1, checker.asked.size)

        repository.setHotelId("")
        repository.refresh()

        assertNull(repository.hotelId())
        assertEquals("no second call once the id is cleared", 1, checker.asked.size)
    }

    @Test
    fun blankIsTheSameAsUnset() = runBlocking {
        repository.setHotelId("   ")
        assertNull(repository.hotelId())
    }
}
