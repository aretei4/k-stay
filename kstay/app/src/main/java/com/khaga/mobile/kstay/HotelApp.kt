package com.khaga.mobile.kstay

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.khaga.mobile.kstay.data.backup.BackupWorker
import com.khaga.mobile.kstay.data.license.LicenseWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class HotelApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Both jobs are unique and KEEP, so re-scheduling on every start is cheap.
        BackupWorker.schedule(this)
        LicenseWorker.schedule(this)
    }
}
