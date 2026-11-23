package com.khaga.mobile.kstay.data.local

import androidx.room.TypeConverter
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.ChargeType
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.local.entity.RoomType
import com.khaga.mobile.kstay.data.local.entity.UserRole

/** Enums are stored as their names so a backup stays readable and stable. */
class Converters {
    @TypeConverter fun userRoleToDb(v: UserRole): String = v.name
    @TypeConverter fun userRoleFromDb(v: String): UserRole = UserRole.valueOf(v)

    @TypeConverter fun roomTypeToDb(v: RoomType): String = v.name
    @TypeConverter fun roomTypeFromDb(v: String): RoomType = RoomType.valueOf(v)

    @TypeConverter fun statusToDb(v: BookingStatus): String = v.name
    @TypeConverter fun statusFromDb(v: String): BookingStatus = BookingStatus.valueOf(v)

    @TypeConverter fun chargeTypeToDb(v: ChargeType): String = v.name
    @TypeConverter fun chargeTypeFromDb(v: String): ChargeType = ChargeType.valueOf(v)

    @TypeConverter fun paymentModeToDb(v: PaymentMode): String = v.name
    @TypeConverter fun paymentModeFromDb(v: String): PaymentMode = PaymentMode.valueOf(v)
}
