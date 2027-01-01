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
import com.sbhatla.fourkw.domain.DaySource
import com.sbhatla.fourkw.domain.SplitSource
import com.sbhatla.fourkw.domain.StoredTimeline
import com.sbhatla.fourkw.domain.DayTimeline
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.Device
import com.sbhatla.fourkw.domain.DeviceActivity
import com.sbhatla.fourkw.domain.DeviceIcon
import com.sbhatla.fourkw.domain.DeviceLane
import com.sbhatla.fourkw.domain.DeviceSignal
import com.sbhatla.fourkw.domain.SyncProblem
import com.sbhatla.fourkw.domain.Fix
import com.sbhatla.fourkw.domain.GapDetector
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Glance
import com.sbhatla.fourkw.domain.GlanceBounds
import com.sbhatla.fourkw.domain.GlanceDay
import com.sbhatla.fourkw.domain.GlancePeriod
import com.sbhatla.fourkw.domain.GlanceScale
import com.sbhatla.fourkw.domain.GlanceView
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
import com.sbhatla.fourkw.domain.VacationMode
import com.sbhatla.fourkw.domain.VacationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

class Repository(private val db: AppDatabase, val settings: Settings) {
    private val storing = Mutex()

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
        // A call still on at the unlock counts up to it.
        val phone = PhoneActivity.derive(signals, now = unlockAt)
        val idle = phone.idles.lastOrNull { it.end == unlockAt } ?: return emptyList()

        val catalog = catalog()
        // Far enough back to know whether the owner was already away when the idle period began.
        val fixes = db.locations().between(idle.start - VACATION_LOOKBACK_MS, idle.end).map { it.toFix() }
        val places = db.places().all().map { it.toKnownPlace(catalog) }
        val slots = LocationSlots.derive(
            fixes = fixes,
            places = places,
            farAwayKm = config.farAwayKm,
            minDwellMinutes = config.placeMinDwellMinutes,
            now = unlockAt,
        )
        val onVacation = VacationMode.away(fixes, places, db.vacations().all().periods(unlockAt), config.placeMinDwellMinutes, unlockAt)
        val covered = slots.map { it.interval } + onVacation + phone.calls +
            db.activities().overlapping(idle.start, idle.end).map { Interval(it.startAt, it.endAt) } +
            db.gaps().overlapping(idle.start, idle.end).map { Interval(it.startAt, it.endAt) }

