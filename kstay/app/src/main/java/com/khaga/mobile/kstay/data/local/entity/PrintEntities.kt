package com.khaga.mobile.kstay.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The bill a guest was handed (PR-8, PR-9).
 *
 * A row is created the first time a bill is produced for a booking — opening
 * the bill screen, printing, or sharing — rather than at check-out, so a
 * cancelled stay never consumes a number.
 *
 * The total is stored with the row because a bill is a document that was handed
 * over: it has to still read the same if someone edits a charge afterwards.
 */
@Entity(
    tableName = "bill",
    foreignKeys = [
        ForeignKey(
            entity = BookingEntity::class,
            parentColumns = ["id"],
            childColumns = ["booking_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bill_no"], unique = true),
        Index(value = ["booking_id"]),
    ],
)
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "booking_id") val bookingId: Long,
    /** `KS-YYMM-0001`. */
    @ColumnInfo(name = "bill_no") val billNo: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
)

/** Every print attempt that reached a printer (PR-8). */
@Entity(
    tableName = "print_log",
    foreignKeys = [
        ForeignKey(
            entity = BillEntity::class,
            parentColumns = ["id"],
            childColumns = ["bill_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["user_id"],
        ),
    ],
    indices = [
        Index(value = ["bill_id"]),
        Index(value = ["user_id"]),
    ],
)
data class PrintLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "bill_id") val billId: Long,
    @ColumnInfo(name = "printed_at") val printedAt: Long,
    /** BT_ESC_POS / NET_ESC_POS / ANDROID_PDF. */
    @ColumnInfo(name = "printer_type") val printerType: String,
    @ColumnInfo(name = "printer_name") val printerName: String?,
    val copies: Int = 1,
    @ColumnInfo(name = "user_id") val userId: Long?,
    @ColumnInfo(name = "is_duplicate") val isDuplicate: Boolean = false,
    /**
     * [DOC_BILL] or [DOC_ADVANCE].
     *
     * Not in the requirements sketch, and needed: an advance receipt and a final
     * bill are different documents printed from the same booking. Without this
     * column, printing an advance receipt would make the bill that follows it
     * come out stamped DUPLICATE (PR-9) even though the guest never saw one.
     */
    // The SQL default is declared here as well as in the migration: Room checks
    // the live table against the exported schema on every open and a default
    // that exists in only one of the two is a mismatch it refuses to start on.
    @ColumnInfo(name = "doc_kind", defaultValue = DOC_BILL) val docKind: String = DOC_BILL,
) {
    companion object {
        const val DOC_BILL = "BILL"
        const val DOC_ADVANCE = "ADVANCE"
    }
}
