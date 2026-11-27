package com.khaga.mobile.kstay.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.khaga.mobile.kstay.data.local.entity.BillEntity
import com.khaga.mobile.kstay.data.local.entity.PrintLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BillDao {
    @Insert
    suspend fun insert(bill: BillEntity): Long

    @Query("SELECT * FROM bill WHERE booking_id = :bookingId LIMIT 1")
    suspend fun byBooking(bookingId: Long): BillEntity?

    @Query("SELECT * FROM bill WHERE bill_no = :billNo LIMIT 1")
    suspend fun byNo(billNo: String): BillEntity?

    @Query("UPDATE bill SET total_paise = :totalPaise WHERE id = :id")
    suspend fun updateTotal(id: Long, totalPaise: Long)
}

@Dao
interface PrintLogDao {
    @Insert
    suspend fun insert(log: PrintLogEntity): Long

    /** Final bills only: an advance receipt must not make the bill a reprint. */
    @Query("SELECT COUNT(*) FROM print_log WHERE bill_id = :billId AND doc_kind = 'BILL'")
    suspend fun countBillPrints(billId: Long): Int

    /** The print history shown on a booking, newest first. */
    @Query(
        """
        SELECT p.printed_at AS printedAt,
               p.printer_type AS printerType,
               p.printer_name AS printerName,
               p.copies AS copies,
               p.is_duplicate AS isDuplicate,
               p.doc_kind AS docKind,
               u.name AS userName
        FROM print_log p
        JOIN bill b ON b.id = p.bill_id
        LEFT JOIN user u ON u.id = p.user_id
        WHERE b.booking_id = :bookingId
        ORDER BY p.printed_at DESC
        """,
    )
    fun observeForBooking(bookingId: Long): Flow<List<PrintLogRow>>
}

/** One line of a booking print history. */
data class PrintLogRow(
    val printedAt: Long,
    val printerType: String,
    val printerName: String?,
    val copies: Int,
    val isDuplicate: Boolean,
    val docKind: String,
    val userName: String?,
)
