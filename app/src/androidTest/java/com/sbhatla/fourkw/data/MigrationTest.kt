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
        ).addMigrations(AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6).addCallback(AppDatabase.SeedBuiltins).build()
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

    private companion object {
        const val DB = "migration-test"
    }
}
