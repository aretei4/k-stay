package com.khaga.mobile.kstay.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/* ------------------------------------------------------------------ *
 * Conventions
 *   dates  : epoch day (Long)   -- LocalDate.toEpochDay()
 *   money  : paise (Long)       -- 1500 rupees == 150_000
 *   times  : epoch millis (Long)
 * ------------------------------------------------------------------ */

enum class UserRole { OWNER, STAFF }

enum class RoomType { STANDARD, DELUXE, SUITE }

enum class BookingStatus {
    CONFIRMED, CHECKED_IN, CHECKED_OUT, CANCELLED, NO_SHOW;

    /** Statuses that hold a room and therefore take part in the overlap check. */
    companion object {
        val ACTIVE: List<String> = listOf(CONFIRMED.name, CHECKED_IN.name)
    }
}

enum class ChargeType { ROOM, FOOD, LAUNDRY, EXTRA_BED, OTHER, DISCOUNT }

enum class PaymentMode { CASH, UPI, CARD, OTA_PREPAID }

/** Exactly one row, id is always [HOTEL_ID]. */
@Entity(tableName = "hotel")
data class HotelEntity(
    @PrimaryKey val id: Long = HOTEL_ID,
    val name: String,
    val address: String,
    val phone: String,
    val gstin: String?,
    @ColumnInfo(name = "check_in_time") val checkInTime: String,
    @ColumnInfo(name = "check_out_time") val checkOutTime: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    companion object { const val HOTEL_ID = 1L }
}

@Entity(
    tableName = "user",
    indices = [Index(value = ["mobile"])],
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val mobile: String,
    @ColumnInfo(name = "pin_hash") val pinHash: String,
    @ColumnInfo(name = "pin_salt") val pinSalt: String,
    val role: UserRole,
    val active: Boolean = true,
)

@Entity(
    tableName = "room",
    indices = [Index(value = ["room_no"], unique = true)],
)
data class RoomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "room_no") val roomNo: String,
    val type: RoomType,
    @ColumnInfo(name = "base_rate") val baseRate: Long,
    @ColumnInfo(name = "max_guests") val maxGuests: Int,
    val active: Boolean = true,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
) {
    companion object { const val MAX_ROOMS = 20 }
}

@Entity(
    tableName = "booking_source",
    indices = [Index(value = ["name"], unique = true)],
)
data class BookingSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "commission_pct") val commissionPct: Double = 0.0,
    @ColumnInfo(name = "is_ota") val isOta: Boolean = false,
    val active: Boolean = true,
)

@Entity(
    tableName = "guest",
    indices = [Index(value = ["mobile"])],
)
data class GuestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val mobile: String,
    val email: String? = null,
    @ColumnInfo(name = "id_type") val idType: String? = null,
    @ColumnInfo(name = "id_number") val idNumber: String? = null,
    @ColumnInfo(name = "id_photo_path") val idPhotoFrontPath: String? = null,
    @ColumnInfo(name = "id_photo_back_path") val idPhotoBackPath: String? = null,
    val address: String? = null,
)

@Entity(
    tableName = "booking",
    foreignKeys = [
        ForeignKey(
            entity = BookingSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_id"],
        ),
        ForeignKey(
            entity = GuestEntity::class,
            parentColumns = ["id"],
            childColumns = ["guest_id"],
        ),
    ],
    indices = [
        Index(value = ["booking_no"], unique = true),
        Index(value = ["check_in_date"]),
        Index(value = ["status"]),
        Index(value = ["ota_ref"]),
        // SQLite treats NULLs as distinct, so direct bookings (no ota_ref) never clash.
        Index(value = ["source_id", "ota_ref"], unique = true),
        Index(value = ["guest_id"]),
    ],
)
data class BookingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "booking_no") val bookingNo: String,
    @ColumnInfo(name = "source_id") val sourceId: Long,
    @ColumnInfo(name = "ota_ref") val otaRef: String?,
    @ColumnInfo(name = "guest_id") val guestId: Long,
    @ColumnInfo(name = "check_in_date") val checkInDate: Long,
    @ColumnInfo(name = "check_out_date") val checkOutDate: Long,
    val adults: Int,
    val children: Int,
    val status: BookingStatus,
    @ColumnInfo(name = "total_amount") val totalAmount: Long,
    @ColumnInfo(name = "advance_amount") val advanceAmount: Long,
    val notes: String?,
    @ColumnInfo(name = "gst_invoice") val gstInvoice: Boolean = false,
    @ColumnInfo(name = "arrived_at") val arrivedAt: Long? = null,
    @ColumnInfo(name = "departed_at") val departedAt: Long? = null,
    @ColumnInfo(name = "created_by") val createdBy: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "booking_room",
    foreignKeys = [
        ForeignKey(
            entity = BookingEntity::class,
            parentColumns = ["id"],
            childColumns = ["booking_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = RoomEntity::class,
            parentColumns = ["id"],
            childColumns = ["room_id"],
        ),
    ],
    indices = [
        Index(value = ["room_id", "check_in_date", "check_out_date"]),
        Index(value = ["booking_id"]),
    ],
)
data class BookingRoomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "booking_id") val bookingId: Long,
    @ColumnInfo(name = "room_id") val roomId: Long,
    @ColumnInfo(name = "rate_per_night") val ratePerNight: Long,
    @ColumnInfo(name = "check_in_date") val checkInDate: Long,
    @ColumnInfo(name = "check_out_date") val checkOutDate: Long,
)

@Entity(
    tableName = "charge",
    foreignKeys = [
        ForeignKey(
            entity = BookingEntity::class,
            parentColumns = ["id"],
            childColumns = ["booking_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["booking_id"])],
)
data class ChargeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "booking_id") val bookingId: Long,
    val type: ChargeType,
    /** Negative for DISCOUNT. */
    val amount: Long,
    val note: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "payment",
    foreignKeys = [
        ForeignKey(
            entity = BookingEntity::class,
            parentColumns = ["id"],
            childColumns = ["booking_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["booking_id"])],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "booking_id") val bookingId: Long,
    val amount: Long,
    val mode: PaymentMode,
    @ColumnInfo(name = "paid_at") val paidAt: Long,
    val note: String? = null,
)

@Entity(tableName = "app_meta")
data class AppMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
) {
    companion object {
        const val KEY_SCHEMA_VERSION = "schema_version"
        const val KEY_LAST_BACKUP_AT = "last_backup_at"
        const val KEY_LICENSE_STATUS = "license_status"
        const val KEY_LICENSE_CHECKED_AT = "license_checked_at"
        const val KEY_LICENSE_MESSAGE = "license_message"
        const val KEY_LICENSE_HMAC = "license_hmac"
        /**
         * The id this hotel is known by on the licence server, typed in by the
         * owner from what the supplier issued. In app_meta rather than prefs so
         * it survives into the backup: a hotel that replaces its phone and
         * restores is still the same hotel and keeps its licence.
         */
        const val KEY_LICENSE_HOTEL_ID = "license_hotel_id"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_SETUP_DONE = "setup_done"
        const val KEY_BOOKING_SEQ = "booking_seq"
        const val KEY_BILL_SEQ = "bill_seq"
        const val KEY_AUTO_BACKUP = "auto_backup"
        const val KEY_DRIVE_ACCOUNT = "drive_account"
    }
}
