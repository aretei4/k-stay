package com.khaga.mobile.kstay.di

import com.khaga.mobile.kstay.BuildConfig
import com.khaga.mobile.kstay.data.backup.BackupDataSource
import com.khaga.mobile.kstay.data.backup.RoutingBackupDataSource
import com.khaga.mobile.kstay.data.license.ApiLicenseChecker
import com.khaga.mobile.kstay.data.license.LicenseChecker
import com.khaga.mobile.kstay.data.license.NoOpLicenseChecker
import com.khaga.mobile.kstay.data.remote.ChannelManagerClient
import com.khaga.mobile.kstay.data.remote.NoOpChannelManagerClient
import com.khaga.mobile.kstay.data.remote.NotificationSender
import com.khaga.mobile.kstay.data.remote.ShareIntentSender
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The one place the future online services are wired up (NFR-13).
 *
 * Moving to a real backend is a one-line change here plus the new class:
 *   - remote disable  -> replace [NoOpLicenseChecker] with an API checker
 *   - OTA sync        -> replace [NoOpChannelManagerClient]
 *   - backup          -> Drive or the hotel's own server, chosen in Settings
 *   - confirmations   -> replace [ShareIntentSender] with an SMS/WhatsApp API
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceModule {

    /**
     * [RoutingBackupDataSource] picks between Drive and the hotel's own server
     * from the owner's setting, so nothing downstream knows there is a choice.
     */
    @Binds
    @Singleton
    abstract fun bindBackupDataSource(impl: RoutingBackupDataSource): BackupDataSource

    @Binds
    @Singleton
    abstract fun bindNotificationSender(impl: ShareIntentSender): NotificationSender

    companion object {
        /**
         * A licence server is used only once one is configured. With no URL the
         * app behaves exactly as before — always ACTIVE, no network call — so a
         * build that forgets the field cannot lock a hotel out.
         */
        @Provides
        @Singleton
        fun provideLicenseChecker(): LicenseChecker =
            BuildConfig.LICENSE_URL
                .takeIf { it.isNotBlank() }
                ?.let { ApiLicenseChecker(baseUrl = it, appVersionCode = BuildConfig.VERSION_CODE) }
                ?: NoOpLicenseChecker()

        @Provides
        @Singleton
        fun provideChannelManagerClient(): ChannelManagerClient = NoOpChannelManagerClient()
    }
}
