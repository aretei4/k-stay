package com.khaga.mobile.kstay.util

import android.content.Context
import androidx.core.content.FileProvider
import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** FR-11 — the bookings behind a report, as a CSV the owner can open in Excel. */
@Singleton
class CsvExporter @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun exportBookings(rows: List<BookingListItem>, fileName: String): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "export").apply { mkdirs() }
            val file = File(dir, fileName)

            file.bufferedWriter().use { out ->
                out.appendLine(
                    listOf(
                        "Booking no", "Guest", "Mobile", "Source", "OTA ref", "Rooms",
                        "Check-in", "Check-out", "Nights", "Status",
                        "Room amount", "Extras", "Total", "Paid", "Balance",
                    ).joinToString(","),
                )
                rows.forEach { item ->
                    val b = item.booking
                    out.appendLine(
                        listOf(
                            b.bookingNo,
                            item.guestName,
                            item.guestMobile,
                            item.sourceName,
                            b.otaRef.orEmpty(),
                            item.roomNumbers.orEmpty(),
                            Dates.isoDate(b.checkInDate),
                            Dates.isoDate(b.checkOutDate),
                            Dates.nights(b.checkInDate, b.checkOutDate).toString(),
                            b.status.name,
                            Money.plain(b.totalAmount),
                            Money.plain(item.chargesAmount),
                            Money.plain(item.grossAmount),
                            Money.plain(item.paidAmount),
                            Money.plain(item.balanceAmount),
                        ).joinToString(",") { escape(it) },
                    )
                }
            }
            file
        }

    fun shareUri(file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    private fun escape(value: String): String =
        if (value.contains(',') || value.contains('"')) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
