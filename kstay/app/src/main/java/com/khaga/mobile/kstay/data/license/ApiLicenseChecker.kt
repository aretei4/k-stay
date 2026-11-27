package com.khaga.mobile.kstay.data.license

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Asks a licence server what this install may do (NFR-10).
 *
 * The contract is one GET:
 *
 *     GET <baseUrl>?hotelId=<id>&deviceId=<uuid>&app=<versionCode>
 *     200 application/json
 *     { "access": "ACTIVE" | "READ_ONLY" | "DISABLED",
 *       "message": "...",            // optional, shown on the disabled screen
 *       "validUntil": 1767139200000  // optional, epoch millis
 *     }
 *
 * Anything that is not a clear answer — a transport failure, a non-2xx, a body
 * that will not parse, an `access` this build does not know — is raised as an
 * exception rather than guessed at. [LicenseRepository] catches it and keeps the
 * last cached status, so a hotel is never locked out by a flat battery on the
 * server, and a lapsed one is never re-enabled by making the server return 500.
 *
 * Transport security is plain HTTPS with the platform's certificate validation.
 * That stops eavesdropping, not an owner who points the host at their own
 * machine; signing the payload server-side and verifying it here with a pinned
 * public key is the next step up, and the place to add it is [readStatus].
 */
class ApiLicenseChecker(
    private val baseUrl: String,
    private val appVersionCode: Int,
    private val http: OkHttpClient = defaultClient(),
) : LicenseChecker {

    override suspend fun fetchStatus(deviceId: String, hotelId: String): LicenseStatus =
        withContext(Dispatchers.IO) {
            val url = baseUrl.toHttpUrlOrNull()
                ?: throw IOException("Licence URL is not a valid http(s) URL: $baseUrl")

            val request = Request.Builder()
                .url(
                    url.newBuilder()
                        .addQueryParameter("hotelId", hotelId)
                        .addQueryParameter("deviceId", deviceId)
                        .addQueryParameter("app", appVersionCode.toString())
                        .build(),
                )
                .header("Accept", "application/json")
                .get()
                .build()

            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Licence check failed: HTTP ${response.code}")
                }
                readStatus(body)
            }
        }

    private fun readStatus(body: String): LicenseStatus {
        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw IOException("Licence response is not JSON", e)
        }

        val raw = json.optString("access").trim().uppercase()
        val access = AppAccess.entries.firstOrNull { it.name == raw }
            ?: throw IOException("Licence response has an unknown access value: '$raw'")

        return LicenseStatus(
            access = access,
            message = json.optString("message").takeIf { it.isNotBlank() },
            validUntil = json.optLong("validUntil", 0L).takeIf { it > 0L },
            checkedAt = System.currentTimeMillis(),
        )
    }

    companion object {
        /** Short timeouts: this runs on a 12-hourly worker and must not hang it. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
