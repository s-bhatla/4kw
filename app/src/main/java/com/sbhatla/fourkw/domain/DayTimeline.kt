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
            catalog: Catalog,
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
            val sleepCategory = catalog.category(Builtin.SLEEP)
            val sleep = phone.idles.filter { SleepRule.isSleep(it, config, zone) }
                .map { Block(it, sleepCategory, BlockSource.SLEEP, sleepCategory.label) }
            val slots = LocationSlots.derive(fixes, places, config.farAwayKm, config.placeMinDwellMinutes, now)
            fun slotBlock(slot: LocationSlot) =
                Block(slot.interval, slot.category(catalog), BlockSource.LOCATION, slot.label, subcategory = slot.subcategory(catalog))
            val placeBlocks = slots.filter { it.kind == SlotKind.PLACE }.map(::slotBlock)
            val roamingBlocks = slots.filter { it.kind != SlotKind.PLACE }.map(::slotBlock)
            val appBlocks = AppUsage.screenBlocks(apps, phone.sessions, catalog)
            val screen = catalog.category(Builtin.SCREEN)
            val phoneBlocks = phone.sessions.map { Block(it, screen, BlockSource.PHONE, "Phone") }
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
    /**
     * Waking hours: from waking up (the end of the morning's sleep, else the first unlock, unless the
     * owner set it) to going to sleep (the night's sleep reaching the end of the day), within what was observed.
     */
    val waking: Interval,
    /** When the phone says the day began, before any correction by the owner. */
    val detectedWake: Long,
    /** The owner set the wake-up time for this day. */
    val wakeEdited: Boolean,
    val life: List<Block>,
    val phoneSessions: List<Interval>,
    val pendingGaps: List<GapInfo>,
    /** Per-category time over the whole day, largest first. */
    val totals: List<Pair<Category, Long>>,
    /** Observed but unexplained. Time outside [observedFrom, observedUntil) is not collected, not unknown. */
    val unknownMs: Long,
    /** Per-category time within [waking], sleep excluded, largest first. */
    val wakingTotals: List<Pair<Category, Long>>,
    /** Unexplained time within [waking]. */
    val wakingUnknownMs: Long,
) {
    val isToday: Boolean get() = observedUntil in window.start until window.end

    /** Waking time in time order, adjacent stretches merged; unknown stretches have a null category. */
    val wakingBands: List<Band>
        get() {
            val bands = ArrayList<Band>()
            fun add(category: Category?, ms: Long) {
                if (ms <= 0) return
                val last = bands.lastOrNull()
                if (last != null && last.category == category) bands[bands.lastIndex] = Band(category, last.ms + ms) else bands += Band(category, ms)
            }
            var cursor = waking.start
            for (block in life) {
                val part = block.interval.intersect(waking) ?: continue
                add(null, part.start - cursor)
                if (block.category.id != Builtin.SLEEP) add(block.category, part.durationMs)
                cursor = part.end
            }
            add(null, waking.end - cursor)
            return bands
        }

    /** Share of waking time per category, unknown as null, largest first. */
    val wakingShares: List<Pair<Category?, Long>>
        get() = wakingShares(wakingTotals, wakingUnknownMs)
}

fun wakingShares(totals: List<Pair<Category, Long>>, unknownMs: Long): List<Pair<Category?, Long>> =
    (totals + listOf<Pair<Category?, Long>>(null to unknownMs))
        .filter { it.second > 0 }
        .sortedByDescending { it.second }

