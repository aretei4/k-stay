package com.khaga.mobile.kstay

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.khaga.mobile.kstay.data.backup.ApiBackupDataSource
import com.khaga.mobile.kstay.data.backup.BackupDestination
import com.khaga.mobile.kstay.data.backup.BackupFile
import com.khaga.mobile.kstay.data.backup.BackupResult
import com.khaga.mobile.kstay.data.backup.BackupSettings
import com.khaga.mobile.kstay.util.SecurePrefs
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** FR-13 — backups kept on the hotel's own server rather than Drive. */
@RunWith(AndroidJUnit4::class)
class ApiBackupDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var settings: BackupSettings
    private lateinit var source: ApiBackupDataSource

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        settings = BackupSettings(SecurePrefs(context))
        settings.serverUrl = server.url("/").toString().trimEnd('/')
        settings.apiKey = "hotel-key"
        settings.setDestination(BackupDestination.SERVER)

        source = ApiBackupDataSource(context, settings)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `the backups on the server are listed`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """[{"id":"a1","name":"hotelbk_1_20261124_1200_v2.zip","sizeBytes":2048,"createdAt":1764000000000}]""",
            ),
        )

        val files = source.list()

        assertEquals(1, files.size)
        assertEquals("a1", files[0].id)
        assertEquals(2048L, files[0].sizeBytes)
        // The schema version is read out of the name, as it is for Drive.
        assertEquals(2, files[0].schemaVersion)
    }

    @Test
    fun `the hotel key is sent as a bearer token`() = runBlocking {
        server.enqueue(MockResponse().setBody("[]"))

        source.list()

        assertEquals("Bearer hotel-key", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `an upload comes back as the stored file`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setBody(
                """{"id":"b2","name":"hotelbk_1_20261124_1300_v2.zip","sizeBytes":11,"createdAt":1764000001000}""",
            ),
        )
        val zip = File.createTempFile("backup", ".zip").apply { writeBytes(ByteArray(11)) }

        val result = source.upload(zip, "hotelbk_1_20261124_1300_v2.zip")

        assertTrue("$result", result is BackupResult.Success)
        assertEquals("b2", (result as BackupResult.Success).file.id)
        assertEquals("POST", server.takeRequest().method)
        zip.delete()
    }

    @Test
    fun `a switched-off hotel is told why the upload was refused`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(403))
        val zip = File.createTempFile("backup", ".zip").apply { writeBytes(ByteArray(4)) }

        val result = source.upload(zip, "b.zip")

        assertTrue(result is BackupResult.Failed)
        assertTrue((result as BackupResult.Failed).message.contains("switched off"))
        zip.delete()
    }

    @Test
    fun `a wrong key is reported as a rejection rather than a crash`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(401))
        val zip = File.createTempFile("backup", ".zip").apply { writeBytes(ByteArray(4)) }

        val result = source.upload(zip, "b.zip")

        assertTrue(result is BackupResult.Failed)
        assertTrue((result as BackupResult.Failed).message.contains("key"))
        zip.delete()
    }

    @Test
    fun `a download lands in the cache`() = runBlocking {
        val payload = "encrypted-bytes".toByteArray()
        server.enqueue(MockResponse().setBody(okio.Buffer().write(payload)))

        val file = source.download(BackupFile("c3", "b.zip", payload.size.toLong(), 0L, 2))

        assertEquals(payload.toList(), file!!.readBytes().toList())
    }

    @Test
    fun `nothing is sent until both the address and the key are set`() = runBlocking {
        settings.clearServer()

        assertEquals(emptyList<BackupFile>(), source.list())
        assertNull(source.download(BackupFile("x", "b.zip", 1, 0L, 2)))
        assertEquals(
            BackupResult.NotSignedIn,
            source.upload(File.createTempFile("backup", ".zip"), "b.zip"),
        )
        assertEquals(0, server.requestCount)
    }
}
