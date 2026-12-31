package com.sbhatla.fourkw.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.PhoneEventType
import com.sbhatla.fourkw.domain.SyncProblem
import kotlinx.coroutines.flow.Flow

/** A problem stored under a name this version doesn't know (one an older build used) reads as no known problem; its message is kept. */
class ProblemConverter {
    @TypeConverter
    fun toProblem(name: String?): SyncProblem? = name?.let { n -> SyncProblem.entries.firstOrNull { it.name == n } }

    @TypeConverter
    fun fromProblem(problem: SyncProblem?): String? = problem?.name
}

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

    @Query("SELECT * FROM app_sessions WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    suspend fun overlapping(from: Long, to: Long): List<AppSessionEntity>
}

@Dao
interface StoredDayDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(day: StoredDayEntity)

    /** The latest stored day; ISO dates sort by date. */
    @Query("SELECT MAX(date) FROM stored_days")
    suspend fun latest(): String?

    @Query("SELECT * FROM stored_days WHERE date = :date")
    suspend fun get(date: String): StoredDayEntity?

    @Query("SELECT * FROM stored_days WHERE date = :date")
    fun observe(date: String): Flow<StoredDayEntity?>

    @Query("SELECT * FROM stored_days")
    fun observeAll(): Flow<List<StoredDayEntity>>

    @Query("SELECT * FROM stored_days WHERE date BETWEEN :from AND :to")
    fun observeBetween(from: String, to: String): Flow<List<StoredDayEntity>>
}

@Dao
interface CatalogDao {
    @Query("SELECT * FROM categories")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM subcategories")
    fun observeSubcategories(): Flow<List<SubcategoryEntity>>

    @Query("SELECT * FROM categories")
    suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM subcategories")
    suspend fun subcategories(): List<SubcategoryEntity>

    @Insert
    suspend fun insert(category: CategoryEntity)

    @Insert
    suspend fun insert(subcategory: SubcategoryEntity)

    @Query("UPDATE categories SET label = :label, argb = :argb WHERE id = :id")
    suspend fun updateCategory(id: String, label: String, argb: Long)

    @Query("UPDATE subcategories SET label = :label, argb = :argb WHERE id = :id")
    suspend fun updateSubcategory(id: String, label: String, argb: Long?)
}

@Dao
interface WakeTimeDao {
    @Query("SELECT * FROM wake_times WHERE date = :date")
    fun observe(date: String): Flow<WakeTimeEntity?>

    @Query("SELECT * FROM wake_times")
    fun observeAll(): Flow<List<WakeTimeEntity>>

    @Query("SELECT * FROM wake_times WHERE date BETWEEN :from AND :to")
    fun observeBetween(from: String, to: String): Flow<List<WakeTimeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun set(wake: WakeTimeEntity)

    @Query("DELETE FROM wake_times WHERE date = :date")
    suspend fun clear(date: String)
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

    @Insert
    suspend fun insertAll(activities: List<ActivityEntity>)

    @Query("SELECT * FROM activities WHERE id = :id")
    suspend fun get(id: Long): ActivityEntity?

