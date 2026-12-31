package com.sbhatla.fourkw.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sbhatla.fourkw.domain.Builtin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Builds a version 1 database from the exported schema and checks what the upgrade makes of it. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun oldCategoriesMoveToTheirNewHomes() {
        helper.createDatabase(DB, 1).use { db ->
            listOf("work", "exercise", "travel", "chores", "commute", "hobby").forEachIndexed { i, category ->
                db.execSQL(
                    "INSERT INTO activities (categoryId, startAt, endAt, note, gapId, createdAt) VALUES (?, ?, ?, NULL, NULL, 0)",
                    arrayOf<Any>(category, i * 1000L, i * 1000L + 500),
                )
            }
            db.execSQL("INSERT INTO places (name, lat, lon, radiusM, kind, categoryId) VALUES ('Home', 0, 0, 150, 'HOME', 'other')")
            db.execSQL("INSERT INTO places (name, lat, lon, radiusM, kind, categoryId) VALUES ('Gym', 0, 0, 100, 'GYM', 'exercise')")
            db.execSQL("INSERT INTO places (name, lat, lon, radiusM, kind, categoryId) VALUES ('Mall', 0, 0, 100, 'OTHER', 'chores')")
        }

        val db = helper.runMigrationsAndValidate(DB, 2, true, AppDatabase.MIGRATION_1_2)

        fun rows(sql: String) = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
        }
        assertEquals(
            listOf(
                "work" to null,
                "health" to null,
                "vacation" to null,
                "errands" to "chores",
                "work" to "commute",
                "hobby" to null,
            ),
            rows("SELECT categoryId, subcategoryId FROM activities ORDER BY startAt"),
        )
        assertEquals(
            listOf("other" to null, "health" to "gym", "errands" to "chores"),
            rows("SELECT categoryId, subcategoryId FROM places ORDER BY id"),
        )
        db.close()
    }

    @Test
    fun appSessionsTableIsAddedAndUsable() {
        helper.createDatabase(DB, 2).close()
        val db = helper.runMigrationsAndValidate(DB, 3, true, AppDatabase.MIGRATION_2_3)
        db.execSQL("INSERT INTO app_sessions (packageName, startAt, endAt) VALUES ('com.google.android.youtube', 1, 2)")
        db.execSQL("INSERT OR IGNORE INTO app_sessions (packageName, startAt, endAt) VALUES ('com.google.android.youtube', 1, 2)")
        db.query("SELECT COUNT(*) FROM app_sessions").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun catalogAndWakeTablesAreAddedAndSeededOnOpen() {
        helper.createDatabase(DB, 3).close()
        helper.runMigrationsAndValidate(DB, 4, true, AppDatabase.MIGRATION_3_4).close()
        val db = androidx.room.Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
            DB,
        ).addMigrations(AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10)
            .addCallback(AppDatabase.SeedBuiltins).build()
        kotlinx.coroutines.runBlocking {
            assertEquals(Builtin.CATEGORIES.map { it.id }.toSet(), db.catalog().categories().map { it.id }.toSet())
            assertEquals(Builtin.SUBCATEGORIES.size, db.catalog().subcategories().size)
        }
        db.close()
    }

    @Test
    fun entriesKeepEverythingAndBecomeTheOwnersOwn() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL(
                "INSERT INTO activities (categoryId, subcategoryId, startAt, endAt, note, gapId, createdAt) VALUES ('health', 'gym', 1000, 2000, 'legs', 7, 5)",
            )
        }
        val db = helper.runMigrationsAndValidate(DB, 5, true, AppDatabase.MIGRATION_4_5)
        db.query("SELECT categoryId, subcategoryId, startAt, endAt, note, gapId, createdAt, source, label FROM activities").use { c ->
            c.moveToFirst()
            assertEquals("health", c.getString(0))
            assertEquals("gym", c.getString(1))
            assertEquals(1000L, c.getLong(2))
            assertEquals(2000L, c.getLong(3))
            assertEquals("legs", c.getString(4))
            assertEquals(7L, c.getLong(5))
            assertEquals(5L, c.getLong(6))
            assertEquals("MANUAL", c.getString(7))
            assertEquals(true, c.isNull(8))
        }
        // "Nothing known here" entries have no category.
        db.execSQL("INSERT INTO activities (categoryId, startAt, endAt, createdAt) VALUES (NULL, 3000, 4000, 6)")
        db.execSQL("INSERT INTO stored_days (date, firstUnlockAt, storedAt) VALUES ('2026-12-20', NULL, 1)")
        db.close()
    }

    @Test
    fun vacationsTableIsAddedAndUsable() {
        helper.createDatabase(DB, 5).close()
        val db = helper.runMigrationsAndValidate(DB, 6, true, AppDatabase.MIGRATION_5_6)
        db.execSQL("INSERT INTO vacations (startAt, endAt, askedHomeAt) VALUES (1000, NULL, NULL)")
        db.query("SELECT startAt, endAt FROM vacations").use { c ->
            c.moveToFirst()
            assertEquals(1000L, c.getLong(0))
            assertEquals(true, c.isNull(1))
        }
        db.close()
    }

    @Test
    fun deviceTablesAreAddedAndKeepOneRowPerEvent() {
        helper.createDatabase(DB, 6).use { db ->
            db.execSQL("INSERT INTO vacations (startAt, endAt, askedHomeAt) VALUES (1000, 2000, NULL)")
        }
        val db = helper.runMigrationsAndValidate(DB, 7, true, AppDatabase.MIGRATION_6_7)
        db.execSQL(
            "INSERT INTO devices (name, icon, baseUrl, awDeviceId, hostname, awVersion, position, addedAt) " +
                "VALUES ('Laptop', 'WINDOWS', 'http://192.168.0.106:5600', 'b703', 'LAPTOP', 'v0.14.4', 0, 1)",
        )
        db.execSQL("INSERT INTO device_buckets (deviceId, bucketId, kind, cursor) VALUES (1, 'aw-watcher-afk_LAPTOP', 'AFK', NULL)")
        db.execSQL("INSERT INTO device_events (deviceId, bucketId, eventId, kind, startAt, endAt, away) VALUES (1, 'aw-watcher-afk_LAPTOP', 9, 'AFK', 0, 60, 0)")
        db.execSQL("INSERT OR IGNORE INTO device_events (deviceId, bucketId, eventId, kind, startAt, endAt, away) VALUES (1, 'aw-watcher-afk_LAPTOP', 9, 'AFK', 0, 90, 0)")
        db.query("SELECT COUNT(*), MAX(endAt) FROM device_events").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
            assertEquals(60L, c.getLong(1))
        }
        db.query("SELECT COUNT(*) FROM vacations").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun windowEventsGainTitlesAndWindowBucketsAreReadAgain() {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL("INSERT INTO device_buckets (deviceId, bucketId, kind, cursor) VALUES (1, 'w', 'WINDOW', 500), (1, 'a', 'AFK', 500)")
            db.execSQL("INSERT INTO device_events (deviceId, bucketId, eventId, kind, startAt, endAt, app) VALUES (1, 'w', 3, 'WINDOW', 0, 60, 'brave.exe')")
        }
        val db = helper.runMigrationsAndValidate(DB, 8, true, AppDatabase.MIGRATION_7_8)
        db.query("SELECT bucketId, cursor FROM device_buckets ORDER BY bucketId").use { c ->
            c.moveToFirst()
            assertEquals("a", c.getString(0))
            assertEquals(500L, c.getLong(1))
            c.moveToNext()
            assertEquals("w", c.getString(0))
            assertEquals(true, c.isNull(1))
        }
        db.query("SELECT app, title FROM device_events").use { c ->
            c.moveToFirst()
            assertEquals("brave.exe", c.getString(0))
            assertEquals(true, c.isNull(1))
        }
        db.close()
    }

    @Test
    fun devicesKeepTheirFailureAndGainProblemAndPhoneAddress() {
        helper.createDatabase(DB, 8).use { db ->
            db.execSQL(
                "INSERT INTO devices (name, icon, baseUrl, awDeviceId, hostname, awVersion, position, addedAt, lastSyncAt, lastError) " +
                    "VALUES ('Laptop', 'WINDOWS', 'http://192.168.0.106:5601', 'b703', 'LAPTOP', 'v0.14.4', 0, 1, 500, 'No answer')",
            )
        }
        val db = helper.runMigrationsAndValidate(DB, 9, true, AppDatabase.MIGRATION_8_9)
        db.query("SELECT lastSyncAt, lastError, problem, readFromIp FROM devices").use { c ->
            c.moveToFirst()
            assertEquals(500L, c.getLong(0))
            assertEquals("No answer", c.getString(1))
            assertEquals(true, c.isNull(2))
            assertEquals(true, c.isNull(3))
        }
        db.execSQL("UPDATE devices SET problem = 'NO_ANSWER', readFromIp = '192.168.0.103'")
        db.query("SELECT problem, readFromIp FROM devices").use { c ->
            c.moveToFirst()
            assertEquals("NO_ANSWER", c.getString(0))
            assertEquals("192.168.0.103", c.getString(1))
        }
        db.close()
    }

    @Test
    fun devicesLoseThePhoneAddressAndKeepEverythingElse() {
        helper.createDatabase(DB, 9).use { db ->
            db.execSQL(
                "INSERT INTO devices (name, icon, baseUrl, awDeviceId, hostname, awVersion, position, addedAt, lastSyncAt, lastError, problem, readFromIp) " +
                    "VALUES ('Laptop', 'WINDOWS', 'http://192.168.0.6:5601', 'b703', 'LAPTOP', 'v0.14.4', 0, 1, 500, 'No answer', 'NO_ANSWER', '192.168.0.9')",
            )
        }
        val db = helper.runMigrationsAndValidate(DB, 10, true, AppDatabase.MIGRATION_9_10)
        db.query("SELECT id, name, baseUrl, awDeviceId, lastSyncAt, lastError, problem FROM devices").use { c ->
            c.moveToFirst()
            assertEquals(1L, c.getLong(0))
            assertEquals("Laptop", c.getString(1))
            assertEquals("http://192.168.0.6:5601", c.getString(2))
            assertEquals("b703", c.getString(3))
            assertEquals(500L, c.getLong(4))
            assertEquals("No answer", c.getString(5))
            assertEquals("NO_ANSWER", c.getString(6))
        }
        // The same ActivityWatch can still be added only once.
        val duplicate = runCatching {
            db.execSQL(
                "INSERT INTO devices (name, icon, baseUrl, awDeviceId, hostname, awVersion, position, addedAt) " +
                    "VALUES ('Again', 'WINDOWS', 'http://100.101.102.103:5601', 'b703', 'LAPTOP', 'v0.14.4', 1, 2)",
            )
        }
        assertEquals(true, duplicate.isFailure)
        db.close()
    }

    @Test
    fun devicesWithAProblemNameNoLongerUsedStillOpen() {
        helper.createDatabase(DB, 9).use { db ->
            db.execSQL(
                "INSERT INTO devices (name, icon, baseUrl, awDeviceId, hostname, awVersion, position, addedAt, lastSyncAt, lastError, problem, readFromIp) " +
                    "VALUES ('Laptop', 'WINDOWS', 'http://192.168.0.6:5601', 'b703', 'LAPTOP', 'v0.14.4', 0, 1, 500, 'Not on this Wi-Fi', 'OFF_WIFI', NULL)",
            )
        }
        val db = androidx.room.Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
            DB,
        ).addMigrations(AppDatabase.MIGRATION_9_10).build()
        val device = kotlinx.coroutines.runBlocking { db.devices().all() }.single()
        assertEquals("Not on this Wi-Fi", device.lastError)
        assertEquals(null, device.problem)
        db.close()
    }

    private companion object {
        const val DB = "migration-test"
    }
}
