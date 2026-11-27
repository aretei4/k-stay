package com.khaga.mobile.kstay.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backups kept on the hotel's own server, beside the Drive option (NFR-13).
 *
 * The contract is the one `hotelbook-backend` serves:
 *
 *     GET    <base>/v1/backups        -> [ { id, name, sizeBytes, createdAt } ]
 *     POST   <base>/v1/backups        multipart: file, name
 *     GET    <base>/v1/backups/{id}   -> the bytes
 *     DELETE <base>/v1/backups/{id}
 *
 * Authorisation is the hotel's api key as a bearer token; the server decides
 * which hotel that is, so nothing here sends a hotel id.
 *
 * The bytes are already AES-GCM encrypted by [BackupCrypto] before they get
 * here, so the server holds something it cannot read. Like the Drive source,
 * nothing in here throws to the UI — every call returns a result type.
 */
@Singleton
class ApiBackupDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: BackupSettings,
) : BackupDataSource {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES) // a hotel database with ID photos
        .build()

    override suspend fun isConnected(): Boolean = settings.serverConfigured

    /** The host, which is what the screen shows in place of a Drive account. */
    override suspend fun accountName(): String? =
        settings.serverUrl.takeIf { it.isNotBlank() }
            ?.removePrefix("https://")
            ?.removePrefix("http://")
            ?.substringBefore('/')

    override suspend fun upload(file: File, name: String): BackupResult = withContext(Dispatchers.IO) {
        if (!settings.serverConfigured) return@withContext BackupResult.NotSignedIn

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("name", name)
            .addFormDataPart("file", name, file.asRequestBody("application/zip".toMediaType()))
            .build()

        runCatching {
            http.newCall(request("/v1/backups").post(body).build()).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                when {
                    response.code == 401 -> BackupResult.Failed("The server rejected this hotel's key")
                    response.code == 403 -> BackupResult.Failed("This hotel's backup storage is switched off")
                    !response.isSuccessful -> BackupResult.Failed("Upload failed: HTTP ${response.code}")
                    else -> BackupResult.Success(toBackupFile(JSONObject(payload)))
                }
            }
        }.getOrElse { BackupResult.Failed(it.message ?: "Upload failed") }
    }

    override suspend fun list(): List<BackupFile> = withContext(Dispatchers.IO) {
        if (!settings.serverConfigured) return@withContext emptyList()
        runCatching {
            http.newCall(request("/v1/backups").get().build()).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val array = JSONArray(response.body?.string().orEmpty())
                (0 until array.length()).map { toBackupFile(array.getJSONObject(it)) }
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun download(file: BackupFile): File? = withContext(Dispatchers.IO) {
        if (!settings.serverConfigured) return@withContext null
        runCatching {
            http.newCall(request("/v1/backups/${file.id}").get().build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val target = File(context.cacheDir, "restore_${file.id}.zip")
                response.body?.byteStream()?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: return@use null
                target
            }
        }.getOrNull()
    }

    override suspend fun delete(fileId: String) {
        if (!settings.serverConfigured) return
        withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(request("/v1/backups/$fileId").delete().build()).execute().close()
            }
        }
    }

    /**
     * The server prunes on upload as well; this keeps the behaviour the same
     * whichever destination is in use, and costs one listing.
     */
    override suspend fun prune(keep: Int) {
        list().drop(keep).forEach { delete(it.id) }
    }

    private fun request(path: String): Request.Builder = Request.Builder()
        .url(settings.serverUrl + path)
        .header("Authorization", "Bearer ${settings.apiKey}")
        .header("Accept", "application/json")

    private fun toBackupFile(json: JSONObject): BackupFile {
        val name = json.optString("name")
        return BackupFile(
            id = json.optString("id"),
            name = name,
            sizeBytes = json.optLong("sizeBytes"),
            createdAtMillis = json.optLong("createdAt"),
            schemaVersion = DriveBackupDataSource.schemaVersionOf(name),
        )
    }
}
