package com.khaga.mobile.kstay.data.remote

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Intent
import androidx.core.net.toUri
import javax.inject.Inject
import javax.inject.Singleton

/*
 * NFR-13 — every planned online call sits behind an interface with an offline or
 * no-op default bound in Hilt. Adding a server later is one new class and one
 * changed binding; screens, ViewModels and the Room schema stay as they are.
 *
 * Rules these implementations follow:
 *   - suspend functions returning a result type; they never throw to the UI and
 *     never block an offline workflow
 *   - outgoing changes queue locally first and are sent by a WorkManager job
 *   - incoming data is matched on a stable external id (source + OTA booking id)
 *   - credentials live in EncryptedSharedPreferences, never in the APK
 *   - each online feature has an on/off flag; with the flag off, v1 behaviour
 */

sealed interface SyncResult {
    data object NotConfigured : SyncResult
    data class Pulled(val changeCount: Int) : SyncResult
    data class Failed(val message: String) : SyncResult
}

/** Channel manager / OTA sync. Out of scope for v1. */
interface ChannelManagerClient {
    val enabled: Boolean
    suspend fun pullChanges(sinceMillis: Long): SyncResult
    suspend fun pushAvailability(): SyncResult
}

class NoOpChannelManagerClient : ChannelManagerClient {
    override val enabled: Boolean = false
    override suspend fun pullChanges(sinceMillis: Long): SyncResult = SyncResult.NotConfigured
    override suspend fun pushAvailability(): SyncResult = SyncResult.NotConfigured
}

sealed interface SendResult {
    data object Sent : SendResult
    data class Failed(val message: String) : SendResult
}

/** Booking confirmations and bills to the guest. */
interface NotificationSender {
    suspend fun sendText(mobile: String, message: String): SendResult
    fun shareIntent(mobile: String, message: String): Intent
}

/**
 * v1 default: hand the message to WhatsApp or the SMS app through the share
 * sheet, so nothing is sent without the front desk seeing it.
 */
@Singleton
class ShareIntentSender @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationSender {

    override suspend fun sendText(mobile: String, message: String): SendResult {
        val intent = shareIntent(mobile, message).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            SendResult.Sent
        } catch (e: Exception) {
            SendResult.Failed("No app available to send this message")
        }
    }

    override fun shareIntent(mobile: String, message: String): Intent {
        val digits = mobile.filter { it.isDigit() }
        val withCountry = if (digits.length == 10) "91$digits" else digits
        val text = android.net.Uri.encode(message)
        return Intent(Intent.ACTION_VIEW, "https://wa.me/$withCountry?text=$text".toUri())
    }
}
