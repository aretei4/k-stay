package com.khaga.mobile.kstay.data.local.migration

import androidx.room.migration.Migration

/**
 * Every schema change ships a migration here — release builds never use a
 * destructive fallback (NFR-5), because the only copy of a hotel's data is on
 * the phone. Exported schemas live in `app/schemas` and are checked in, so a
 * migration test can open an old database and upgrade it.
 *
 * Add new migrations to [ALL] in order, e.g.
 *
 * ```
 * private val MIGRATION_1_2 = Migration(1, 2) { db ->
 *     db.execSQL("ALTER TABLE booking ADD COLUMN channel TEXT")
 * }
 * ```
 */
/** v2 — the back of an ID is kept beside the front (FR-8). */
private val MIGRATION_1_2 = Migration(1, 2) { db ->
    db.execSQL("ALTER TABLE guest ADD COLUMN id_photo_back_path TEXT")
}

/**
 * v3 - bills and the print log (PR-8, PR-9).
 *
 * The SQL is written the way Room generates it, because Room compares this
 * result against the exported schema on every open and refuses a database that
 * differs by so much as an index name.
 */
private val MIGRATION_2_3 = Migration(2, 3) { db ->
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `bill` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `booking_id` INTEGER NOT NULL,
            `bill_no` TEXT NOT NULL,
            `created_at` INTEGER NOT NULL,
            `total_paise` INTEGER NOT NULL,
            FOREIGN KEY(`booking_id`) REFERENCES `booking`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_bill_no` ON `bill` (`bill_no`)")
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_bill_booking_id` ON `bill` (`booking_id`)")

    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `print_log` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `bill_id` INTEGER NOT NULL,
            `printed_at` INTEGER NOT NULL,
            `printer_type` TEXT NOT NULL,
            `printer_name` TEXT,
            `copies` INTEGER NOT NULL,
            `user_id` INTEGER,
            `is_duplicate` INTEGER NOT NULL,
            `doc_kind` TEXT NOT NULL DEFAULT 'BILL',
            FOREIGN KEY(`bill_id`) REFERENCES `bill`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(`user_id`) REFERENCES `user`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_print_log_bill_id` ON `print_log` (`bill_id`)")
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_print_log_user_id` ON `print_log` (`user_id`)")
}

val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
