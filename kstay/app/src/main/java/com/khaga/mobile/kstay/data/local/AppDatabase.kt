package com.khaga.mobile.kstay.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.khaga.mobile.kstay.data.local.dao.AppMetaDao
import com.khaga.mobile.kstay.data.local.dao.BillDao
import com.khaga.mobile.kstay.data.local.dao.BookingDao
import com.khaga.mobile.kstay.data.local.dao.BookingRoomDao
import com.khaga.mobile.kstay.data.local.dao.BookingSourceDao
import com.khaga.mobile.kstay.data.local.dao.ChargeDao
import com.khaga.mobile.kstay.data.local.dao.GuestDao
import com.khaga.mobile.kstay.data.local.dao.HotelDao
import com.khaga.mobile.kstay.data.local.dao.PaymentDao
import com.khaga.mobile.kstay.data.local.dao.PrintLogDao
import com.khaga.mobile.kstay.data.local.dao.RoomDao
import com.khaga.mobile.kstay.data.local.dao.UserDao
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.data.local.entity.BillEntity
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingRoomEntity
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.ChargeEntity
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.PrintLogEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.UserEntity

@Database(
    entities = [
        HotelEntity::class,
        UserEntity::class,
        RoomEntity::class,
        BookingSourceEntity::class,
        GuestEntity::class,
        BookingEntity::class,
        BookingRoomEntity::class,
        ChargeEntity::class,
        PaymentEntity::class,
        AppMetaEntity::class,
        BillEntity::class,
        PrintLogEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun hotelDao(): HotelDao
    abstract fun userDao(): UserDao
    abstract fun roomDao(): RoomDao
    abstract fun bookingSourceDao(): BookingSourceDao
    abstract fun guestDao(): GuestDao
    abstract fun bookingDao(): BookingDao
    abstract fun bookingRoomDao(): BookingRoomDao
    abstract fun chargeDao(): ChargeDao
    abstract fun paymentDao(): PaymentDao
    abstract fun appMetaDao(): AppMetaDao
    abstract fun billDao(): BillDao
    abstract fun printLogDao(): PrintLogDao

    companion object {
        const val VERSION = 3
        const val NAME = "hotel.db"
    }
}
