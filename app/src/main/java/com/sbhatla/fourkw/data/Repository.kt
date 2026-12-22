package com.sbhatla.fourkw.data

import androidx.room.withTransaction
import com.sbhatla.fourkw.domain.AppSession
import com.sbhatla.fourkw.domain.AppUsage
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Calendar
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.CategoryRow
import com.sbhatla.fourkw.domain.Config
import com.sbhatla.fourkw.domain.DAY
import com.sbhatla.fourkw.domain.DayTimeline
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.Fix
import com.sbhatla.fourkw.domain.GapDetector
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.Layers
import com.sbhatla.fourkw.domain.LocationSlots
import com.sbhatla.fourkw.domain.MINUTE
import com.sbhatla.fourkw.domain.PhoneActivity
import com.sbhatla.fourkw.domain.PhoneEventType
import com.sbhatla.fourkw.domain.PhoneSignal
import com.sbhatla.fourkw.domain.ReportingDay
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.domain.SubcategoryRow
import com.sbhatla.fourkw.domain.UsageKind
import com.sbhatla.fourkw.domain.UsageSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs

class Repository(private val db: AppDatabase, val settings: Settings) {

    fun today(): LocalDate =
        ReportingDay.dateOf(System.currentTimeMillis(), ZoneId.systemDefault(), settings.config.value.dayStartHour)

    suspend fun recordPhoneEvent(type: PhoneEventType, at: Long) {
        db.phoneEvents().insert(PhoneEventEntity(type = type, at = at))
    }

    suspend fun recordFixes(fixes: List<Fix>) {
        db.locations().insertAll(fixes.map { LocationSampleEntity(at = it.at, lat = it.lat, lon = it.lon, accuracyM = it.accuracyM) })
    }

