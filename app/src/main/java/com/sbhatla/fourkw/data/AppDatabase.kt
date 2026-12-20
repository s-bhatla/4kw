package com.sbhatla.fourkw.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface PhoneEventDao {
    @Insert
    suspend fun insert(event: PhoneEventEntity): Long

    @Query("SELECT * FROM phone_events WHERE at BETWEEN :from AND :to ORDER BY at, id")
    suspend fun between(from: Long, to: Long): List<PhoneEventEntity>

    @Query("SELECT * FROM phone_events WHERE at BETWEEN :from AND :to ORDER BY at, id")
    fun observeBetween(from: Long, to: Long): Flow<List<PhoneEventEntity>>

    /** When observation began; anything earlier is "not collected", not unknown. */
    @Query("SELECT MIN(at) FROM phone_events")
    fun observeEarliest(): Flow<Long?>
}

@Dao
interface LocationDao {
    @Insert
    suspend fun insertAll(samples: List<LocationSampleEntity>)

    @Query("SELECT * FROM location_samples WHERE at BETWEEN :from AND :to ORDER BY at")
    suspend fun between(from: Long, to: Long): List<LocationSampleEntity>

    @Query("SELECT * FROM location_samples WHERE at BETWEEN :from AND :to ORDER BY at")
    fun observeBetween(from: Long, to: Long): Flow<List<LocationSampleEntity>>
}

@Dao
interface PlaceDao {
    @Insert
    suspend fun insert(place: PlaceEntity): Long

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM places ORDER BY name")
    suspend fun all(): List<PlaceEntity>

    @Query("SELECT * FROM places ORDER BY name")
    fun observeAll(): Flow<List<PlaceEntity>>
}

@Dao
interface ActivityDao {
    @Insert
    suspend fun insert(activity: ActivityEntity): Long

    @Query("SELECT * FROM activities WHERE id = :id")
    suspend fun get(id: Long): ActivityEntity?

    @Query("DELETE FROM activities WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM activities WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    suspend fun overlapping(from: Long, to: Long): List<ActivityEntity>

    @Query("SELECT * FROM activities WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    fun observeOverlapping(from: Long, to: Long): Flow<List<ActivityEntity>>
}

@Dao
interface GapDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(gaps: List<GapEntity>): List<Long>

    @Query("SELECT * FROM gaps WHERE startAt < :to AND endAt > :from")
    suspend fun overlapping(from: Long, to: Long): List<GapEntity>

    @Query("SELECT * FROM gaps WHERE status = 'PENDING' AND startAt < :to AND endAt > :from ORDER BY startAt")
    fun observePendingOverlapping(from: Long, to: Long): Flow<List<GapEntity>>

    @Query("SELECT * FROM gaps WHERE status = 'PENDING' ORDER BY startAt DESC")
    fun observePending(): Flow<List<GapEntity>>

    @Query("SELECT COUNT(*) FROM gaps WHERE status = 'PENDING'")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM gaps WHERE id = :id")
    suspend fun get(id: Long): GapEntity?

    @Query("UPDATE gaps SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: GapStatus)
}

@Database(
    entities = [PhoneEventEntity::class, LocationSampleEntity::class, PlaceEntity::class, ActivityEntity::class, GapEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun phoneEvents(): PhoneEventDao
    abstract fun locations(): LocationDao
    abstract fun places(): PlaceDao
    abstract fun activities(): ActivityDao
    abstract fun gaps(): GapDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "4kw.db").build()
    }
}
