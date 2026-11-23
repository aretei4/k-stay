package com.khaga.mobile.kstay.data.license

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Re-checks the license every 12 h when online (NFR-10). */
@HiltWorker
class LicenseWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val licenseRepository: LicenseRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        licenseRepository.refresh(HotelEntity.HOTEL_ID.toString())
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "kstay-license-check"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<LicenseWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
