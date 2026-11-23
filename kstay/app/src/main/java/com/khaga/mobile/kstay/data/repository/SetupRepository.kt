package com.khaga.mobile.kstay.data.repository

import androidx.room.withTransaction
import com.khaga.mobile.kstay.data.local.AppDatabase
import com.khaga.mobile.kstay.data.local.dao.AppMetaDao
import com.khaga.mobile.kstay.data.local.dao.BookingSourceDao
import com.khaga.mobile.kstay.data.local.dao.HotelDao
import com.khaga.mobile.kstay.data.local.dao.RoomDao
import com.khaga.mobile.kstay.data.local.dao.UserDao
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.RoomType
import com.khaga.mobile.kstay.data.local.entity.UserEntity
import com.khaga.mobile.kstay.data.local.entity.UserRole
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.PinHasher
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** First-run setup (FR-1, FR-2) and the master data behind Settings (FR-14). */
@Singleton
class SetupRepository @Inject constructor(
    private val database: AppDatabase,
    private val hotelDao: HotelDao,
    private val userDao: UserDao,
    private val roomDao: RoomDao,
    private val sourceDao: BookingSourceDao,
    private val appMetaDao: AppMetaDao,
) {

    suspend fun isSetupDone(): Boolean = hotelDao.count() > 0 && roomDao.count() > 0

    fun observeHotel(): Flow<HotelEntity?> = hotelDao.observe()

    suspend fun hotel(): HotelEntity? = hotelDao.get()

    suspend fun saveHotel(hotel: HotelEntity) = hotelDao.upsert(hotel)

    suspend fun owner(): UserEntity? = userDao.owner()

    fun observeUsers(): Flow<List<UserEntity>> = userDao.observeActive()

    suspend fun createOwner(name: String, mobile: String, pin: String): Long {
        val salt = PinHasher.newSalt()
        return userDao.insert(
            UserEntity(
                name = name,
                mobile = mobile,
                pinHash = PinHasher.hash(pin, salt),
                pinSalt = salt,
                role = UserRole.OWNER,
            ),
        )
    }

    suspend fun addStaff(name: String, mobile: String, pin: String): Long {
        val salt = PinHasher.newSalt()
        return userDao.insert(
            UserEntity(
                name = name,
                mobile = mobile,
                pinHash = PinHasher.hash(pin, salt),
                pinSalt = salt,
                role = UserRole.STAFF,
            ),
        )
    }

    suspend fun changePin(userId: Long, newPin: String) {
        val user = userDao.byId(userId) ?: return
        val salt = PinHasher.newSalt()
        userDao.update(user.copy(pinSalt = salt, pinHash = PinHasher.hash(newPin, salt)))
    }

    suspend fun deactivateUser(id: Long) = userDao.deactivate(id)

    /* ---------------- rooms (FR-2) ---------------- */

    fun observeRooms(): Flow<List<RoomEntity>> = roomDao.observeAll()

    fun observeRoomCount(): Flow<Int> = roomDao.observeActiveCount()

    suspend fun roomCount(): Int = roomDao.count()

    suspend fun roomSpaceLeft(): Int = (RoomEntity.MAX_ROOMS - roomDao.count()).coerceAtLeast(0)

    /**
     * Bulk add, e.g. 101–110 Standard at ₹1,500. Numbers that already exist and
     * anything past the 20-room cap are skipped; the count actually added is returned.
     */
    suspend fun addRoomRange(
        fromNo: Int,
        toNo: Int,
        type: RoomType,
        baseRate: Long,
        maxGuests: Int,
    ): Int = database.withTransaction {
        val existing = roomDao.activeRooms().map { it.roomNo }.toSet()
        val space = roomSpaceLeft()
        val start = roomDao.count()
        val toAdd = (fromNo..toNo)
            .map { it.toString() }
            .filter { it !in existing }
            .take(space)
            .mapIndexed { index, no ->
                RoomEntity(
                    roomNo = no,
                    type = type,
                    baseRate = baseRate,
                    maxGuests = maxGuests,
                    sortOrder = start + index,
                )
            }
        roomDao.insertAll(toAdd)
        toAdd.size
    }

    suspend fun addRoom(roomNo: String, type: RoomType, baseRate: Long, maxGuests: Int): Boolean {
        if (roomDao.count() >= RoomEntity.MAX_ROOMS) return false
        if (roomDao.byNumber(roomNo) != null) return false
        roomDao.insert(
            RoomEntity(
                roomNo = roomNo,
                type = type,
                baseRate = baseRate,
                maxGuests = maxGuests,
                sortOrder = roomDao.count(),
            ),
        )
        return true
    }

    suspend fun updateRoom(room: RoomEntity) = roomDao.update(room)

    suspend fun deleteRoom(id: Long) = roomDao.delete(id)

    /* ---------------- sources (FR-12) ---------------- */

    fun observeSources(): Flow<List<BookingSourceEntity>> = sourceDao.observeAll()

    fun observeActiveSources(): Flow<List<BookingSourceEntity>> = sourceDao.observeActive()

    suspend fun activeSources(): List<BookingSourceEntity> = sourceDao.activeSources()

    suspend fun sourceById(id: Long): BookingSourceEntity? = sourceDao.byId(id)

    suspend fun updateSource(source: BookingSourceEntity) = sourceDao.update(source)

    suspend fun addSource(name: String, commissionPct: Double, isOta: Boolean) =
        sourceDao.insert(BookingSourceEntity(name = name, commissionPct = commissionPct, isOta = isOta))

    /** Seeded once, on first run. */
    suspend fun seedSourcesIfEmpty() {
        if (sourceDao.count() > 0) return
        sourceDao.insertAll(
            listOf(
                BookingSourceEntity(name = "Direct", commissionPct = 0.0, isOta = false),
                BookingSourceEntity(name = "MakeMyTrip", commissionPct = 18.0, isOta = true),
                BookingSourceEntity(name = "Goibibo", commissionPct = 16.0, isOta = true),
                BookingSourceEntity(name = "Agoda", commissionPct = 15.0, isOta = true),
                BookingSourceEntity(name = "Booking.com", commissionPct = 15.0, isOta = true),
                BookingSourceEntity(name = "Airbnb", commissionPct = 14.0, isOta = true),
            ),
        )
    }

    suspend fun markSetupDone() {
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_SETUP_DONE, "true"))
        appMetaDao.put(AppMetaEntity(AppMetaEntity.KEY_SCHEMA_VERSION, AppDatabase.VERSION.toString()))
    }

    fun newHotel(
        name: String,
        address: String,
        phone: String,
        gstin: String?,
        checkInTime: String,
        checkOutTime: String,
    ) = HotelEntity(
        name = name,
        address = address,
        phone = phone,
        gstin = gstin?.takeIf { it.isNotBlank() },
        checkInTime = checkInTime,
        checkOutTime = checkOutTime,
        createdAt = Dates.now(),
    )
}