object DayTimeline {
    /**
     * @param coverageStart first moment anything was ever observed; null when tracking never ran.
     * @param wakeOverride the wake-up time the owner set for this day, if any.
     */
    fun build(
        date: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        layers: Layers,
        pendingGaps: List<GapInfo>,
        wakeOverride: Long?,
    ): DayView {
        val window = ReportingDay.bounds(date, zone, config.dayStartHour)
        val observedUntil = now.coerceIn(window.start, window.end)
        val observedFrom = (coverageStart ?: observedUntil).coerceIn(window.start, observedUntil)
        val visible = Interval(observedFrom, observedUntil)
        val phoneSessions = layers.phone.sessions.mapNotNull { it.intersect(visible) }

        val resolved = layers.resolve(visible)
        val detectedWake = detectWake(resolved, phoneSessions, visible, window)
        val wake = (wakeOverride ?: detectedWake).coerceIn(visible.start, visible.end)
        // Waking up earlier than the phone noticed ends the morning's sleep there; the rest is unknown.
        val life = resolved.map { b ->
            if (b.category.id == Builtin.SLEEP && b.interval.start < wake && b.interval.end > wake) b.copy(interval = Interval(b.interval.start, wake)) else b
        }
        val bedtime = life.lastOrNull { it.category.id == Builtin.SLEEP && it.interval.start >= wake && it.interval.end >= visible.end }?.interval?.start
        val waking = Interval(wake, bedtime ?: visible.end)

        val awake = life.mapNotNull { b -> b.interval.intersect(waking)?.let { b to it.durationMs } }
        return DayView(
            date = date,
            window = window,
            observedFrom = observedFrom,
            observedUntil = observedUntil,
            waking = waking,
            detectedWake = detectedWake,
            wakeEdited = wakeOverride != null,
            life = life,
            phoneSessions = phoneSessions,
            pendingGaps = pendingGaps.filter { it.interval.overlaps(window) },
            totals = totalsOf(life.map { it.category to it.interval.durationMs }),
            unknownMs = visible.durationMs - life.sumOf { it.interval.durationMs },
            wakingTotals = totalsOf(awake.filter { it.first.category.id != Builtin.SLEEP }.map { it.first.category to it.second }),
            wakingUnknownMs = waking.durationMs - awake.sumOf { it.second },
        )
    }

    /** The end of the last sleep that began in the first half of the day; without one, the first unlock. */
    private fun detectWake(life: List<Block>, phoneSessions: List<Interval>, visible: Interval, window: Interval): Long {
        val midday = window.start + window.durationMs / 2
        return life.lastOrNull { it.category.id == Builtin.SLEEP && it.interval.start < midday }?.interval?.end
            ?: phoneSessions.firstOrNull()?.start
            ?: visible.start
    }

    private fun totalsOf(parts: List<Pair<Category, Long>>): List<Pair<Category, Long>> =
        parts.groupBy({ it.first }, { it.second }).map { (c, ms) -> c to ms.sum() }.sortedByDescending { it.second }
}

/** One calendar cell: category composition over the whole day length, and its waking part. */
data class DaySummary(
    val date: LocalDate,
    val dayMs: Long,
    /** Stable category order so strips line up across days. */
    val segments: List<Pair<Category, Long>>,
    val unknownMs: Long,
    /** Waking time in chronological order, for drawing the day as bands. */
    val bands: List<Band>,
    val wakingTotals: List<Pair<Category, Long>>,
    val wakingUnknownMs: Long,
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
        wakeOverrides: Map<LocalDate, Long>,
    ): CalendarView {
        val months = generateSequence(firstMonth) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(today) }.toList()
        val days = HashMap<LocalDate, DaySummary>()
        var date = firstMonth.atDay(1)
        while (!date.isAfter(today)) {
            val view = DayTimeline.build(date, zone, config, now, coverageStart, layers, emptyList(), wakeOverrides[date])
            days[date] = DaySummary(
                date = date,
                dayMs = view.window.durationMs,
                segments = view.totals.sortedBy { it.first.position },
                unknownMs = view.unknownMs,
                bands = view.wakingBands,
                wakingTotals = view.wakingTotals,
                wakingUnknownMs = view.wakingUnknownMs,
            )
            date = date.plusDays(1)
        }
        return CalendarView(today, months, days)
    }
}
