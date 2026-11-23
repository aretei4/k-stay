package com.khaga.mobile.kstay.di

import com.khaga.mobile.kstay.data.backup.BackupDataSource
import com.khaga.mobile.kstay.data.backup.DriveBackupDataSource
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
 *   - backup          -> replace [DriveBackupDataSource] with a server source
 *   - confirmations   -> replace [ShareIntentSender] with an SMS/WhatsApp API
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceModule {

    @Binds
    @Singleton
    abstract fun bindBackupDataSource(impl: DriveBackupDataSource): BackupDataSource

    @Binds
    @Singleton
    abstract fun bindNotificationSender(impl: ShareIntentSender): NotificationSender

    companion object {
        @Provides
        @Singleton
        fun provideLicenseChecker(): LicenseChecker = NoOpLicenseChecker()

        @Provides
        @Singleton
        fun provideChannelManagerClient(): ChannelManagerClient = NoOpChannelManagerClient()
    }
}
