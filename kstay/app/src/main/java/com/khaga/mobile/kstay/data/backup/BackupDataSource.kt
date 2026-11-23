package com.khaga.mobile.kstay.data.backup

import java.io.File

/**
 * Where backups live (NFR-13). v1 binds [DriveBackupDataSource]; moving to an
 * own-server backup later is one new class and one Hilt binding.
 *
 * Nothing here throws to the UI — every call returns a result type.
 */
interface BackupDataSource {

    /** Is an account connected and authorised for the appDataFolder scope? */
    suspend fun isConnected(): Boolean

    /** The signed-in account's email, when known. */
    suspend fun accountName(): String?

    suspend fun upload(file: File, name: String): BackupResult

    suspend fun list(): List<BackupFile>

    /** Downloads [file] into the cache and returns the local copy. */
    suspend fun download(file: BackupFile): File?

    suspend fun delete(fileId: String)

    /** Keeps only the newest [keep] backups. */
    suspend fun prune(keep: Int)
}
