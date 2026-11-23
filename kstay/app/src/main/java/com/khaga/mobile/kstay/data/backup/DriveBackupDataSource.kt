package com.khaga.mobile.kstay.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Google Drive `appDataFolder` backup over the Drive REST API v3.
 *
 * The REST calls go through OkHttp rather than google-api-client-android: the
 * three endpoints we need are small, and it keeps the dependency tree light.
 *
 * Authorisation uses the Identity AuthorizationClient with the `drive.appdata`
 * scope only — the app can never see the rest of the owner's Drive.
 *
 * Note for the first build: the OAuth client for this package name and signing
 * certificate has to exist in Google Cloud, otherwise authorisation fails with
 * "developer error". Until then, Settings › Export to file still produces the
 * same encrypted zip through the share sheet.
 */
@Singleton
class DriveBackupDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : BackupDataSource {

    private val http = OkHttpClient.Builder()
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    private var cachedToken: String? = null
    private var cachedAccount: String? = null

    /* ---------------- authorisation ---------------- */

    /** Asks for an access token, or hands back the consent intent for the UI to launch. */
    suspend fun authorize(): DriveAuth = withContext(Dispatchers.IO) {
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(SCOPE_APPDATA)))
                .build()
            val result = Tasks.await(Identity.getAuthorizationClient(context).authorize(request))

            val pendingIntent = result.pendingIntent
            if (result.hasResolution() && pendingIntent != null) {
                return@withContext DriveAuth.NeedsConsent(pendingIntent)
            }
            val token = result.accessToken
                ?: return@withContext DriveAuth.Failed("Google did not return an access token")
            cachedToken = token
            cachedAccount = result.toGoogleSignInAccount()?.email ?: cachedAccount
            DriveAuth.Token(token)
        } catch (e: Exception) {
            DriveAuth.Failed(e.message ?: "Could not connect to Google Drive")
        }
    }

    override suspend fun isConnected(): Boolean = cachedToken != null || authorize() is DriveAuth.Token

    override suspend fun accountName(): String? {
        if (cachedAccount == null) authorize()
        return cachedAccount
    }

    private suspend fun token(): String? = when (val auth = authorize()) {
        is DriveAuth.Token -> auth.value
        else -> null
    }

    /* ---------------- REST ---------------- */

    override suspend fun upload(file: File, name: String): BackupResult = withContext(Dispatchers.IO) {
        when (val auth = authorize()) {
            is DriveAuth.NeedsConsent -> BackupResult.NeedsConsent(auth.pendingIntent)
            is DriveAuth.Failed -> BackupResult.Failed(auth.message)
            is DriveAuth.Token -> try {
                val metadata = JSONObject()
                    .put("name", name)
                    .put("parents", org.json.JSONArray().put("appDataFolder"))
                    .toString()

                val body = MultipartBody.Builder()
                    .setType("multipart/related".toMediaType())
                    .addPart(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .addPart(file.asRequestBody("application/octet-stream".toMediaType()))
                    .build()

                val request = Request.Builder()
                    .url("$UPLOAD_BASE?uploadType=multipart&fields=id,name,size,createdTime")
                    .header("Authorization", "Bearer ${auth.value}")
                    .post(body)
                    .build()

                http.newCall(request).execute().use { response ->
                    val payload = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        BackupResult.Failed("Drive upload failed (${response.code})")
                    } else {
                        BackupResult.Success(parseFile(JSONObject(payload)))
                    }
                }
            } catch (e: Exception) {
                BackupResult.Failed(e.message ?: "Drive upload failed")
            }
        }
    }

    override suspend fun list(): List<BackupFile> = withContext(Dispatchers.IO) {
        val accessToken = token() ?: return@withContext emptyList()
        try {
            val request = Request.Builder()
                .url("$API_BASE?spaces=appDataFolder&orderBy=createdTime desc&pageSize=20&fields=files(id,name,size,createdTime)")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val files = JSONObject(response.body?.string().orEmpty()).optJSONArray("files")
                    ?: return@withContext emptyList()
                (0 until files.length())
                    .map { parseFile(files.getJSONObject(it)) }
                    .filter { it.name.startsWith(PREFIX) }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    override suspend fun download(file: BackupFile): File? = withContext(Dispatchers.IO) {
        val accessToken = token() ?: return@withContext null
        try {
            val request = Request.Builder()
                .url("$API_BASE/${file.id}?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val target = File(context.cacheDir, file.name)
                response.body?.byteStream()?.use { input ->
                    target.outputStream().use { input.copyTo(it) }
                } ?: return@withContext null
                target
            }
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun delete(fileId: String) {
        withContext(Dispatchers.IO) {
            val accessToken = token() ?: return@withContext
            runCatching {
                val request = Request.Builder()
                    .url("$API_BASE/$fileId")
                    .header("Authorization", "Bearer $accessToken")
                    .delete()
                    .build()
                http.newCall(request).execute().close()
            }
        }
    }

    override suspend fun prune(keep: Int) {
        list().drop(keep).forEach { delete(it.id) }
    }

    /* ---------------- naming ---------------- */

    private fun parseFile(json: JSONObject): BackupFile {
        val name = json.optString("name")
        return BackupFile(
            id = json.optString("id"),
            name = name,
            sizeBytes = json.optString("size").toLongOrNull() ?: 0L,
            createdAtMillis = parseRfc3339(json.optString("createdTime")),
            schemaVersion = schemaVersionOf(name),
        )
    }

    private fun parseRfc3339(value: String): Long = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(value.take(19))!!.time
    }.getOrDefault(0L)

    companion object {
        const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        private const val API_BASE = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3/files"
        const val PREFIX = "hotelbk_"

        /** `hotelbk_<hotelId>_<yyyyMMdd_HHmm>_v<schemaVersion>.zip` */
        fun nameFor(hotelId: Long, stamp: String, schemaVersion: Int): String =
            "$PREFIX${hotelId}_${stamp}_v$schemaVersion.zip"

        fun schemaVersionOf(name: String): Int =
            name.substringAfterLast("_v", "").substringBefore(".zip").toIntOrNull() ?: 0
    }
}