    @Query("DELETE FROM activities WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM activities WHERE id IN (:ids)")
    suspend fun deleteAll(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM activities WHERE gapId = :gapId")
    suspend fun countForGap(gapId: Long): Int

    @Query("SELECT * FROM activities WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    suspend fun overlapping(from: Long, to: Long): List<ActivityEntity>

    @Query("SELECT * FROM activities WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    fun observeOverlapping(from: Long, to: Long): Flow<List<ActivityEntity>>

    /**
     * A cheap change signal for a span of the stored timeline: entries are only ever inserted (with a new,
     * never reused id) or deleted, so any change in the span moves the count or the highest id.
     */
    @Query("SELECT COUNT(*) AS count, MAX(id) AS maxId FROM activities WHERE startAt < :to AND endAt > :from")
    fun observeVersion(from: Long, to: Long): Flow<ActivityVersion>
}

data class ActivityVersion(val count: Int, val maxId: Long?)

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

@Dao
interface VacationDao {
    @Query("SELECT * FROM vacations ORDER BY startAt")
    fun observeAll(): Flow<List<VacationEntity>>

    @Query("SELECT * FROM vacations ORDER BY startAt")
    suspend fun all(): List<VacationEntity>

    @Query("SELECT * FROM vacations WHERE endAt IS NULL LIMIT 1")
    suspend fun current(): VacationEntity?

    @Insert
    suspend fun insert(vacation: VacationEntity): Long

    @Query("UPDATE vacations SET endAt = :at WHERE id = :id")
    suspend fun end(id: Long, at: Long)

    @Query("UPDATE vacations SET askedHomeAt = :at WHERE id = :id")
    suspend fun markAskedHome(id: Long, at: Long)
}

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY position, id")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices ORDER BY position, id")
    suspend fun all(): List<DeviceEntity>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun get(id: Long): DeviceEntity?

    @Query("SELECT * FROM devices WHERE awDeviceId = :awDeviceId")
    suspend fun byAwId(awDeviceId: String): DeviceEntity?

    @Insert
    suspend fun insert(device: DeviceEntity): Long

    @Update
    suspend fun update(device: DeviceEntity)

    @Query("UPDATE devices SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE devices SET lastSyncAt = :at, lastError = NULL, problem = NULL WHERE id = :id")
    suspend fun markSynced(id: Long, at: Long)

    @Query("UPDATE devices SET lastError = :error, problem = :problem WHERE id = :id")
    suspend fun markFailed(id: Long, error: String, problem: String?)

    @Query("SELECT * FROM device_buckets WHERE deviceId = :deviceId")
    suspend fun buckets(deviceId: Long): List<DeviceBucketEntity>

    /** Buckets already known keep their cursor. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addBuckets(buckets: List<DeviceBucketEntity>)

    @Query("UPDATE device_buckets SET cursor = :cursor WHERE deviceId = :deviceId AND bucketId = :bucketId")
    suspend fun setCursor(deviceId: Long, bucketId: String, cursor: Long)

    @Query("DELETE FROM device_buckets WHERE deviceId = :deviceId")
    suspend fun deleteBuckets(deviceId: Long)

    @Query("SELECT * FROM device_events WHERE deviceId = :deviceId AND bucketId = :bucketId AND eventId IN (:eventIds)")
    suspend fun events(deviceId: Long, bucketId: String, eventIds: List<Long>): List<DeviceEventEntity>

    /** Rows carrying an existing id replace it; the rest are new. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putEvents(events: List<DeviceEventEntity>)

    @Query("SELECT * FROM device_events WHERE startAt < :to AND endAt > :from ORDER BY startAt")
    fun observeEventsOverlapping(from: Long, to: Long): Flow<List<DeviceEventEntity>>

    @Query("DELETE FROM device_events WHERE deviceId = :deviceId")
    suspend fun deleteEvents(deviceId: Long)
}

@Database(
    entities = [
        PhoneEventEntity::class,
        LocationSampleEntity::class,
        PlaceEntity::class,
        ActivityEntity::class,
        GapEntity::class,
        AppSessionEntity::class,
        CategoryEntity::class,
        SubcategoryEntity::class,
        WakeTimeEntity::class,
        StoredDayEntity::class,
        VacationEntity::class,
        DeviceEntity::class,
        DeviceBucketEntity::class,
        DeviceEventEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
@TypeConverters(ProblemConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun phoneEvents(): PhoneEventDao
    abstract fun locations(): LocationDao
    abstract fun places(): PlaceDao
    abstract fun activities(): ActivityDao
    abstract fun gaps(): GapDao
    abstract fun appSessions(): AppSessionDao
    abstract fun catalog(): CatalogDao
    abstract fun wakeTimes(): WakeTimeDao
    abstract fun storedDays(): StoredDayDao
    abstract fun vacations(): VacationDao
    abstract fun devices(): DeviceDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "4kw.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                .addCallback(SeedBuiltins)
                .build()

        /** Built-in categories the app depends on: added when missing, never overwriting the owner's edits. */
        val SeedBuiltins = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                Builtin.CATEGORIES.forEach {
                    db.execSQL(
                        "INSERT OR IGNORE INTO categories (id, label, argb, position) VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(it.id, it.label, it.argb, it.position),
                    )
                }
                Builtin.SUBCATEGORIES.forEach {
                    db.execSQL(
                        "INSERT OR IGNORE INTO subcategories (id, categoryId, label, argb, position) VALUES (?, ?, ?, NULL, ?)",
                        arrayOf<Any>(it.id, it.categoryId, it.label, it.position),
                    )
                }
            }
        }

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

        /** Editable categories and subcategories (filled by [SeedBuiltins]) and corrected wake-up times. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `label` TEXT NOT NULL, `argb` INTEGER NOT NULL, " +
                        "`position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `subcategories` (`id` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `label` TEXT NOT NULL, " +
                        "`argb` INTEGER, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subcategories_categoryId` ON `subcategories` (`categoryId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `wake_times` (`date` TEXT NOT NULL, `at` INTEGER NOT NULL, PRIMARY KEY(`date`))")
            }
        }

        /**
         * Entries become the stored timeline: they may say "nothing known here" (no category), and carry
         * where they came from and an inferred name. Every existing entry was entered by the owner.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `activities_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryId` TEXT, " +
                        "`subcategoryId` TEXT, `startAt` INTEGER NOT NULL, `endAt` INTEGER NOT NULL, `note` TEXT, `gapId` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, `source` TEXT NOT NULL DEFAULT 'MANUAL', `label` TEXT)",
                )
                db.execSQL(
                    "INSERT INTO `activities_new` (`id`, `categoryId`, `subcategoryId`, `startAt`, `endAt`, `note`, `gapId`, `createdAt`) " +
                        "SELECT `id`, `categoryId`, `subcategoryId`, `startAt`, `endAt`, `note`, `gapId`, `createdAt` FROM `activities`",
                )
                db.execSQL("DROP TABLE `activities`")
                db.execSQL("ALTER TABLE `activities_new` RENAME TO `activities`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_activities_startAt` ON `activities` (`startAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_activities_endAt` ON `activities` (`endAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_activities_gapId` ON `activities` (`gapId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `stored_days` (`date` TEXT NOT NULL, `firstUnlockAt` INTEGER, `storedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`date`))",
                )
            }
        }

        /** Vacation mode, kept as the stretches it was on so turning it off never rewrites the days it covered. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `vacations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startAt` INTEGER NOT NULL, " +
                        "`endAt` INTEGER, `askedHomeAt` INTEGER)",
                )
            }
        }

        /** Computers running ActivityWatch, the buckets read from them, and their events, for the device lanes. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `devices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`icon` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `awDeviceId` TEXT NOT NULL, `hostname` TEXT NOT NULL, " +
                        "`awVersion` TEXT NOT NULL, `position` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `lastSyncAt` INTEGER, `lastError` TEXT)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_devices_awDeviceId` ON `devices` (`awDeviceId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `device_buckets` (`deviceId` INTEGER NOT NULL, `bucketId` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`cursor` INTEGER, PRIMARY KEY(`deviceId`, `bucketId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `device_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deviceId` INTEGER NOT NULL, " +
                        "`bucketId` TEXT NOT NULL, `eventId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `startAt` INTEGER NOT NULL, " +
                        "`endAt` INTEGER NOT NULL, `app` TEXT, `away` INTEGER)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_device_events_deviceId_bucketId_eventId` ON `device_events` (`deviceId`, `bucketId`, `eventId`)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_device_events_startAt` ON `device_events` (`startAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_device_events_endAt` ON `device_events` (`endAt`)")
            }
        }

        /** Browser tab titles; window buckets are read again from the start so events already stored gain theirs. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `device_events` ADD COLUMN `title` TEXT")
                db.execSQL("UPDATE `device_buckets` SET `cursor` = NULL WHERE `kind` = 'WINDOW'")
            }
        }

        /** Devices keep what kind of failure stopped the last read, and the phone address the last good read came from. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `devices` ADD COLUMN `problem` TEXT")
                db.execSQL("ALTER TABLE `devices` ADD COLUMN `readFromIp` TEXT")
            }
        }

        /**
         * Devices are read through Tailscale, where the phone's address no longer matters: `readFromIp` goes.
         * SQLite before Android 13 can't drop a column, so the table is rebuilt with everything else kept.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE `devices_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`icon` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `awDeviceId` TEXT NOT NULL, `hostname` TEXT NOT NULL, " +
                        "`awVersion` TEXT NOT NULL, `position` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `lastSyncAt` INTEGER, " +
                        "`lastError` TEXT, `problem` TEXT)",
                )
                val columns = "`id`, `name`, `icon`, `baseUrl`, `awDeviceId`, `hostname`, `awVersion`, `position`, `addedAt`, `lastSyncAt`, `lastError`, `problem`"
                db.execSQL("INSERT INTO `devices_new` ($columns) SELECT $columns FROM `devices`")
                db.execSQL("DROP TABLE `devices`")
                db.execSQL("ALTER TABLE `devices_new` RENAME TO `devices`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_devices_awDeviceId` ON `devices` (`awDeviceId`)")
            }
        }
    }
}
