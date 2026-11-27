package com.khaga.mobile.kstay.di

import android.content.Context
import androidx.room.Room
import com.khaga.mobile.kstay.data.local.AppDatabase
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
import com.khaga.mobile.kstay.data.local.migration.ALL
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*ALL)
            // No destructive fallback (NFR-5): the phone holds the only copy.
            .build()

    @Provides fun hotelDao(db: AppDatabase): HotelDao = db.hotelDao()
    @Provides fun userDao(db: AppDatabase): UserDao = db.userDao()
    @Provides fun roomDao(db: AppDatabase): RoomDao = db.roomDao()
    @Provides fun sourceDao(db: AppDatabase): BookingSourceDao = db.bookingSourceDao()
    @Provides fun guestDao(db: AppDatabase): GuestDao = db.guestDao()
    @Provides fun bookingDao(db: AppDatabase): BookingDao = db.bookingDao()
    @Provides fun bookingRoomDao(db: AppDatabase): BookingRoomDao = db.bookingRoomDao()
    @Provides fun chargeDao(db: AppDatabase): ChargeDao = db.chargeDao()
    @Provides fun paymentDao(db: AppDatabase): PaymentDao = db.paymentDao()
    @Provides fun appMetaDao(db: AppDatabase): AppMetaDao = db.appMetaDao()
    @Provides fun billDao(db: AppDatabase): BillDao = db.billDao()
    @Provides fun printLogDao(db: AppDatabase): PrintLogDao = db.printLogDao()
}