    /**
     * Called right after an unlock is recorded. Finds the idle period that just ended and
     * stores the pieces of it nothing explains. Returns the newly stored gaps.
     */
    suspend fun detectGapsOnUnlock(unlockAt: Long): List<Interval> {
        val config = settings.config.value
        val zone = ZoneId.systemDefault()
        val signals = db.phoneEvents().between(unlockAt - IDLE_LOOKBACK_MS, unlockAt).map { it.toSignal() }
        val idle = PhoneActivity.derive(signals, now = null).idles.lastOrNull { it.end == unlockAt } ?: return emptyList()

        val catalog = catalog()
        val slots = LocationSlots.derive(
            fixes = db.locations().between(idle.start - LocationSlots.MAX_SAMPLE_GAP_MS, idle.end).map { it.toFix() },
            places = db.places().all().map { it.toKnownPlace(catalog) },
            farAwayKm = config.farAwayKm,
            minDwellMinutes = config.placeMinDwellMinutes,
            now = unlockAt,
        )
        val covered = slots.map { it.interval } +
            db.activities().overlapping(idle.start, idle.end).map { Interval(it.startAt, it.endAt) } +
            db.gaps().overlapping(idle.start, idle.end).map { Interval(it.startAt, it.endAt) }

        val gaps = GapDetector.unaccounted(idle, config, zone, covered)
        if (gaps.isEmpty()) return gaps
        val ids = db.gaps().insertAll(gaps.map { GapEntity(startAt = it.start, endAt = it.end, status = GapStatus.PENDING, detectedAt = unlockAt) })
        return gaps.filterIndexed { i, _ -> ids[i] != -1L }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDay(date: LocalDate): Flow<DayView> = settings.config.flatMapLatest { config ->
        val zone = ZoneId.systemDefault()
        val window = ReportingDay.bounds(date, zone, config.dayStartHour)
        val gaps = db.gaps().observePendingOverlapping(window.start, window.end)
        combine(
            observeLayers(config, zone, window.start - DAY, window.end, ticker(MINUTE)),
            gaps,
            db.wakeTimes().observe(date.toString()),
        ) { (layers, coverage, now), pending, wake ->
            DayTimeline.build(
                date = date,
                zone = zone,
                config = config,
                now = now,
                coverageStart = coverage,
                layers = layers,
                pendingGaps = pending.map { GapInfo(it.id, Interval(it.startAt, it.endAt)) },
                wakeOverride = wake?.at,
            )
        }
    }.flowOn(Dispatchers.Default)

    /** Day composition for every day from the first month shown through today. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCalendar(): Flow<CalendarView> =
        combine(settings.config, db.phoneEvents().observeEarliest(), ticker(CALENDAR_REFRESH_MS)) { config, earliest, now ->
            Triple(config, earliest, now)
        }.flatMapLatest { (config, earliest, now) ->
            val zone = ZoneId.systemDefault()
            val today = ReportingDay.dateOf(now, zone, config.dayStartHour)
            val firstMonth = Calendar.firstMonth(today, earliest, zone, config.dayStartHour)
            val from = ReportingDay.bounds(firstMonth.atDay(1), zone, config.dayStartHour).start - DAY
            val to = ReportingDay.bounds(today, zone, config.dayStartHour).end
            combine(observeLayers(config, zone, from, to, flowOf(now)), db.wakeTimes().observeAll()) { (layers, coverage, at), wakes ->
                Calendar.build(today, firstMonth, zone, config, at, coverage, layers, wakes.associate { LocalDate.parse(it.date) to it.at })
            }
        }.flowOn(Dispatchers.Default)

    /** Inference over [from, to], recomputed whenever observations, places or manual entries change. */
    private fun observeLayers(config: Config, zone: ZoneId, from: Long, to: Long, clock: Flow<Long>): Flow<Triple<Layers, Long?, Long>> {
        val observations = combine(
            db.phoneEvents().observeBetween(from, to),
            db.locations().observeBetween(from, to),
            db.places().observeAll(),
            db.activities().observeOverlapping(from, to),
            db.phoneEvents().observeEarliest(),
        ) { events, fixes, places, activities, earliest -> Observed(events, fixes, places, activities, earliest) }
        return combine(observations, db.appSessions().observeOverlapping(from, to), observeCatalog(), clock) { o, apps, catalog, now ->
            val layers = Layers.derive(
                catalog = catalog,
                config = config,
                zone = zone,
                now = now,
                signals = o.events.map { it.toSignal() },
                fixes = o.fixes.map { it.toFix() },
                places = o.places.map { it.toKnownPlace(catalog) },
                manual = o.activities.map { it.toBlock(catalog) },
                apps = apps.map { AppSession(it.packageName, Interval(it.startAt, it.endAt)) },
            )
            Triple(layers, o.earliest, now)
        }
    }

    private class Observed(
        val events: List<PhoneEventEntity>,
        val fixes: List<LocationSampleEntity>,
        val places: List<PlaceEntity>,
        val activities: List<ActivityEntity>,
        val earliest: Long?,
    )

    fun observePendingGaps(): Flow<List<GapInfo>> =
        db.gaps().observePending().map { list -> list.map { GapInfo(it.id, Interval(it.startAt, it.endAt)) } }

    fun observePlaces(): Flow<List<KnownPlace>> =
        combine(db.places().observeAll(), observeCatalog()) { list, catalog -> list.map { it.toKnownPlace(catalog) } }

    fun observeCatalog(): Flow<Catalog> =
        combine(db.catalog().observeCategories(), db.catalog().observeSubcategories()) { c, s -> catalogOf(c, s) }

    private suspend fun catalog(): Catalog = catalogOf(db.catalog().categories(), db.catalog().subcategories())

    /** A new category goes last; its id is generated, since labels can change. */
    suspend fun addCategory(label: String, argb: Long) {
        val position = (db.catalog().categories().maxOfOrNull { it.position } ?: -1) + 1
        db.catalog().insert(CategoryEntity(newId(), label, argb, position))
    }

    /** A new subcategory goes last in its category; a null [argb] gives it the next shade of the category. */
    suspend fun addSubcategory(category: Category, label: String, argb: Long?) {
        val position = (db.catalog().subcategories().filter { it.categoryId == category.id }.maxOfOrNull { it.position } ?: -1) + 1
        db.catalog().insert(SubcategoryEntity(newId(), category.id, label, argb, position))
    }

    suspend fun updateCategory(category: Category, label: String, argb: Long) = db.catalog().updateCategory(category.id, label, argb)

    suspend fun updateSubcategory(subcategory: Subcategory, label: String, argb: Long?) =
        db.catalog().updateSubcategory(subcategory.id, label, argb)

    /** Sets when [date] began; null goes back to what the phone observed. */
    suspend fun setWake(date: LocalDate, at: Long?) {
        if (at == null) db.wakeTimes().clear(date.toString()) else db.wakeTimes().set(WakeTimeEntity(date.toString(), at))
    }

    private fun newId(): String = "c-" + UUID.randomUUID().toString().take(8)

    suspend fun pendingGapCount(): Int = db.gaps().pendingCount()

    /** When observation began; Android's usage record before it is not read. */
    suspend fun coverageStart(): Long? = db.phoneEvents().earliest()

    /**
     * Stores what Android's usage record adds for [from, to): unlocks no broadcast reported, and app
     * sessions that have ended. Returns where the next read starts: the start of the app still in front,
     * so its session is read whole once it ends, or [to].
     */
    suspend fun ingestUsage(signals: List<UsageSignal>, from: Long, to: Long): Long = db.withTransaction {
        val known = db.phoneEvents().timesBetween(PhoneEventType.UNLOCK, from - UNLOCK_MATCH_MS, to + UNLOCK_MATCH_MS)
        val unlocks = signals.filter { it.kind == UsageKind.UNLOCK && it.at in from until to }
            .map { it.at }
            .filter { at -> known.none { abs(it - at) <= UNLOCK_MATCH_MS } }
        db.phoneEvents().insertAll(unlocks.map { PhoneEventEntity(type = PhoneEventType.UNLOCK, at = it) })
        val sessions = AppUsage.sessions(signals)
        db.appSessions().insertAll(
            sessions.closed.map { AppSessionEntity(packageName = it.packageName, startAt = it.interval.start, endAt = it.interval.end) },
        )
        sessions.openSince ?: to
    }

    suspend fun fillGap(gapId: Long, category: Category, subcategory: Subcategory?, note: String?) = db.withTransaction {
        val gap = db.gaps().get(gapId) ?: return@withTransaction
        db.activities().insert(
            ActivityEntity(
                categoryId = category.id,
                subcategoryId = subcategory?.id,
                startAt = gap.startAt,
                endAt = gap.endAt,
                note = note,
                gapId = gap.id,
                createdAt = System.currentTimeMillis(),
            ),
        )
        db.gaps().setStatus(gap.id, GapStatus.FILLED)
    }

    suspend fun dismissGap(gapId: Long) = db.gaps().setStatus(gapId, GapStatus.DISMISSED)

    suspend fun addActivity(interval: Interval, category: Category, subcategory: Subcategory?, note: String?) {
        db.activities().insert(
            ActivityEntity(
                categoryId = category.id,
                subcategoryId = subcategory?.id,
                startAt = interval.start,
                endAt = interval.end,
                note = note,
                gapId = null,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteActivity(id: Long) = db.withTransaction {
        val activity = db.activities().get(id) ?: return@withTransaction
        db.activities().delete(id)
        activity.gapId?.let { db.gaps().setStatus(it, GapStatus.PENDING) }
    }

    suspend fun addPlace(place: KnownPlace) {
        db.places().insert(
            PlaceEntity(
                name = place.name,
                lat = place.lat,
                lon = place.lon,
                radiusM = place.radiusM,
                kind = place.kind,
                categoryId = place.category.id,
                subcategoryId = place.subcategory?.id,
            ),
        )
    }

    suspend fun deletePlace(id: Long) = db.places().delete(id)

    private fun ticker(periodMs: Long): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(periodMs)
        }
    }

    private companion object {
        /** An idle period whose start is older than this is not reconstructed. */
        const val IDLE_LOOKBACK_MS = 3 * DAY
        const val CALENDAR_REFRESH_MS = 5 * MINUTE

        /** The same unlock seen by the broadcast, the lock-screen check and the usage record lands within this. */
        const val UNLOCK_MATCH_MS = 5_000L
    }
}

private fun PhoneEventEntity.toSignal() = PhoneSignal(at, type)

private fun LocationSampleEntity.toFix() = Fix(at, lat, lon, accuracyM)

private fun catalogOf(categories: List<CategoryEntity>, subcategories: List<SubcategoryEntity>) = Catalog(
    categories.map { CategoryRow(it.id, it.label, it.argb, it.position) },
    subcategories.map { SubcategoryRow(it.id, it.categoryId, it.label, it.argb, it.position) },
)

private fun PlaceEntity.toKnownPlace(catalog: Catalog) =
    KnownPlace(id, name, lat, lon, radiusM, kind, catalog.category(categoryId), catalog.subcategory(subcategoryId))

private fun ActivityEntity.toBlock(catalog: Catalog): Block {
    val category = catalog.category(categoryId)
    val subcategory = catalog.subcategory(subcategoryId)
    return Block(
        interval = Interval(startAt, endAt),
        category = category,
        source = BlockSource.MANUAL,
        label = note?.takeIf { it.isNotBlank() } ?: subcategory?.label ?: category.label,
        activityId = id,
        subcategory = subcategory,
    )
}
