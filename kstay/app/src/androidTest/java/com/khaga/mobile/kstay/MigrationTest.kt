package com.khaga.mobile.kstay

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.migration.ALL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens an older database and upgrades it with the real migrations (NFR-5).
 * Needs a device or emulator, because it exercises the on-disk SQLite file.
 *
 * Every schema version adds a case here: the phone holds the only copy of a
 * hotel's data, so no release build may fall back to dropping it.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun openLatestSchema() {
        helper.createDatabase(TEST_DB, AppDatabase.VERSION).close()
        helper.runMigrationsAndValidate(TEST_DB, AppDatabase.VERSION, true, *ALL).close()
    }

    /** v2 added the back of the ID; a guest photographed at v1 keeps their front. */
    @Test
    fun migrate1To2KeepsTheGuest() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO guest (name, mobile, id_type, id_number, id_photo_path) " +
                    "VALUES ('Rahul Mehta', '9876543210', 'Aadhaar', '1234', '/photos/front.jpg')",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 2, true, *ALL).use { db ->
            db.query("SELECT name, id_photo_path, id_photo_back_path FROM guest").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Rahul Mehta", cursor.getString(0))
                assertEquals("/photos/front.jpg", cursor.getString(1))
                assertTrue("the back should start empty", cursor.isNull(2))
            }
        }
    }

    companion object {
        private const val TEST_DB = "migration-test.db"
    }
}
