package com.sbhatla.fourkw.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class BlockSource { MANUAL, SLEEP, LOCATION, APP, PHONE }

data class Block(
    val interval: Interval,
    val category: Category,
    val source: BlockSource,
    val label: String,
    val activityId: Long? = null,
    val subcategory: Subcategory? = null,
) {
    /** The subcategory's shade when there is one, else the category colour. */
    val argb: Long get() = subcategory?.argb ?: category.argb
}

data class GapInfo(val id: Long, val interval: Interval)

object PrimaryLayer {
    /**
     * Mutually exclusive accounting: layers are in priority order, and each block only claims
     * time no earlier block has claimed. Whatever stays unclaimed is unknown.
     */
    fun resolve(window: Interval, layers: List<List<Block>>): List<Block> {
        val claimed = ArrayList<Interval>()
        val out = ArrayList<Block>()
        for (layer in layers) {
            for (block in layer) {
                val clipped = block.interval.intersect(window) ?: continue
                for (piece in clipped.minus(claimed)) {
                    out += block.copy(interval = piece)
                    claimed += piece
                }
            }
        }
        return out.sortedBy { it.interval.start }
    }
}

/** Everything inferred over a span of observations, before it is cut into reporting days. */
class Layers private constructor(val phone: PhoneActivity, private val ordered: List<List<Block>>) {

    /** Primary activities within [window]; manual > sleep > known place > out/away > categorized app > phone. */
    fun resolve(window: Interval): List<Block> =
        PrimaryLayer.resolve(window, ordered.map { layer -> layer.filter { it.interval.overlaps(window) } })

    companion object {
        fun derive(
            config: Config,
            zone: ZoneId,
            now: Long,
            signals: List<PhoneSignal>,
            fixes: List<Fix>,
            places: List<KnownPlace>,
            manual: List<Block>,
            apps: List<AppSession>,
        ): Layers {
            val phone = PhoneActivity.derive(signals, now)
            val sleep = phone.idles.filter { SleepRule.isSleep(it, config, zone) }
                .map { Block(it, Category.SLEEP, BlockSource.SLEEP, "Sleep") }
            val slots = LocationSlots.derive(fixes, places, config.farAwayKm, config.placeMinDwellMinutes, now)
            val placeBlocks = slots.filter { it.kind == SlotKind.PLACE }
                .map { Block(it.interval, it.category, BlockSource.LOCATION, it.label, subcategory = it.subcategory) }
            val roamingBlocks = slots.filter { it.kind != SlotKind.PLACE }
                .map { Block(it.interval, it.category, BlockSource.LOCATION, it.label, subcategory = it.subcategory) }
            val appBlocks = AppUsage.screenBlocks(apps, phone.sessions)
            val phoneBlocks = phone.sessions.map { Block(it, Category.SCREEN, BlockSource.PHONE, "Phone") }
            return Layers(phone, listOf(manual, sleep, placeBlocks, roamingBlocks, appBlocks, phoneBlocks))
        }
    }
}

/** A stretch of waking time in chronological order; [category] null means observed but unknown. */
data class Band(val category: Category?, val ms: Long)

data class DayView(
    val date: LocalDate,
    val window: Interval,
    /** Start of observation within the day: tracking start on the first day, else the window start. */
    val observedFrom: Long,
    /** End of the observable part of the day: now for today, the window end for past days. */
    val observedUntil: Long,
    val life: List<Block>,
    val phoneSessions: List<Interval>,
    val pendingGaps: List<GapInfo>,
    /** Per-category time, largest first. */
    val totals: List<Pair<Category, Long>>,
    /** Observed but unexplained. Time outside [observedFrom, observedUntil) is not collected, not unknown. */
    val unknownMs: Long,
) {
    val isToday: Boolean get() = observedUntil in window.start until window.end

    /** Waking time (everything observed except sleep) in time order, adjacent stretches merged. */
    val wakingBands: List<Band>
        get() {
            val bands = ArrayList<Band>()
            fun add(category: Category?, ms: Long) {
                if (ms <= 0) return
                val last = bands.lastOrNull()
                if (last != null && last.category == category) bands[bands.lastIndex] = Band(category, last.ms + ms) else bands += Band(category, ms)
            }
            var cursor = observedFrom
            for (block in life) {
                add(null, block.interval.start - cursor)
                if (block.category != Category.SLEEP) add(block.category, block.interval.durationMs)
                cursor = block.interval.end
            }
            add(null, observedUntil - cursor)
            return bands
        }

    /** Share of waking time per category, unknown as null, largest first. */
    val wakingShares: List<Pair<Category?, Long>>
        get() = wakingShares(totals, unknownMs)
}

