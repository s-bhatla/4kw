package com.sbhatla.fourkw.data

import androidx.room.withTransaction
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.DAY
import com.sbhatla.fourkw.domain.DayTimeline
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.Fix
import com.sbhatla.fourkw.domain.GapDetector
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.LocationSlots
import com.sbhatla.fourkw.domain.PhoneActivity
import com.sbhatla.fourkw.domain.PhoneEventType
import com.sbhatla.fourkw.domain.PhoneSignal
import com.sbhatla.fourkw.domain.ReportingDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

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

        val slots = LocationSlots.derive(
            fixes = db.locations().between(idle.start - LocationSlots.MAX_SAMPLE_GAP_MS, idle.end).map { it.toFix() },
            places = db.places().all().map { it.toKnownPlace() },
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
        val from = window.start - DAY
        val observations = combine(
            db.phoneEvents().observeBetween(from, window.end),
            db.locations().observeBetween(from, window.end),
            db.places().observeAll(),
        ) { events, fixes, places -> Triple(events, fixes, places) }
        val userData = combine(
            db.activities().observeOverlapping(window.start, window.end),
            db.gaps().observePendingOverlapping(window.start, window.end),
            minuteTicker(),
        ) { activities, gaps, now -> Triple(activities, gaps, now) }
        combine(observations, userData) { (events, fixes, places), (activities, gaps, now) ->
            DayTimeline.build(
                date = date,
                zone = zone,
                config = config,
                now = now,
                signals = events.map { it.toSignal() },
                fixes = fixes.map { it.toFix() },
                places = places.map { it.toKnownPlace() },
                manual = activities.map { it.toBlock() },
                pendingGaps = gaps.map { GapInfo(it.id, Interval(it.startAt, it.endAt)) },
            )
        }
    }

    fun observePendingGaps(): Flow<List<GapInfo>> =
        db.gaps().observePending().map { list -> list.map { GapInfo(it.id, Interval(it.startAt, it.endAt)) } }

    fun observePlaces(): Flow<List<KnownPlace>> = db.places().observeAll().map { list -> list.map { it.toKnownPlace() } }

    suspend fun pendingGapCount(): Int = db.gaps().pendingCount()

    suspend fun fillGap(gapId: Long, category: Category, note: String?) = db.withTransaction {
        val gap = db.gaps().get(gapId) ?: return@withTransaction
        db.activities().insert(
            ActivityEntity(
                categoryId = category.id,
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

    suspend fun addActivity(interval: Interval, category: Category, note: String?) {
        db.activities().insert(
            ActivityEntity(
                categoryId = category.id,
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
            ),
        )
    }

    suspend fun deletePlace(id: Long) = db.places().delete(id)

    private fun minuteTicker(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }

    private companion object {
        /** An idle period whose start is older than this is not reconstructed. */
        const val IDLE_LOOKBACK_MS = 3 * DAY
    }
}

private fun PhoneEventEntity.toSignal() = PhoneSignal(at, type)

private fun LocationSampleEntity.toFix() = Fix(at, lat, lon, accuracyM)

private fun PlaceEntity.toKnownPlace() = KnownPlace(id, name, lat, lon, radiusM, kind, Category.fromId(categoryId))

private fun ActivityEntity.toBlock() = Block(
    interval = Interval(startAt, endAt),
    category = Category.fromId(categoryId),
    source = BlockSource.MANUAL,
    label = note?.takeIf { it.isNotBlank() } ?: Category.fromId(categoryId).label,
    activityId = id,
)