        val gaps = GapDetector.unaccounted(idle, config, zone, covered)
        if (gaps.isEmpty()) return gaps
        val ids = db.gaps().insertAll(gaps.map { GapEntity(startAt = it.start, endAt = it.end, status = GapStatus.PENDING, detectedAt = unlockAt) })
        return gaps.filterIndexed { i, _ -> ids[i] != -1L }
    }

    /** A stored day is read from its entries; a day still being observed is inferred, and follows the clock. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDay(date: LocalDate): Flow<DayView> = settings.config.flatMapLatest { config ->
        flow {
            storeSettledDays()
            val zone = ZoneId.systemDefault()
            val window = ReportingDay.bounds(date, zone, config.dayStartHour)
            val source: Flow<Triple<DaySource, Long?, Long>> =
                if (db.storedDays().get(date.toString()) != null) {
                    observeStoredDay(date, window)
                } else {
                    // A day after the window too: the night's sleep only ends at the next morning's unlock.
                    observeLayers(config, zone, window.start - DAY, window.end + DAY, ticker(MINUTE))
                }
            emitAll(
                combine(
                    source,
                    db.gaps().observePendingOverlapping(window.start, window.end),
                    db.wakeTimes().observe(date.toString()),
                ) { (days, coverage, now), pending, wake ->
                    DayTimeline.build(
                        date = date,
                        zone = zone,
                        config = config,
                        now = now,
                        coverageStart = coverage,
                        source = days,
                        pendingGaps = pending.map { GapInfo(it.id, Interval(it.startAt, it.endAt)) },
                        wakeOverride = wake?.at,
                    )
                },
            )
        }
    }.flowOn(Dispatchers.Default)

    /**
     * Day composition for every day from the first month shown through today: stored days from their
     * entries, and only today and yesterday inferred from what was observed.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCalendar(): Flow<CalendarView> =
        combine(settings.config, db.phoneEvents().observeEarliest(), ticker(CALENDAR_REFRESH_MS)) { config, earliest, now ->
            Triple(config, earliest, now)
        }.flatMapLatest { (config, earliest, now) ->
            flow {
                storeSettledDays(now)
                val zone = ZoneId.systemDefault()
                val today = ReportingDay.dateOf(now, zone, config.dayStartHour)
                val firstMonth = Calendar.firstMonth(today, earliest, zone, config.dayStartHour)
                val from = ReportingDay.bounds(firstMonth.atDay(1), zone, config.dayStartHour).start
                val boundary = liveBoundary(today, zone, config)
                val stored = combine(
                    db.activities().observeOverlapping(from, boundary),
                    db.storedDays().observeAll(),
                    observeCatalog(),
                ) { entries, days, catalog -> storedSource(entries, catalog, days) }
                emitAll(
                    combine(observeLiveSource(config, zone, today, flowOf(now)), stored, db.wakeTimes().observeAll()) { (layers, coverage, at), storedDays, wakes ->
                        val source = SplitSource(boundary, storedDays, layers)
                        Calendar.build(today, firstMonth, zone, config, at, coverage, source, wakes.overrides())
                    },
                )
            }
        }.flowOn(Dispatchers.Default)

    /** Coverage start and today as reporting days; re-emits when either changes (day rollover at config.dayStartHour). */
    fun observeGlanceBounds(): Flow<GlanceBounds> =
        observeGlanceFrame().map { it.bounds }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * The period's tree. First emission once computed; afterwards on any change that affects the period
     * (entries, catalog, wake times, settings, new observations) and every minute while today is in it.
     * Runs on Dispatchers.Default; cancels cleanly when the collector moves on.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeGlance(period: GlancePeriod): Flow<GlanceView> = observeGlanceFrame().flatMapLatest { frame ->
        flow {
            storeSettledDays()
            val zone = ZoneId.systemDefault()
            val config = frame.config
            val today = frame.today
            val coverageDate = frame.earliest?.let { ReportingDay.dateOf(it, zone, config.dayStartHour) }
            val last = minOf(period.end, today)
            if (coverageDate == null || maxOf(period.start, coverageDate).isAfter(last)) {
                emit(Glance.assemble(period, today, coverageDate, emptyList()))
                return@flow
            }
            val first = maxOf(period.start, coverageDate)
            val liveFrom = today.minusDays(LIVE_DAYS - 1)
            val storedLast = minOf(last, liveFrom.minusDays(1))
            val liveFirst = maxOf(first, liveFrom)
            val stored = if (storedLast.isBefore(first)) flowOf(emptyList()) else observeStoredGlanceDays(first, storedLast, config, zone, frame.earliest, today)
            val live: Flow<List<GlanceDay>> = if (liveFirst.isAfter(last)) {
                flowOf(emptyList())
            } else {
                val clock = if (today in period) ticker(MINUTE) else flowOf(System.currentTimeMillis())
                combine(observeLiveSource(config, zone, today, clock), db.wakeTimes().observeBetween(liveFirst.toString(), last.toString())) { (layers, coverage, now), wakes ->
                    Glance.days(GlancePeriod(GlanceScale.RANGE, liveFirst, last), today, zone, config, now, coverage, layers, wakes.overrides()).toList()
                }
            }
            emitAll(combine(stored, live) { s, l -> Glance.assemble(period, today, coverageDate, s + l) })
        }
    }.flowOn(Dispatchers.Default)

    /** Settings, coverage start and today: what a glance restarts on. Checked every minute for the day rollover. */
    private fun observeGlanceFrame(): Flow<GlanceFrame> =
        combine(settings.config, db.phoneEvents().observeEarliest(), ticker(MINUTE)) { config, earliest, now ->
            GlanceFrame(config, earliest, ReportingDay.dateOf(now, ZoneId.systemDefault(), config.dayStartHour))
        }.distinctUntilChanged()

    private data class GlanceFrame(val config: Config, val earliest: Long?, val today: LocalDate) {
        val bounds: GlanceBounds
            get() = GlanceBounds(earliest?.let { minOf(ReportingDay.dateOf(it, ZoneId.systemDefault(), config.dayStartHour), today) } ?: today, today)
    }

    /**
     * Stored days [first]..[last] of a glance: rebuilt only when their entries (by a cheap version signal),
     * the catalog, their wake times or their stored first unlocks change, and not at all when they are the
     * ones last built.
     */
    private fun observeStoredGlanceDays(
        first: LocalDate,
        last: LocalDate,
        config: Config,
        zone: ZoneId,
        earliest: Long?,
        today: LocalDate,
    ): Flow<List<GlanceDay>> = combine(
        db.activities().observeVersion(
            ReportingDay.bounds(first, zone, config.dayStartHour).start,
            ReportingDay.bounds(last, zone, config.dayStartHour).end,
        ),
        db.catalog().observeCategories(),
        db.catalog().observeSubcategories(),
        db.wakeTimes().observeBetween(first.toString(), last.toString()),
        db.storedDays().observeBetween(first.toString(), last.toString()),
    ) { version, categories, subcategories, wakes, days -> StoredGlanceInputs(version, categories, subcategories, wakes, days) }
        .distinctUntilChanged()
        .map { inputs ->
            val key = StoredGlanceKey(inputs, first, last, config, zone, earliest)
            glanceMemo.get()?.takeIf { it.first == key }?.second
                ?: buildStoredGlanceDays(key, today).also { glanceMemo.set(key to it) }
        }

    /** Builds stored days a calendar month at a time, so each day only filters one month of entries. */
    private suspend fun buildStoredGlanceDays(key: StoredGlanceKey, today: LocalDate): List<GlanceDay> {
        val (inputs, first, last, config, zone, earliest) = key
        val catalog = catalogOf(inputs.categories, inputs.subcategories)
        val wakes = inputs.wakes.overrides()
        val now = System.currentTimeMillis()
        val out = ArrayList<GlanceDay>()
        var chunkStart = first
        while (!chunkStart.isAfter(last)) {
            val chunkEnd = minOf(last, YearMonth.from(chunkStart).atEndOfMonth())
            val entries = db.activities().overlapping(
                ReportingDay.bounds(chunkStart, zone, config.dayStartHour).start,
                ReportingDay.bounds(chunkEnd, zone, config.dayStartHour).end,
            )
            val source = storedSource(entries, catalog, inputs.days)
            for (day in Glance.days(GlancePeriod(GlanceScale.RANGE, chunkStart, chunkEnd), today, zone, config, now, earliest, source, wakes)) {
                currentCoroutineContext().ensureActive()
                out += day
            }
            chunkStart = chunkEnd.plusDays(1)
        }
        return out
    }

    private data class StoredGlanceInputs(
        val version: ActivityVersion,
        val categories: List<CategoryEntity>,
        val subcategories: List<SubcategoryEntity>,
        val wakes: List<WakeTimeEntity>,
        val days: List<StoredDayEntity>,
    )

    private data class StoredGlanceKey(
        val inputs: StoredGlanceInputs,
        val first: LocalDate,
        val last: LocalDate,
        val config: Config,
        val zone: ZoneId,
        val earliest: Long?,
    )

    /** The stored days last built for a glance, so coming back to it does not rebuild them. */
    private val glanceMemo = AtomicReference<Pair<StoredGlanceKey, List<GlanceDay>>?>(null)

    /** Where inference takes over from stored days: the start of yesterday. */
    private fun liveBoundary(today: LocalDate, zone: ZoneId, config: Config): Long =
        ReportingDay.bounds(today.minusDays(LIVE_DAYS - 1), zone, config.dayStartHour).start

    /** Inference over the live days, with a day before them so the night's sleep and visits crossing the day start are known. */
    private fun observeLiveSource(config: Config, zone: ZoneId, today: LocalDate, clock: Flow<Long>): Flow<Triple<Layers, Long?, Long>> =
        observeLayers(config, zone, liveBoundary(today, zone, config) - DAY, ReportingDay.bounds(today, zone, config.dayStartHour).end, clock)

    /** A stored day: its entries, and the phone lane from the raw events. */
    private fun observeStoredDay(date: LocalDate, window: Interval): Flow<Triple<DaySource, Long?, Long>> =
        combine(
            db.activities().observeOverlapping(window.start, window.end),
            db.phoneEvents().observeBetween(window.start - DAY, window.end),
            db.storedDays().observe(date.toString()),
            db.phoneEvents().observeEarliest(),
            observeCatalog(),
        ) { entries, events, stored, earliest, catalog ->
            val now = System.currentTimeMillis()
            val phone = PhoneActivity.derive(events.map { it.toSignal() }, now).sessions
            Triple(StoredTimeline(entries.mapNotNull { it.toBlock(catalog) }, phone, listOfNotNull(stored?.firstUnlockAt)), earliest, now)
        }

    /**
     * Writes every settled day (anything before yesterday) that is not stored yet. From then on the day is
     * its entries: later observations, places or rule changes no longer reshape it, and every stretch of it
     * can be edited directly.
     */
    suspend fun storeSettledDays(now: Long = System.currentTimeMillis()) = storing.withLock {
        val config = settings.config.value
        val zone = ZoneId.systemDefault()
        val coverage = db.phoneEvents().earliest() ?: return@withLock
        val last = ReportingDay.dateOf(now, zone, config.dayStartHour).minusDays(LIVE_DAYS)
        var date = db.storedDays().latest()?.let { LocalDate.parse(it).plusDays(1) }
            ?: ReportingDay.dateOf(coverage, zone, config.dayStartHour)
        while (!date.isAfter(last)) {
            storeDay(date, config, zone, now, coverage)
            date = date.plusDays(1)
        }
    }

    /** Replaces the entries inside [date] with its resolved timeline: the owner's entries keep their identity. */
    private suspend fun storeDay(date: LocalDate, config: Config, zone: ZoneId, now: Long, coverage: Long) = db.withTransaction {
        val window = ReportingDay.bounds(date, zone, config.dayStartHour)
        var firstUnlock: Long? = null
        if (window.end > coverage) {
            // A day either side: sleep and visits that cross the day's edges are only known from both ends.
            val from = window.start - DAY
            val to = window.end + DAY
            val catalog = catalog()
            val entries = db.activities().overlapping(from, to)
            val layers = Layers.derive(
                catalog = catalog,
                config = config,
                zone = zone,
                now = now,
                signals = db.phoneEvents().between(from, to).map { it.toSignal() },
                fixes = db.locations().between(from, to).map { it.toFix() },
                places = db.places().all().map { it.toKnownPlace(catalog) },
                manual = entries.manualBlocks(catalog),
                apps = db.appSessions().overlapping(from, to).map { AppSession(it.packageName, Interval(it.startAt, it.endAt)) },
                cleared = entries.clearedTime(),
                vacations = db.vacations().all().periods(now),
            )
            val visible = Interval(maxOf(window.start, coverage), window.end)
            firstUnlock = layers.firstUnlock(visible)
            val inside = entries.filter { it.interval.overlaps(window) }
            val byId = inside.associateBy { it.id }
            val outside = inside.flatMap { e -> e.interval.minus(listOf(window)).map { e.copy(id = 0, startAt = it.start, endAt = it.end) } }
            val day = layers.life(visible).map { b ->
                b.activityId?.let(byId::get)?.copy(id = 0, startAt = b.interval.start, endAt = b.interval.end) ?: b.toEntity(now)
            }
            db.activities().deleteAll(inside.map { it.id })
            db.activities().insertAll(outside + day)
        }
        db.storedDays().insert(StoredDayEntity(date.toString(), firstUnlock, now))
    }

    /** Inference over [from, to], recomputed whenever observations, places or manual entries change. */
    private fun observeLayers(config: Config, zone: ZoneId, from: Long, to: Long, clock: Flow<Long>): Flow<Triple<Layers, Long?, Long>> {
        val observations = combine(
            db.phoneEvents().observeBetween(from, to),
            db.locations().observeBetween(from, to),
            db.places().observeAll(),
            db.activities().observeOverlapping(from, to),
            db.phoneEvents().observeEarliest(),
        ) { events, fixes, places, activities, earliest -> Observed(events, fixes, places, activities, earliest) }
        return combine(observations, db.appSessions().observeOverlapping(from, to), observeCatalog(), db.vacations().observeAll(), clock) { o, apps, catalog, vacations, now ->
            val layers = Layers.derive(
                catalog = catalog,
                config = config,
                zone = zone,
                now = now,
                signals = o.events.map { it.toSignal() },
                fixes = o.fixes.map { it.toFix() },
                places = o.places.map { it.toKnownPlace(catalog) },
                manual = o.activities.manualBlocks(catalog),
                apps = apps.map { AppSession(it.packageName, Interval(it.startAt, it.endAt)) },
                cleared = o.activities.clearedTime(),
                vacations = vacations.periods(now),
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

    /** The answer fills the question's time, except what the owner already entered inside it. */
    suspend fun fillGap(gapId: Long, category: Category, subcategory: Subcategory?, note: String?) = db.withTransaction {
        val gap = db.gaps().get(gapId) ?: return@withTransaction
        val entered = db.activities().overlapping(gap.startAt, gap.endAt)
            .filter { it.source == BlockSource.MANUAL && it.categoryId != null }
            .map { it.interval }
        Interval(gap.startAt, gap.endAt).minus(entered).forEach { paintEntry(it, category, subcategory, note, label = null, gapId = gap.id) }
        db.gaps().setStatus(gap.id, GapStatus.FILLED)
    }

    suspend fun dismissGap(gapId: Long) = db.gaps().setStatus(gapId, GapStatus.DISMISSED)

    /**
     * Writes [interval] as one entry; [category] null means "nothing known here", which also stops
     * anything inferred from showing there. Entries it overlaps keep only their parts outside it.
     */
    suspend fun paint(interval: Interval, category: Category?, subcategory: Subcategory?, note: String?) = db.withTransaction {
        paintEntry(interval, category, subcategory, note, label = null, gapId = null)
    }

    /**
     * Moves a stretch of the timeline from [from] to [to], keeping what it is. Time it gives up becomes
     * unknown, except where one of the owner's own entries gave way: there, whatever was observed shows again.
     */
    suspend fun adjust(from: Interval, to: Interval, block: Block) = db.withTransaction {
        val original = block.activityId?.let { db.activities().get(it) }
        if (block.source == BlockSource.MANUAL) cutAway(from) else paintEntry(from, null, null, null, label = null, gapId = null)
        val label = if (original?.note != null) null else block.label.takeIf { it != block.defaultLabel }
        paintEntry(to, block.category, block.subcategory, original?.note, label, original?.gapId)
    }

    /** Removes one of the owner's entries; the returned action puts it back. */
    suspend fun deleteActivity(id: Long): (suspend () -> Unit)? {
        val activity = db.activities().get(id) ?: return null
        return undoable(activity.interval) {
            db.withTransaction {
                db.activities().delete(id)
                // An answer cut in two by later edits keeps its question answered while any part of it is left.
                activity.gapId?.let { if (db.activities().countForGap(it) == 0) db.gaps().setStatus(it, GapStatus.PENDING) }
            }
        }
    }

    /** Nothing is known about [interval]; the returned action puts back what was there. */
    suspend fun clear(interval: Interval): suspend () -> Unit = undoable(interval) { paint(interval, null, null, null) }

    /** Runs [change] over [interval] and returns the action that puts the entries there back as they were. */
    private suspend fun undoable(interval: Interval, change: suspend () -> Unit): suspend () -> Unit {
        val before = db.activities().overlapping(interval.start, interval.end)
        change()
        return {
            db.withTransaction {
                // Entries never overlap, so this span holds only what [before] had and what the change wrote.
                val span = (before.map { it.interval } + interval).let { all -> Interval(all.minOf { it.start }, all.maxOf { it.end }) }
                cutAway(span)
                db.activities().insertAll(before)
                before.mapNotNull { it.gapId }.distinct().forEach { db.gaps().setStatus(it, GapStatus.FILLED) }
            }
        }
    }

    private suspend fun paintEntry(interval: Interval, category: Category?, subcategory: Subcategory?, note: String?, label: String?, gapId: Long?) {
        cutAway(interval)
        db.activities().insert(
            ActivityEntity(
                categoryId = category?.id,
                subcategoryId = subcategory?.id,
                startAt = interval.start,
                endAt = interval.end,
                note = note,
                gapId = gapId,
                createdAt = System.currentTimeMillis(),
                label = label,
            ),
        )
    }

    /** Cuts [interval] out of every entry, keeping the parts outside it. */
    private suspend fun cutAway(interval: Interval) {
        val hit = db.activities().overlapping(interval.start, interval.end)
        if (hit.isEmpty()) return
        db.activities().deleteAll(hit.map { it.id })
        db.activities().insertAll(hit.flatMap { e -> e.interval.minus(listOf(interval)).map { e.copy(id = 0, startAt = it.start, endAt = it.end) } })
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

    /** Removes [place]; the returned action saves it again. */
    suspend fun deletePlace(place: KnownPlace): suspend () -> Unit {
        db.places().delete(place.id)
        return { addPlace(place) }
    }

    fun observeDevices(): Flow<List<Device>> = db.devices().observeAll().map { list -> list.map { it.toDevice() } }

    suspend fun devices(): List<DeviceEntity> = db.devices().all()

    suspend fun device(id: Long): DeviceEntity? = db.devices().get(id)

    /** Adds a device; when that ActivityWatch is already known (at another address, say), updates it instead. */
    suspend fun addDevice(name: String, icon: DeviceIcon, baseUrl: String, awDeviceId: String, hostname: String, version: String): Long =
        db.withTransaction {
            val existing = db.devices().byAwId(awDeviceId)
            if (existing != null) {
                db.devices().update(existing.copy(name = name, icon = icon, baseUrl = baseUrl, hostname = hostname, awVersion = version))
                existing.id
            } else {
                val position = (db.devices().all().maxOfOrNull { it.position } ?: -1) + 1
                db.devices().insert(
                    DeviceEntity(
                        name = name,
                        icon = icon,
                        baseUrl = baseUrl,
                        awDeviceId = awDeviceId,
                        hostname = hostname,
                        awVersion = version,
                        position = position,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }

    /** Removes a device and everything read from it. */
    suspend fun deleteDevice(id: Long) = db.withTransaction {
        db.devices().deleteEvents(id)
        db.devices().deleteBuckets(id)
        db.devices().delete(id)
    }

    suspend fun deviceBuckets(deviceId: Long): List<DeviceBucketEntity> = db.devices().buckets(deviceId)

    suspend fun addDeviceBuckets(buckets: List<DeviceBucketEntity>) = db.devices().addBuckets(buckets)

    suspend fun setDeviceCursor(deviceId: Long, bucketId: String, cursor: Long) = db.devices().setCursor(deviceId, bucketId, cursor)

    suspend fun markDeviceSynced(id: Long, at: Long) = db.devices().markSynced(id, at)

    suspend fun markDeviceFailed(id: Long, error: String, problem: SyncProblem?) = db.devices().markFailed(id, error, problem?.name)

    /**
     * Stores events read from one bucket, merged with earlier copies of the same events, so reading a stretch
     * again never duplicates anything. Returns the latest start among them, or null when there were none.
     */
    suspend fun importDeviceEvents(deviceId: Long, bucketId: String, rows: List<DeviceEventEntity>): Long? {
        if (rows.isEmpty()) return null
        return db.withTransaction {
            val existing = rows.map { it.eventId }.distinct().chunked(SQL_IN_CHUNK)
                .flatMap { db.devices().events(deviceId, bucketId, it) }
                .associateBy { it.eventId }
            val merged = mergeDeviceEvents(existing, rows)
            db.devices().putEvents(merged)
            merged.maxOf { it.startAt }
        }
    }

    /** Every computer's lane over [date]'s reporting day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDeviceLanes(date: LocalDate): Flow<List<DeviceLane>> = settings.config.map { it.dayStartHour }.distinctUntilChanged().flatMapLatest { hour ->
        val window = ReportingDay.bounds(date, ZoneId.systemDefault(), hour)
        combine(db.devices().observeAll(), db.devices().observeEventsOverlapping(window.start, window.end)) { devices, events ->
            val byDevice = events.groupBy { it.deviceId }
            devices.map { d ->
                val signals = byDevice[d.id].orEmpty().mapNotNull { it.toSignal() }
                val active = DeviceActivity.active(signals)
                val apps = DeviceActivity.apps(signals, active)
                DeviceLane(d.id, d.name, d.icon, active, apps, DeviceActivity.tints(DeviceActivity.totals(apps)), d.lastSyncAt, failing = d.lastError != null)
            }
        }
    }.flowOn(Dispatchers.Default)

    /** This phone's app sessions over [date]'s reporting day, for its lane. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAppSessions(date: LocalDate): Flow<List<AppSession>> = settings.config.map { it.dayStartHour }.distinctUntilChanged().flatMapLatest { hour ->
        val window = ReportingDay.bounds(date, ZoneId.systemDefault(), hour)
        db.appSessions().observeOverlapping(window.start, window.end).map { list -> list.map { AppSession(it.packageName, Interval(it.startAt, it.endAt)) } }
    }

    /** Puts the lanes in [order]: computers by id, and null where the phone's lane goes. */
    suspend fun setLaneOrder(order: List<Long?>) {
        db.withTransaction { order.filterNotNull().forEachIndexed { i, id -> db.devices().setPosition(id, i) } }
        settings.update { it.copy(phoneLaneIndex = order.indexOf(null).coerceAtLeast(0)) }
    }

    suspend fun newestPendingGap(): GapInfo? = observePendingGaps().first().firstOrNull()

    /** Vacation mode as it stands: on since when, and when the owner came back home while it was on. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeVacation(): Flow<VacationStatus?> = db.vacations().observeAll().flatMapLatest { all ->
        val current = all.firstOrNull { it.endAt == null } ?: return@flatMapLatest flowOf(null)
        combine(db.locations().observeBetween(current.startAt - VACATION_LOOKBACK_MS, Long.MAX_VALUE), observePlaces()) { fixes, places ->
            VacationStatus(
                since = current.startAt,
                backHomeAt = VacationMode.backHomeSince(fixes.map { it.toFix() }, places, current.startAt, settings.config.value.placeMinDwellMinutes),
            )
        }
    }.flowOn(Dispatchers.Default)

    /** From now on, time away from Home is Vacation and nothing is asked about it. */
    suspend fun startVacation() {
        if (db.vacations().current() == null) db.vacations().insert(VacationEntity(startAt = System.currentTimeMillis(), endAt = null))
    }

    /** Ends vacation mode when the owner got home, or now when he hasn't been seen arriving. */
    suspend fun endVacation() {
        val current = db.vacations().current() ?: return
        db.vacations().end(current.id, backHome(current) ?: System.currentTimeMillis())
    }

    /** The arrival home to ask about ending vacation mode, once per arrival; null when there is nothing to ask. */
    suspend fun backHomeToAsk(): Long? {
        val current = db.vacations().current() ?: return null
        val arrived = backHome(current) ?: return null
        if (current.askedHomeAt != null && current.askedHomeAt >= arrived) return null
        db.vacations().markAskedHome(current.id, arrived)
        return arrived
    }

    private suspend fun backHome(vacation: VacationEntity): Long? {
        val catalog = catalog()
        return VacationMode.backHomeSince(
            fixes = db.locations().between(vacation.startAt - VACATION_LOOKBACK_MS, Long.MAX_VALUE).map { it.toFix() },
            places = db.places().all().map { it.toKnownPlace(catalog) },
            since = vacation.startAt,
            minDwellMinutes = settings.config.value.placeMinDwellMinutes,
        )
    }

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

        /** Today and yesterday stay inferred: late unlocks, usage records and overnight sleep can still reshape them. */
        const val LIVE_DAYS = 2L

        /** How far before a stretch fixes are read to know whether the owner was already away. */
        const val VACATION_LOOKBACK_MS = DAY

        /** Stays under SQLite's 999 bound variables on older Android versions. */
        const val SQL_IN_CHUNK = 500
    }
}

private val ActivityEntity.interval: Interval get() = Interval(startAt, endAt)

/** The owner's entries as blocks, newest first so a newer entry wins where old ones still overlap. */
private fun List<ActivityEntity>.manualBlocks(catalog: Catalog): List<Block> =
    sortedByDescending { it.createdAt }.mapNotNull { it.toBlock(catalog) }

private fun List<ActivityEntity>.clearedTime(): List<Interval> = filter { it.categoryId == null }.map { it.interval }

/** Stored days as a source: their entries are the days, and their stored first unlocks start them. No phone lane. */
private fun storedSource(entries: List<ActivityEntity>, catalog: Catalog, days: List<StoredDayEntity>): StoredTimeline =
    StoredTimeline(entries.mapNotNull { it.toBlock(catalog) }, emptyList(), days.mapNotNull { it.firstUnlockAt })

private fun List<WakeTimeEntity>.overrides(): Map<LocalDate, Long> = associate { LocalDate.parse(it.date) to it.at }

/** The stretches vacation mode was on; the one still on ends at [now]. */
private fun List<VacationEntity>.periods(now: Long): List<Interval> =
    mapNotNull { v -> (v.endAt ?: now).takeIf { it > v.startAt }?.let { Interval(v.startAt, it) } }

private fun Block.toEntity(now: Long) = ActivityEntity(
    categoryId = category.id,
    subcategoryId = subcategory?.id,
    startAt = interval.start,
    endAt = interval.end,
    note = null,
    gapId = null,
    createdAt = now,
    source = source,
    label = label.takeIf { it != defaultLabel },
)

/**
 * Earlier copies of an event and the one just read become one row covering both: ActivityWatch only ever
 * extends an event it keeps writing, and a read may clip an event to the range that was asked for.
 */
internal fun mergeDeviceEvents(existing: Map<Long, DeviceEventEntity>, incoming: List<DeviceEventEntity>): List<DeviceEventEntity> {
    val out = LinkedHashMap<Long, DeviceEventEntity>()
    for (row in incoming) {
        val prior = out[row.eventId] ?: existing[row.eventId]
        out[row.eventId] = if (prior == null) {
            row
        } else {
            row.copy(id = prior.id, startAt = minOf(prior.startAt, row.startAt), endAt = maxOf(prior.endAt, row.endAt))
        }
    }
    return out.values.toList()
}

private fun DeviceEventEntity.toSignal(): DeviceSignal? = when (kind) {
    DeviceBucketKind.WINDOW -> app?.let { DeviceSignal.Window(Interval(startAt, endAt), it, title) }
    DeviceBucketKind.AFK -> away?.let { DeviceSignal.Presence(Interval(startAt, endAt), it) }
}

private fun DeviceEntity.toDevice() = Device(id, name, icon, baseUrl, awDeviceId, hostname, awVersion, lastSyncAt, lastError, problem)

private fun PhoneEventEntity.toSignal() = PhoneSignal(at, type)

private fun LocationSampleEntity.toFix() = Fix(at, lat, lon, accuracyM)

private fun catalogOf(categories: List<CategoryEntity>, subcategories: List<SubcategoryEntity>) = Catalog(
    categories.map { CategoryRow(it.id, it.label, it.argb, it.position) },
    subcategories.map { SubcategoryRow(it.id, it.categoryId, it.label, it.argb, it.position) },
)

private fun PlaceEntity.toKnownPlace(catalog: Catalog) =
    KnownPlace(id, name, lat, lon, radiusM, kind, catalog.category(categoryId), catalog.subcategory(subcategoryId))

/** Null for "nothing known here". */
private fun ActivityEntity.toBlock(catalog: Catalog): Block? {
    val category = catalog.category(categoryId ?: return null)
    val subcategory = catalog.subcategory(subcategoryId)
    return Block(
        interval = Interval(startAt, endAt),
        category = category,
        source = source,
        label = note?.takeIf { it.isNotBlank() } ?: label ?: subcategory?.label ?: category.label,
        activityId = id,
        subcategory = subcategory,
        note = note?.takeIf { it.isNotBlank() },
    )
}
