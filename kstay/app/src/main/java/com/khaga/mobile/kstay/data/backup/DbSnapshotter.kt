package com.khaga.mobile.kstay.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.khaga.mobile.kstay.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns the live database plus the ID photos into one zip, and puts one back.
 *
 * A WAL checkpoint runs first so the `.db` file on its own is complete.
 */
@Singleton
class DbSnapshotter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase,
) {

    val photosDir: File get() = File(context.filesDir, PHOTOS_DIR).apply { mkdirs() }

    private val dbFile: File get() = context.getDatabasePath(AppDatabase.NAME)

    /** Writes a plain (unencrypted) zip of the DB and photos into the cache. */
    suspend fun createZip(): File = withContext(Dispatchers.IO) {
        checkpoint()

        val out = File(context.cacheDir, "snapshot_${System.currentTimeMillis()}.zip")
        ZipOutputStream(FileOutputStream(out).buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DB_ENTRY))
            dbFile.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()

            photosDir.listFiles()?.forEach { photo ->
                zip.putNextEntry(ZipEntry("$PHOTOS_DIR/${photo.name}"))
                photo.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        out
    }

    /**
     * Replaces the live database and photos with the contents of [zip].
     * The caller closes the database first and restarts the app afterwards.
     */
    suspend fun restoreZip(zip: File): Boolean = withContext(Dispatchers.IO) {
        val staged = File(context.cacheDir, "restore_db_${System.currentTimeMillis()}")
        val stagedPhotos = File(context.cacheDir, "restore_photos_${System.currentTimeMillis()}").apply { mkdirs() }
        var sawDb = false

        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry: ZipEntry? = input.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == DB_ENTRY -> {
                        FileOutputStream(staged).use { input.copyTo(it) }
                        sawDb = true
                    }
                    name.startsWith("$PHOTOS_DIR/") && !entry.isDirectory -> {
                        val safeName = File(name).name // never trust a path from a zip
                        FileOutputStream(File(stagedPhotos, safeName)).use { input.copyTo(it) }
                    }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
        if (!sawDb) return@withContext false

        // Swap in the restored files only once everything unpacked cleanly.
        dbFile.parentFile?.mkdirs()
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        staged.copyTo(dbFile, overwrite = true)
        staged.delete()

        photosDir.listFiles()?.forEach { it.delete() }
        stagedPhotos.listFiles()?.forEach { it.copyTo(File(photosDir, it.name), overwrite = true) }
        stagedPhotos.deleteRecursively()
        true
    }

    /** Reads the Room schema version straight out of a restored database file. */
    fun schemaVersionOf(dbCopy: File): Int = runCatching {
        android.database.sqlite.SQLiteDatabase.openDatabase(
            dbCopy.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY,
        ).use { db ->
            db.rawQuery("PRAGMA user_version", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }
    }.getOrDefault(0)

    private fun checkpoint() {
        runCatching {
            database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        }
    }

    companion object {
        const val DB_ENTRY = "hotel.db"
        const val PHOTOS_DIR = "id_photos"
    }
}
