package com.sbhatla.fourkw.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sbhatla.fourkw.domain.PhoneEventType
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

    @Query("SELECT MIN(at) FROM phone_events")
    suspend fun earliest(): Long?

    @Query("SELECT at FROM phone_events WHERE type = :type AND at BETWEEN :from AND :to")
    suspend fun timesBetween(type: PhoneEventType, from: Long, to: Long): List<Long>

    @Insert
    suspend fun insertAll(events: List<PhoneEventEntity>)
}

@Dao
interface AppSessionDao {
    /** Re-reading an overlapping stretch of the usage record yields the same sessions; those are skipped. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(sessions: List<AppSessionEntity>)

    @Query("SELECT * FROM app_sessions WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    fun observeOverlapping(from: Long, to: Long): Flow<List<AppSessionEntity>>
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
    entities = [
        PhoneEventEntity::class,
        LocationSampleEntity::class,
        PlaceEntity::class,
        ActivityEntity::class,
        GapEntity::class,
        AppSessionEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun phoneEvents(): PhoneEventDao
    abstract fun locations(): LocationDao
    abstract fun places(): PlaceDao
    abstract fun activities(): ActivityDao
    abstract fun gaps(): GapDao
    abstract fun appSessions(): AppSessionDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "4kw.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()

        /**
         * Categories gain subcategories. Old categories that became subcategories move under their new
         * parent (commute under work, chores under errands); renamed categories keep their meaning.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (table in listOf("activities", "places")) {
                    db.execSQL("ALTER TABLE $table ADD COLUMN subcategoryId TEXT")
                    db.execSQL("UPDATE $table SET categoryId = 'work', subcategoryId = 'commute' WHERE categoryId = 'commute'")
                    db.execSQL("UPDATE $table SET categoryId = 'errands', subcategoryId = 'chores' WHERE categoryId = 'chores'")
                    db.execSQL("UPDATE $table SET categoryId = 'health' WHERE categoryId = 'exercise'")
                    db.execSQL("UPDATE $table SET categoryId = 'vacation' WHERE categoryId = 'travel'")
                    db.execSQL("UPDATE $table SET categoryId = 'screen' WHERE categoryId = 'phone'")
                }
                db.execSQL("UPDATE places SET subcategoryId = 'gym' WHERE kind = 'GYM'")
                db.execSQL("UPDATE places SET subcategoryId = 'friends' WHERE kind = 'FRIENDS'")
            }
        }

        /** App sessions from Android's usage record. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `app_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`packageName` TEXT NOT NULL, `startAt` INTEGER NOT NULL, `endAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_app_sessions_packageName_startAt` ON `app_sessions` (`packageName`, `startAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_sessions_startAt` ON `app_sessions` (`startAt`)")
            }
        }
    }
}
