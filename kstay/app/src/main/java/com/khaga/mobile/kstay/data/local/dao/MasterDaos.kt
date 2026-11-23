package com.khaga.mobile.kstay.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.khaga.mobile.kstay.data.local.entity.AppMetaEntity
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HotelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(hotel: HotelEntity)

    @Query("SELECT * FROM hotel WHERE id = 1")
    suspend fun get(): HotelEntity?

    @Query("SELECT * FROM hotel WHERE id = 1")
    fun observe(): Flow<HotelEntity?>

    @Query("SELECT COUNT(*) FROM hotel")
    suspend fun count(): Int
}

@Dao
interface UserDao {
    @Insert
    suspend fun insert(user: UserEntity): Long

    @Update
    suspend fun update(user: UserEntity)

    @Query("SELECT * FROM user WHERE active = 1 ORDER BY role, name")
    fun observeActive(): Flow<List<UserEntity>>

    @Query("SELECT * FROM user WHERE active = 1")
    suspend fun allActive(): List<UserEntity>

    @Query("SELECT * FROM user WHERE id = :id")
    suspend fun byId(id: Long): UserEntity?

    @Query("SELECT * FROM user WHERE role = 'OWNER' LIMIT 1")
    suspend fun owner(): UserEntity?

    @Query("UPDATE user SET active = 0 WHERE id = :id AND role <> 'OWNER'")
    suspend fun deactivate(id: Long)
}

@Dao
interface RoomDao {
    @Insert
    suspend fun insert(room: RoomEntity): Long

    @Insert
    suspend fun insertAll(rooms: List<RoomEntity>)

    @Update
    suspend fun update(room: RoomEntity)

    @Query("DELETE FROM room WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM room ORDER BY sort_order, room_no")
    fun observeAll(): Flow<List<RoomEntity>>

    @Query("SELECT * FROM room WHERE active = 1 ORDER BY sort_order, room_no")
    fun observeActive(): Flow<List<RoomEntity>>

    @Query("SELECT * FROM room WHERE active = 1 ORDER BY sort_order, room_no")
    suspend fun activeRooms(): List<RoomEntity>

    @Query("SELECT * FROM room WHERE id = :id")
    suspend fun byId(id: Long): RoomEntity?

    @Query("SELECT * FROM room WHERE room_no = :roomNo LIMIT 1")
    suspend fun byNumber(roomNo: String): RoomEntity?

    @Query("SELECT COUNT(*) FROM room")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM room WHERE active = 1")
    fun observeActiveCount(): Flow<Int>
}

@Dao
interface BookingSourceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(sources: List<BookingSourceEntity>)

    @Insert
    suspend fun insert(source: BookingSourceEntity): Long

    @Update
    suspend fun update(source: BookingSourceEntity)

    @Query("SELECT * FROM booking_source WHERE active = 1 ORDER BY is_ota, name")
    fun observeActive(): Flow<List<BookingSourceEntity>>

    @Query("SELECT * FROM booking_source ORDER BY is_ota, name")
    fun observeAll(): Flow<List<BookingSourceEntity>>

    @Query("SELECT * FROM booking_source WHERE active = 1 ORDER BY is_ota, name")
    suspend fun activeSources(): List<BookingSourceEntity>

    @Query("SELECT * FROM booking_source WHERE id = :id")
    suspend fun byId(id: Long): BookingSourceEntity?

    @Query("SELECT COUNT(*) FROM booking_source")
    suspend fun count(): Int
}

@Dao
interface GuestDao {
    @Insert
    suspend fun insert(guest: GuestEntity): Long

    @Update
    suspend fun update(guest: GuestEntity)

    @Query("SELECT * FROM guest WHERE mobile = :mobile LIMIT 1")
    suspend fun byMobile(mobile: String): GuestEntity?

    @Query("SELECT * FROM guest WHERE id = :id")
    suspend fun byId(id: Long): GuestEntity?

    @Query("SELECT COUNT(*) FROM booking WHERE guest_id = :guestId AND status = 'CHECKED_OUT'")
    suspend fun earlierStays(guestId: Long): Int

    /** Guests whose ID proof is still on the phone, most recent stay first (FR-11). */
    @Query(
        """
        SELECT g.id AS guestId,
               g.name AS guestName,
               g.id_type AS idType,
               g.id_number AS idNumber,
               g.id_photo_path AS frontPath,
               g.id_photo_back_path AS backPath,
               (SELECT MAX(b.check_in_date) FROM booking b WHERE b.guest_id = g.id) AS lastStayDay
        FROM guest g
        WHERE g.id_photo_path IS NOT NULL OR g.id_photo_back_path IS NOT NULL
        ORDER BY lastStayDay DESC, g.id DESC
        """,
    )
    fun observeIdProofs(): Flow<List<IdProofRow>>

    @Query("UPDATE guest SET id_photo_path = NULL, id_photo_back_path = NULL WHERE id = :guestId")
    suspend fun clearIdPhotos(guestId: Long)
}

@Dao
interface AppMetaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(meta: AppMetaEntity)

    @Query("SELECT value FROM app_meta WHERE key = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM app_meta WHERE key = :key")
    fun observe(key: String): Flow<String?>

    @Query("DELETE FROM app_meta WHERE key = :key")
    suspend fun remove(key: String)
}
