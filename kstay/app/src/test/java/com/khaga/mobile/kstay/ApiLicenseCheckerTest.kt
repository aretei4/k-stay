package com.khaga.mobile.kstay

import com.khaga.mobile.kstay.data.license.ApiLicenseChecker
import com.khaga.mobile.kstay.data.license.AppAccess
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * NFR-10. The rule under test: anything short of a clear answer must raise, so
 * [com.khaga.mobile.kstay.data.license.LicenseRepository] keeps the cached status
 * instead of overwriting it with a guess.
 */
class ApiLicenseCheckerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun checker() = ApiLicenseChecker(
        baseUrl = server.url("/v1/license").toString(),
        appVersionCode = 3,
    )

    private fun respond(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    @Test
    fun `an active licence is read`() = runBlocking {
        respond("""{"access":"ACTIVE"}""")

        val status = checker().fetchStatus("device-1", "hotel-1")

        assertEquals(AppAccess.ACTIVE, status.access)
        assertNull(status.message)
        assertNull(status.validUntil)
    }

    @Test
    fun `read-only comes back with its message and expiry`() = runBlocking {
        respond("""{"access":"READ_ONLY","message":"Renew by 30 Nov","validUntil":1767139200000}""")

        val status = checker().fetchStatus("device-1", "hotel-1")

        assertEquals(AppAccess.READ_ONLY, status.access)
        assertEquals("Renew by 30 Nov", status.message)
        assertEquals(1767139200000L, status.validUntil)
    }

    @Test
    fun `a disabled licence is read`() = runBlocking {
        respond("""{"access":"DISABLED","message":"Subscription ended"}""")

        assertEquals(AppAccess.DISABLED, checker().fetchStatus("d", "h").access)
    }

    @Test
    fun `the device and hotel are sent to the server`() = runBlocking {
        respond("""{"access":"ACTIVE"}""")

        checker().fetchStatus("device-abc", "hotel-7")

        val asked = server.takeRequest().requestUrl!!
        assertEquals("hotel-7", asked.queryParameter("hotelId"))
        assertEquals("device-abc", asked.queryParameter("deviceId"))
        assertEquals("3", asked.queryParameter("app"))
    }

    @Test
    fun `a server error raises instead of resetting the licence`() {
        respond("""{"access":"ACTIVE"}""", code = 500)

        assertThrows(IOException::class.java) {
            runBlocking { checker().fetchStatus("d", "h") }
        }
    }

    @Test
    fun `an unparseable body raises`() {
        respond("<html>maintenance</html>")

        assertThrows(IOException::class.java) {
            runBlocking { checker().fetchStatus("d", "h") }
        }
    }

    @Test
    fun `an access value this build does not know raises`() {
        // A newer server state, or a typo. Either way, do not fall back to ACTIVE:
        // that would re-enable an app the vendor had switched off.
        respond("""{"access":"SUSPENDED"}""")

        assertThrows(IOException::class.java) {
            runBlocking { checker().fetchStatus("d", "h") }
        }
    }

    @Test
    fun `a url that is not http raises`() {
        assertThrows(IOException::class.java) {
            runBlocking {
                ApiLicenseChecker(baseUrl = "not a url", appVersionCode = 3).fetchStatus("d", "h")
            }
        }
    }
}
