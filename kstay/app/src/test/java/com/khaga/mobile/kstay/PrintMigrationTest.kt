package com.khaga.mobile.kstay

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.entity.BillEntity
import com.khaga.mobile.kstay.data.local.entity.PrintLogEntity
import com.khaga.mobile.kstay.data.local.migration.ALL
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Upgrades a real v2 database file to v3 with the real migration (NFR-5).
 *
 * This runs without a device: the v2 schema is rebuilt from the exported
 * `2.json`, exactly as Room's own MigrationTestHelper does, and then Room is
 * asked to open it. Room validates every column, index and default against the
 * exported v3 schema on open and throws if the migration produced anything
 * else, so a wrong column type or a stray DEFAULT fails here rather than on a
 * hotel's phone — where the only copy of their data lives.
 */
@RunWith(AndroidJUnit4::class)
class PrintMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var database: AppDatabase? = null

    @After
    fun tearDown() {
        database?.close()
        context.getDatabasePath(DB_NAME).let { file ->
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun v2UpgradesToV3AndKeepsTheBooking() {
        createV2WithOneBooking()

        val db = openWithMigrations()
        // Room validated the schema while opening; now check the data survived.
        db.query("SELECT booking_no FROM booking").use { cursor ->
            assertTrue("the booking should still be there", cursor.moveToFirst())
            assertEquals("BK26-0001", cursor.getString(0))
        }
        db.query("SELECT COUNT(*) FROM bill").use { cursor ->
            cursor.moveToFirst()
            assertEquals("a fresh install of the table starts empty", 0, cursor.getInt(0))
        }
    }

    @Test
    fun theUpgradedTablesTakeBillsAndPrintLogs() = runBlocking {
        createV2WithOneBooking()
        openWithMigrations()
        val db = requireNotNull(database)

        val billId = db.billDao().insert(
            BillEntity(bookingId = 1, billNo = "KS-2611-0001", createdAt = 1L, totalPaise = 360_000),
        )
        db.printLogDao().insert(
            PrintLogEntity(
                billId = billId,
                printedAt = 2L,
                printerType = "BT_ESC_POS",
                printerName = "Thermal 58",
                copies = 1,
                userId = null,
            ),
        )

        assertEquals(1, db.printLogDao().countBillPrints(billId))
        assertEquals("KS-2611-0001", db.billDao().byBooking(1)?.billNo)
    }

    /** T5 — a reprint is the second BILL row, and it is the one marked. */
    @Test
    fun aReprintIsASecondRowInTheLog() = runBlocking {
        createV2WithOneBooking()
        openWithMigrations()
        val db = requireNotNull(database)

        val billId = db.billDao().insert(
            BillEntity(bookingId = 1, billNo = "KS-2611-0002", createdAt = 1L, totalPaise = 100),
        )
        db.printLogDao().insert(log(billId, duplicate = false))
        db.printLogDao().insert(log(billId, duplicate = true))

        assertEquals(2, db.printLogDao().countBillPrints(billId))
    }

    /**
     * The reason `doc_kind` exists: an advance receipt must not make the final
     * bill that follows it come out stamped DUPLICATE.
     */
    @Test
    fun advanceReceiptsDoNotCountAsBillPrints() = runBlocking {
        createV2WithOneBooking()
        openWithMigrations()
        val db = requireNotNull(database)

        val billId = db.billDao().insert(
            BillEntity(bookingId = 1, billNo = "KS-2611-0003", createdAt = 1L, totalPaise = 100),
        )
        db.printLogDao().insert(log(billId, docKind = PrintLogEntity.DOC_ADVANCE))
        db.printLogDao().insert(log(billId, docKind = PrintLogEntity.DOC_ADVANCE))

        assertEquals("only final bills count", 0, db.printLogDao().countBillPrints(billId))
    }

    @Test
    fun aBillNumberCannotBeIssuedTwice() = runBlocking {
        createV2WithOneBooking()
        openWithMigrations()
        val db = requireNotNull(database)

        db.billDao().insert(
            BillEntity(bookingId = 1, billNo = "KS-2611-0004", createdAt = 1L, totalPaise = 100),
        )
        try {
            db.billDao().insert(
                BillEntity(bookingId = 1, billNo = "KS-2611-0004", createdAt = 2L, totalPaise = 100),
            )
            fail("a duplicate bill number should be rejected")
        } catch (expected: android.database.sqlite.SQLiteConstraintException) {
            // The unique index is what stops two guests holding the same number.
        }
    }

    /* ---------------- fixtures ---------------- */

    private fun log(
        billId: Long,
        duplicate: Boolean = false,
        docKind: String = PrintLogEntity.DOC_BILL,
    ) = PrintLogEntity(
        billId = billId,
        printedAt = 3L,
        printerType = "NET_ESC_POS",
        printerName = "192.168.1.50:9100",
        copies = 1,
        userId = null,
        isDuplicate = duplicate,
        docKind = docKind,
    )

    private fun openWithMigrations(): SupportSQLiteDatabase {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            .addMigrations(*ALL)
            .build()
        database = db
        // Opening is what triggers the migration and Room's schema validation.
        return db.openHelper.writableDatabase
    }

    /** A v2 database built from the exported schema, with one booking in it. */
    private fun createV2WithOneBooking() {
        val schema = JSONObject(readSchema(2)).getJSONObject("database")
        val statements = mutableListOf<String>()

        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            statements += entity.getString("createSql").replace(TABLE_TOKEN, table)
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                statements += indices.getJSONObject(j).getString("createSql")
                    .replace(TABLE_TOKEN, table)
            }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) statements += setup.getString(i)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(DB_NAME)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(2) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            statements.forEach(db::execSQL)
                            db.execSQL(
                                "INSERT INTO booking_source (id, name, commission_pct, is_ota, active) " +
                                    "VALUES (1, 'Direct', 0.0, 0, 1)",
                            )
                            db.execSQL(
                                "INSERT INTO guest (id, name, mobile) VALUES (1, 'Anil Das', '9876543210')",
                            )
                            db.execSQL(
                                "INSERT INTO booking (id, booking_no, source_id, ota_ref, guest_id, " +
                                    "check_in_date, check_out_date, adults, children, status, " +
                                    "total_amount, advance_amount, notes, gst_invoice, created_by, " +
                                    "created_at, updated_at) VALUES (1, 'BK26-0001', 1, NULL, 1, " +
                                    "20777, 20779, 2, 0, 'CHECKED_OUT', 300000, 0, NULL, 0, 1, 0, 0)",
                            )
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) = Unit
                    },
                )
                .build(),
        )
        helper.writableDatabase.use { /* created and seeded */ }
        helper.close()
    }

    /** Unit tests run from the module directory, but do not insist on it. */
    private fun readSchema(version: Int): String {
        val relative = "schemas/com.khaga.mobile.kstay.data.local.AppDatabase/" + version + ".json"
        val candidates = listOf(File(relative), File("app/" + relative), File("../" + relative))
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("exported schema " + version + ".json not found from " + File(".").absolutePath)
    }

    private companion object {
        const val DB_NAME = "print-migration-test.db"
        /** The exported SQL already wraps this in backticks of its own. */
        const val TABLE_TOKEN = "\${TABLE_NAME}"
    }
}
