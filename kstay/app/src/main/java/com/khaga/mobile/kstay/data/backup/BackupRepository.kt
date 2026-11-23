package com.khaga.mobile.kstay.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import android.util.Base64
import androidx.core.content.FileProvider
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.dao.AppMetaDao
import com.khaga.mobile.kstay.data.local.dao.HotelDao
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.PinHasher
import com.khaga.mobile.kstay.util.SecurePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backup and restore (FR-13).
 *
 * The AES key is derived from the owner PIN plus the hotel id. It is remembered
 * in EncryptedSharedPreferences after a successful unlock so the nightly
 * WorkManager job can run without asking anyone for a PIN; a restore always
 * derives the key from the PIN that is typed at that moment.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val snapshotter: DbSnapshotter,
    private val dataSource: BackupDataSource,
    private val appMetaDao: AppMetaDao,
    private val hotelDao: HotelDao,
    private val database: AppDatabase,
    private val securePrefs: SecurePrefs,
) {

    /** Called after setup and after every successful PIN unlock. */
    fun rememberBackupKey(pin: String, hotelId: Long = HotelEntity.HOTEL_ID) {
        val key = PinHasher.backupKey(pin, hotelId)
        securePrefs.put(KEY_BACKUP_KEY, Base64.encodeToString(key, Base64.NO_WRAP))
    }

    private fun rememberedKey(): ByteArray? =
        securePrefs.get(KEY_BACKUP_KEY)?.let { Base64.decode(it, Base64.NO_WRAP) }

    suspend fun lastBackupAt(): Long? =
        appMetaDao.get(AppMetaEntity.KEY_LAST_BACKUP_AT)?.toLongOrNull()

    suspend fun isAutoBackupOn(): Boolean =
        appMetaDao.get(AppMetaEntity.KEY_AUTO_BACKUP)?.toBooleanStrictOrNull() ?: true

    suspend fun setAutoBackup(on: Boolean) =
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_AUTO_BACKUP, on.toString()))

    suspend fun accountName(): String? = dataSource.accountName()

    suspend fun listBackups(): List<BackupFile> = dataSource.list()

    /** Warns on Settings after three quiet days. */
    suspend fun isStale(): Boolean {
        val last = lastBackupAt() ?: return true
        return System.currentTimeMillis() - last > 3L * 24 * 60 * 60 * 1000
    }

    /* ---------------- backup ---------------- */

    suspend fun backupNow(): BackupResult = withContext(Dispatchers.IO) {
        val key = rememberedKey()
            ?: return@withContext BackupResult.Failed("Unlock the app once so the backup key can be prepared")
        val hotel = hotelDao.get() ?: return@withContext BackupResult.Failed("Set up the hotel first")

        val plainZip = snapshotter.createZip()
        val encrypted = File(context.cacheDir, "upload_${System.currentTimeMillis()}.zip")
        try {
            BackupCrypto.encrypt(plainZip, encrypted, key)
            val name = DriveBackupDataSource.nameFor(
                hotelId = hotel.id,
                stamp = Dates.fileStamp(System.currentTimeMillis()),
                schemaVersion = AppDatabase.VERSION,
            )
            val result = dataSource.upload(encrypted, name)
            if (result is BackupResult.Success) {
                appMetaDao.put(
                    AppMetaEntity(AppMetaEntity.KEY_LAST_BACKUP_AT, System.currentTimeMillis().toString()),
                )
                dataSource.prune(KEEP_BACKUPS)
            }
            result
        } finally {
            plainZip.delete()
            encrypted.delete()
        }
    }

    /**
     * Emergency copy through the system share sheet — same zip, same encryption,
     * no Google account needed.
     */
    suspend fun exportToFile(): android.net.Uri? = withContext(Dispatchers.IO) {
        val key = rememberedKey() ?: return@withContext null
        val hotel = hotelDao.get() ?: return@withContext null
        val exportDir = File(context.cacheDir, "export").apply { mkdirs() }
        val plainZip = snapshotter.createZip()
        val target = File(
            exportDir,
            DriveBackupDataSource.nameFor(hotel.id, Dates.fileStamp(System.currentTimeMillis()), AppDatabase.VERSION),
        )
        try {
            BackupCrypto.encrypt(plainZip, target, key)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        } catch (e: Exception) {
            null
        } finally {
            plainZip.delete()
        }
    }

    /* ---------------- restore ---------------- */

    /**
     * Downloads, decrypts with the PIN that was just typed, checks the schema
     * version, then swaps the database file. The caller restarts the app.
     */
    suspend fun restore(file: BackupFile, pin: String): RestoreResult = withContext(Dispatchers.IO) {
        if (file.schemaVersion > AppDatabase.VERSION) {
            return@withContext RestoreResult.NewerSchema(file.schemaVersion, AppDatabase.VERSION)
        }
        val downloaded = dataSource.download(file)
            ?: return@withContext RestoreResult.Failed("Could not download the backup")

        restoreFromLocalFile(downloaded, pin)
    }

    /** Shared by Drive restore and "restore from a file on this phone". */
    suspend fun restoreFromLocalFile(encrypted: File, pin: String): RestoreResult = withContext(Dispatchers.IO) {
        val key = PinHasher.backupKey(pin, HotelEntity.HOTEL_ID)
        val plainZip = File(context.cacheDir, "restore_${System.currentTimeMillis()}.zip")
        try {
            if (!BackupCrypto.decrypt(encrypted, plainZip, key)) return@withContext RestoreResult.WrongPin

            // Close Room so the file can be replaced, then let Room reopen it and
            // run any migrations the older backup needs.
            if (database.isOpen) database.close()

            if (!snapshotter.restoreZip(plainZip)) {
                return@withContext RestoreResult.Failed("The backup did not contain a database")
            }
            RestoreResult.Success
        } catch (e: Exception) {
            RestoreResult.Failed(e.message ?: "Restore failed")
        } finally {
            plainZip.delete()
        }
    }

    companion object {
        const val KEEP_BACKUPS = 7
        private const val KEY_BACKUP_KEY = "backup_key"
    }
}
