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

val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
