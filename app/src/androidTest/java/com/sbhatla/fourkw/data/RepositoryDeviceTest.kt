package com.sbhatla.fourkw.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.Shades
import com.sbhatla.fourkw.domain.Fix
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.PhoneEventType
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.domain.UsageKind
import com.sbhatla.fourkw.domain.UsageSignal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Runs the real Room schema, queries and transactions on the device with an in-memory database
 * and a separate settings file, so the installed app's data is never touched.
 */
@RunWith(AndroidJUnit4::class)
class RepositoryDeviceTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: Repository

    private val zone = ZoneId.systemDefault()
    private val date = LocalDate.of(2026, 11, 10)

    private fun at(hour: Int, minute: Int = 0, dayOffset: Long = 0): Long =
        date.plusDays(dayOffset).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val home = KnownPlace(0, "Home", 12.9716, 77.5946, 150, PlaceKind.HOME, Cat.OTHER)
    private val gym = KnownPlace(0, "Gym", 12.9816, 77.5946, 100, PlaceKind.GYM, Cat.HEALTH, Sub.GYM)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteSharedPreferences(PREFS)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).addCallback(AppDatabase.SeedBuiltins).build()
        repository = Repository(db, Settings(context, PREFS))
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteSharedPreferences(PREFS)
    }

    private suspend fun idle(from: Long, unlockAt: Long): List<Interval> {
        repository.recordPhoneEvent(PhoneEventType.SCREEN_OFF, from)
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, unlockAt)
        return repository.detectGapsOnUnlock(unlockAt)
    }

    @Test
    fun afternoonIdleIsAskedAboutExactlyOnce() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        val gaps = idle(at(14), at(16))
        assertEquals(listOf(Interval(at(14), at(16))), gaps)
        assertEquals(1, repository.pendingGapCount())
        // A second evaluation of the same unlock must not ask again.
        assertTrue(repository.detectGapsOnUnlock(at(16)).isEmpty())
        assertEquals(1, repository.pendingGapCount())
    }

    @Test
    fun lockScreenPeeksStillCountAsIdle() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        repository.recordPhoneEvent(PhoneEventType.SCREEN_OFF, at(14))
        repository.recordPhoneEvent(PhoneEventType.SCREEN_ON, at(14, 40))
        repository.recordPhoneEvent(PhoneEventType.SCREEN_OFF, at(14, 41))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(15, 10))
        assertEquals(listOf(Interval(at(14), at(15, 10))), repository.detectGapsOnUnlock(at(15, 10)))
    }

    @Test
    fun overnightIdleIsSleepAndNeverAsked() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(22))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(22, 1))
        assertTrue(idle(at(23, 15), at(7, 30, dayOffset = 1)).isEmpty())
        assertEquals(0, repository.pendingGapCount())
    }

    @Test
    fun shortIdleIsNotAsked() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        assertTrue(idle(at(14), at(14, 25)).isEmpty())
    }

    @Test
    fun gymVisitIsItsOwnSlotAndOnlyTheLongRemainderIsAsked() = runBlocking {
        repository.addPlace(home)
        repository.addPlace(gym)
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(16))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(16, 1))
        repository.recordFixes(
            listOf(
                Fix(at(16, 50), home.lat, home.lon, 20f),
                Fix(at(17, 0), gym.lat, gym.lon, 20f),
                Fix(at(17, 30), gym.lat, gym.lon, 20f),
                Fix(at(18, 0), gym.lat, gym.lon, 20f),
                Fix(at(18, 20), home.lat, home.lon, 20f),
            ),
        )
        // Idle 16:55–19:30: gym covers 17:00–18:20; 16:55–17:00 is too short, 18:20–19:30 is asked.
        assertEquals(listOf(Interval(at(18, 20), at(19, 30))), idle(at(16, 55), at(19, 30)))

        val day = repository.observeDay(date).first()
        val gymBlock = day.life.single { it.category == Cat.HEALTH }
        assertEquals(Sub.GYM, gymBlock.subcategory)
        assertEquals("Gym", gymBlock.label)
        assertEquals(Interval(at(17), at(18, 20)), gymBlock.interval)
    }

    @Test
    fun fillingAGapRecordsItAndDeletingTheEntryReopensIt() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        idle(at(14), at(16))
        val gap = repository.observePendingGaps().first().single()

        repository.fillGap(gap.id, Cat.ERRANDS, Sub.GROCERIES, "big shop")
        assertEquals(0, repository.pendingGapCount())
        val filled = repository.observeDay(date).first().life.single { it.category == Cat.ERRANDS }
        assertEquals(Interval(at(14), at(16)), filled.interval)
        assertEquals(Sub.GROCERIES, filled.subcategory)
        assertEquals("big shop", filled.label)

        repository.deleteActivity(filled.activityId!!)
        assertEquals(listOf(gap.id), repository.observePendingGaps().first().map { it.id })
    }

    @Test
    fun calendarShowsTheDayComposition() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        idle(at(14), at(16))
        repository.fillGap(repository.observePendingGaps().first().single().id, Cat.HOBBY, null, null)

        val summary = repository.observeCalendar().first().days.getValue(date)
        assertEquals(2 * 60 * 60_000L, summary.segments.single { it.first == Cat.HOBBY }.second)
        assertEquals(summary.dayMs, summary.segments.sumOf { it.second } + summary.unknownMs + summary.notCollectedMs)
    }

    @Test
    fun anUnnotedEntryIsNamedBySubcategoryAndCountsTowardItsCategory() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        idle(at(14), at(16))
        repository.fillGap(repository.observePendingGaps().first().single().id, Cat.SOCIAL, Sub.FRIENDS, null)

        val day = repository.observeDay(date).first()
        val entry = day.life.single { it.category == Cat.SOCIAL }
        assertEquals("Friends", entry.label)
        assertEquals(Sub.FRIENDS.argb, entry.argb)
        assertEquals(2 * 60 * 60_000L, day.totals.single { it.first == Cat.SOCIAL }.second)
    }

    @Test
    fun theUsageRecordAddsMissedUnlocksOnceAndFilesYouTubeTime() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13) + 2_000) // the broadcast caught this one, 2 s late
        repository.recordPhoneEvent(PhoneEventType.SCREEN_OFF, at(13, 30))
        repository.recordPhoneEvent(PhoneEventType.SCREEN_OFF, at(15))
        val youtube = "com.google.android.youtube"
        val usage = listOf(
            UsageSignal(at(13), UsageKind.UNLOCK),
            UsageSignal(at(14), UsageKind.UNLOCK), // missed by the broadcast
            UsageSignal(at(14, 10), UsageKind.FOREGROUND, youtube),
            UsageSignal(at(14, 50), UsageKind.BACKGROUND, youtube),
            UsageSignal(at(14, 55), UsageKind.FOREGROUND, "com.instagram.android"),
        )

        val next = repository.ingestUsage(usage, from = at(13), to = at(14, 58))
        assertEquals("Instagram is still in front, so the next read starts there", at(14, 55), next)
        // Reading the same stretch again changes nothing.
        repository.ingestUsage(usage, from = at(13), to = at(14, 58))

        val day = repository.observeDay(date).first()
        assertEquals(listOf(Interval(at(13) + 2_000, at(13, 30)), Interval(at(14), at(15))), day.phoneSessions)
        val app = day.life.single { it.subcategory == Sub.YOUTUBE }
        assertEquals(Interval(at(14, 10), at(14, 50)), app.interval)
        assertEquals("YouTube", app.label)
        assertEquals(90 * 60_000L - 2_000, day.totals.single { it.first == Cat.SCREEN }.second)
    }

    @Test
    fun addedAndRecolouredCategoriesAreUsedForNewEntries() = runBlocking {
        repository.addCategory("Reading", 0xFF55AA66)
        val reading = repository.observeCatalog().first().categories.last()
        assertEquals("Reading", reading.label)
        repository.addSubcategory(reading, "Novels", null)
        repository.addSubcategory(Cat.HEALTH, "Yoga", 0xFF123456)
        repository.updateCategory(Cat.SOCIAL, "People", 0xFFFF7733)

        val catalog = repository.observeCatalog().first()
        val novels = catalog.subcategoriesOf(reading).single()
        assertEquals(Shades.of(0xFF55AA66, 0), novels.argb)
        assertEquals(0xFF123456, catalog.subcategoriesOf(Cat.HEALTH).last().argb)
        assertEquals("People", catalog.category(Builtin.SOCIAL).label)
        assertEquals(0xFFFF7733, catalog.category(Builtin.SOCIAL).argb)

        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(13))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(13, 1))
        idle(at(14), at(16))
        repository.fillGap(repository.observePendingGaps().first().single().id, reading, novels, null)
        val entry = repository.observeDay(date).first().life.single { it.category == reading }
        assertEquals("Novels", entry.label)
        assertEquals(novels.argb, entry.argb)
    }

    @Test
    fun builtinsComeBackOnOpenWithoutUndoingEdits() = runBlocking<Unit> {
        // A file-backed database opened twice, as the app does across launches.
        context.deleteDatabase(SEED_DB)
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, SEED_DB).addCallback(AppDatabase.SeedBuiltins).build()
        open().apply {
            catalog().updateCategory(Builtin.HEALTH, "Body", 0xFF00AA55)
            close()
        }
        val reopened = open()
        val categories = reopened.catalog().categories().associateBy { it.id }
        assertEquals(Builtin.CATEGORIES.size, categories.size)
        assertEquals("Body", categories.getValue(Builtin.HEALTH).label)
        assertEquals(Builtin.SUBCATEGORIES.size, reopened.catalog().subcategories().size)
        reopened.close()
        context.deleteDatabase(SEED_DB)
    }

    @Test
    fun aCorrectedWakeTimeStartsTheDayAndCanBeUndone() = runBlocking {
        repository.recordPhoneEvent(PhoneEventType.TRACKING_STARTED, at(10))
        repository.recordPhoneEvent(PhoneEventType.UNLOCK, at(10, 30))
        repository.recordPhoneEvent(PhoneEventType.SCREEN_OFF, at(11))
        assertEquals(at(10, 30), repository.observeDay(date).first().waking.start)

        repository.setWake(date, at(9))
        val corrected = repository.observeDay(date).first()
        assertEquals(at(10), corrected.waking.start) // nothing before tracking began can be shown
        assertTrue(corrected.wakeEdited)

        repository.setWake(date, at(10, 15))
        assertEquals(at(10, 15), repository.observeDay(date).first().waking.start)
        repository.setWake(date, null)
        assertEquals(at(10, 30), repository.observeDay(date).first().waking.start)
    }

    private companion object {
        const val PREFS = "settings-device-test"
        const val SEED_DB = "seed-device-test.db"
    }
}
