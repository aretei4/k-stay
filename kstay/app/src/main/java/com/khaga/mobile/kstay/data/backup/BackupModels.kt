package com.khaga.mobile.kstay.data.backup

import android.app.PendingIntent

/** One backup sitting in the owner's Drive appDataFolder. */
data class BackupFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val createdAtMillis: Long,
    val schemaVersion: Int,
)

sealed interface BackupResult {
    data class Success(val file: BackupFile) : BackupResult
    data object NotSignedIn : BackupResult
    data class NeedsConsent(val pendingIntent: PendingIntent) : BackupResult
    data class Failed(val message: String) : BackupResult
}

sealed interface RestoreResult {
    data object Success : RestoreResult
    data object WrongPin : RestoreResult
    data class NewerSchema(val backupVersion: Int, val appVersion: Int) : RestoreResult
    data class Failed(val message: String) : RestoreResult
}

sealed interface DriveAuth {
    data class Token(val value: String) : DriveAuth
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuth
    data class Failed(val message: String) : DriveAuth
}
