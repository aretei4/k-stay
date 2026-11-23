package com.khaga.mobile.kstay

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.migration.ALL
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens an older database and upgrades it with the real migrations (NFR-5).
 * Needs a device or emulator, because it exercises the on-disk SQLite file.
 *
 * At schema version 1 there is nothing to migrate yet, so this only proves the
 * exported schema in `app/schemas` opens. Every later version adds a case here.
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

    companion object {
        private const val TEST_DB = "migration-test.db"
    }
}
