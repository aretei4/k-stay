package com.khaga.mobile.kstay.data.license

/** What the app is allowed to do right now. */
enum class AppAccess { ACTIVE, READ_ONLY, DISABLED }

data class LicenseStatus(
    val access: AppAccess,
    /** Shown on the disabled screen. */
    val message: String?,
    /** Epoch millis, optional expiry. */
    val validUntil: Long?,
    val checkedAt: Long,
)

/**
 * The remote disable hook (NFR-10 / NFR-13).
 *
 * v1 binds [NoOpLicenseChecker]. Pointing the app at a real backend later means
 * writing one new class and changing one Hilt binding — no screen, ViewModel or
 * Room change. Implementations must never throw to the UI and never block an
 * offline workflow.
 */
interface LicenseChecker {
    suspend fun fetchStatus(deviceId: String, hotelId: String): LicenseStatus
}

/** v1 default: always ACTIVE, no network call. */
class NoOpLicenseChecker : LicenseChecker {
    override suspend fun fetchStatus(deviceId: String, hotelId: String): LicenseStatus =
        LicenseStatus(AppAccess.ACTIVE, null, null, System.currentTimeMillis())
}
