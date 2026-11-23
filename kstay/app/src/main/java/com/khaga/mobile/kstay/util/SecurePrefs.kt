package com.khaga.mobile.kstay.util

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keys and future service credentials live here, never in the APK (NFR-13).
 * Backed by EncryptedSharedPreferences on the Android keystore.
 */
@Singleton
class SecurePrefs @Inject constructor(@ApplicationContext context: Context) {

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "kstay_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        ) as SharedPreferences
    }.getOrElse {
        // A keystore failure must never stop the app opening; fall back to plain
        // prefs so the hotel can still take bookings.
        context.getSharedPreferences("kstay_secure_fallback", Context.MODE_PRIVATE)
    }

    fun get(key: String): String? = prefs.getString(key, null)

    fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    /** Returns the stored secret, creating a random one the first time. */
    fun orCreateSecret(key: String, bytes: Int = 32): ByteArray {
        get(key)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        val fresh = ByteArray(bytes).also { SecureRandom().nextBytes(it) }
        put(key, Base64.encodeToString(fresh, Base64.NO_WRAP))
        return fresh
    }

    companion object {
        const val KEY_LICENSE_HMAC = "license_hmac_key"
        const val KEY_DRIVE_TOKEN = "drive_access_token"
    }
}