fun wakingShares(totals: List<Pair<Category, Long>>, unknownMs: Long): List<Pair<Category?, Long>> =
    (totals.filter { it.first != Category.SLEEP } + listOf<Pair<Category?, Long>>(null to unknownMs))
        .filter { it.second > 0 }
        .sortedByDescending { it.second }

object DayTimeline {
    /**
     * @param coverageStart first moment anything was ever observed; null when tracking never ran.
     */
    fun build(
        date: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        layers: Layers,
        pendingGaps: List<GapInfo>,
    ): DayView {
        val window = ReportingDay.bounds(date, zone, config.dayStartHour)
        val observedUntil = now.coerceIn(window.start, window.end)
        val observedFrom = (coverageStart ?: observedUntil).coerceIn(window.start, observedUntil)
        val visible = Interval(observedFrom, observedUntil)

        val life = layers.resolve(visible)
        val totals = life.groupBy { it.category }
            .mapValues { (_, blocks) -> blocks.sumOf { it.interval.durationMs } }
            .toList()
            .sortedByDescending { it.second }

        return DayView(
            date = date,
            window = window,
            observedFrom = observedFrom,
            observedUntil = observedUntil,
            life = life,
            phoneSessions = layers.phone.sessions.mapNotNull { it.intersect(visible) },
            pendingGaps = pendingGaps.filter { it.interval.overlaps(window) },
            totals = totals,
            unknownMs = visible.durationMs - life.sumOf { it.interval.durationMs },
        )
    }
}

/** One calendar cell: category composition over the whole day length. */
data class DaySummary(
    val date: LocalDate,
    val dayMs: Long,
    /** Stable category order so strips line up across days. */
    val segments: List<Pair<Category, Long>>,
    val unknownMs: Long,
    /** Waking time in chronological order, for drawing the day as bands. */
    val bands: List<Band>,
) {
    /** Future time and time before tracking began. */
    val notCollectedMs: Long get() = dayMs - unknownMs - segments.sumOf { it.second }
}

data class CalendarView(val today: LocalDate, val months: List<YearMonth>, val days: Map<LocalDate, DaySummary>)

object Calendar {
    /** Show at least this many months, so the calendar reads as a span of life rather than a single page. */
    const val MIN_MONTHS = 3

    fun firstMonth(today: LocalDate, coverageStart: Long?, zone: ZoneId, dayStartHour: Int): YearMonth {
        val minimum = YearMonth.from(today).minusMonths(MIN_MONTHS - 1L)
        val covered = coverageStart?.let { YearMonth.from(ReportingDay.dateOf(it, zone, dayStartHour)) } ?: minimum
        return minOf(minimum, covered)
    }

    fun build(
        today: LocalDate,
        firstMonth: YearMonth,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        layers: Layers,
    ): CalendarView {
        val months = generateSequence(firstMonth) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(today) }.toList()
        val days = HashMap<LocalDate, DaySummary>()
        var date = firstMonth.atDay(1)
        while (!date.isAfter(today)) {
            val view = DayTimeline.build(date, zone, config, now, coverageStart, layers, emptyList())
            days[date] = DaySummary(
                date = date,
                dayMs = view.window.durationMs,
                segments = view.totals.sortedBy { it.first.ordinal },
                unknownMs = view.unknownMs,
                bands = view.wakingBands,
            )
            date = date.plusDays(1)
        }
        return CalendarView(today, months, days)
    }
}
