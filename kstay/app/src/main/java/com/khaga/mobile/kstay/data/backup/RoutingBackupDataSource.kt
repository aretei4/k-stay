package com.khaga.mobile.kstay.data.backup

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends every call to whichever destination the owner has chosen (NFR-13).
 *
 * This is what Hilt binds, so [BackupRepository] and the backup screen never
 * learn there is more than one place backups can go. Drive stays the default,
 * and a half-configured server falls back to it rather than failing: a hotel
 * that has typed in half a URL should still get its nightly backup.
 */
@Singleton
class RoutingBackupDataSource @Inject constructor(
    private val settings: BackupSettings,
    private val drive: DriveBackupDataSource,
    private val server: ApiBackupDataSource,
) : BackupDataSource {

    private fun current(): BackupDataSource =
        if (settings.destination.value == BackupDestination.SERVER && settings.serverConfigured) {
            server
        } else {
            drive
        }

    override suspend fun isConnected(): Boolean = current().isConnected()

    override suspend fun accountName(): String? = current().accountName()

    override suspend fun upload(file: File, name: String): BackupResult = current().upload(file, name)

    override suspend fun list(): List<BackupFile> = current().list()

    override suspend fun download(file: BackupFile): File? = current().download(file)

    override suspend fun delete(fileId: String) = current().delete(fileId)

    override suspend fun prune(keep: Int) = current().prune(keep)
}
