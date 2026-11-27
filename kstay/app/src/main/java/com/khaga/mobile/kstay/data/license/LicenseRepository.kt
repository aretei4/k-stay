package com.khaga.mobile.kstay.data.license

import android.util.Base64
import com.khaga.mobile.kstay.data.local.dao.AppMetaDao
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.util.SecurePrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caches the last license status in `app_meta` and exposes it as a StateFlow that
 * MainActivity observes (NFR-10).
 *
 * The cached row is signed with an HMAC whose key lives in EncryptedSharedPreferences,
 * so editing the database by hand on a rooted phone does not re-enable the app.
 * With no network the cached status is used; a failed check never changes access.
 */
@Singleton
class LicenseRepository @Inject constructor(
    private val appMetaDao: AppMetaDao,
    private val checker: LicenseChecker,
    private val securePrefs: SecurePrefs,
) {

    private val _access = MutableStateFlow(AppAccess.ACTIVE)
    val access: StateFlow<AppAccess> = _access.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Grace period in days before an unchecked app drops to READ_ONLY. Off in v1. */
    var gracePeriodDays: Int = 0

    /**
     * What this hotel is called on the licence server.
     *
     * Null until the owner enters it. It is deliberately not derived from
     * anything on the phone: [com.khaga.mobile.kstay.data.local.entity.HotelEntity.HOTEL_ID]
     * is the constant 1 in every install ever shipped, so using it told the
     * server nothing and made one licence cover every hotel at once.
     */
    suspend fun hotelId(): String? =
        appMetaDao.get(AppMetaEntity.KEY_LICENSE_HOTEL_ID)?.takeIf { it.isNotBlank() }

    suspend fun setHotelId(value: String) {
        val trimmed = value.trim()
        if (trimmed.isBlank()) {
            appMetaDao.remove(AppMetaEntity.KEY_LICENSE_HOTEL_ID)
        } else {
            appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_LICENSE_HOTEL_ID, trimmed))
        }
    }

    suspend fun deviceId(): String {
        appMetaDao.get(AppMetaEntity.KEY_DEVICE_ID)?.let { return it }
        val fresh = UUID.randomUUID().toString()
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_DEVICE_ID, fresh))
        return fresh
    }

    /** Loads the cached status into the StateFlow. Called at app start. */
    suspend fun loadCached() {
        val cached = readCached() ?: return
        _access.value = cached.access
        _message.value = cached.message
    }

    /**
     * Asks the [LicenseChecker] and caches the answer. Returns the status in force
     * afterwards. A failure keeps the cached value, so losing the network never
     * locks a hotel out.
     */
    suspend fun refresh(): LicenseStatus {
        val cached = readCached()
        val hotelId = hotelId()

        if (hotelId == null) {
            // No id, no call. Asking about a hotel this install cannot name
            // would only ever earn a 404, and sending a made-up id would let one
            // licence decide the fate of every install.
            val status = cached ?: LicenseStatus(AppAccess.ACTIVE, null, null, 0L)
            applyGracePeriod(status)
            return status
        }

        val fresh = runCatching { checker.fetchStatus(deviceId(), hotelId) }.getOrNull()

        if (fresh == null) {
            val status = cached ?: LicenseStatus(AppAccess.ACTIVE, null, null, 0L)
            applyGracePeriod(status)
            return status
        }

        writeCached(fresh)
        _access.value = fresh.access
        _message.value = fresh.message
        return fresh
    }

    private fun applyGracePeriod(status: LicenseStatus) {
        if (gracePeriodDays <= 0) {
            _access.value = status.access
            _message.value = status.message
            return
        }
        val staleFor = System.currentTimeMillis() - status.checkedAt
        val limit = gracePeriodDays * 24L * 60L * 60L * 1000L
        _access.value = if (status.checkedAt > 0 && staleFor > limit) AppAccess.READ_ONLY else status.access
        _message.value = status.message
    }

    private suspend fun readCached(): LicenseStatus? {
        val raw = appMetaDao.get(AppMetaEntity.KEY_LICENSE_STATUS) ?: return null
        val checkedAt = appMetaDao.get(AppMetaEntity.KEY_LICENSE_CHECKED_AT)?.toLongOrNull() ?: 0L
        val message = appMetaDao.get(AppMetaEntity.KEY_LICENSE_MESSAGE)
        val signature = appMetaDao.get(AppMetaEntity.KEY_LICENSE_HMAC)

        if (signature == null || signature != sign(raw, checkedAt)) {
            // Tampered or truncated: fall back to the safe default rather than trusting it.
            return LicenseStatus(AppAccess.ACTIVE, null, null, 0L)
        }
        val access = runCatching { AppAccess.valueOf(raw) }.getOrDefault(AppAccess.ACTIVE)
        return LicenseStatus(access, message, null, checkedAt)
    }

    private suspend fun writeCached(status: LicenseStatus) {
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_LICENSE_STATUS, status.access.name))
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_LICENSE_CHECKED_AT, status.checkedAt.toString()))
        status.message?.let { appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_LICENSE_MESSAGE, it)) }
        appMetaDao.put(
            AppMetaEntity(AppMetaEntity.KEY_LICENSE_HMAC, sign(status.access.name, status.checkedAt)),
        )
    }

    private fun sign(access: String, checkedAt: Long): String {
        val key = securePrefs.orCreateSecret(SecurePrefs.KEY_LICENSE_HMAC)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return Base64.encodeToString(mac.doFinal("$access|$checkedAt".toByteArray()), Base64.NO_WRAP)
    }
}
