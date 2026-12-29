package com.sbhatla.fourkw.domain

import java.time.LocalDate
import java.time.ZoneId

/** Stable identity of a row, independent of labels, colours and order. */
sealed interface GlanceKey {
    /** Keys whose row expands to an instance list. */
    sealed interface InstancesKey : GlanceKey

    data class CategoryKey(val categoryId: String) : GlanceKey
    /** [subcategoryId] null = the category alone (no subcategory). */
    data class GroupKey(val categoryId: String, val subcategoryId: String?) : InstancesKey
    data object UnknownKey : InstancesKey
}

/** One stretch of waking time inside one reporting day. Unknown stretches have the same shape, with nulls. */
data class GlanceInstance(
    /** Reporting day the stretch belongs to; opening it in the Timeline is selectDate(date). */
    val date: LocalDate,
    /** The waking part only; never crosses the reporting day or its waking edges. */
    val interval: Interval,
    /** null = unknown (observed but unexplained). */
    val category: Category?,
    val subcategory: Subcategory?,
    /** Where it came from; null for unknown. */
    val source: BlockSource?,
    /**
     * The name the Timeline would show when it says more than the (sub)category name, else null:
     * LOCATION → place name / "Out" / "Away from home"; MANUAL → the owner's note (or a kept inferred name);
     * PHONE → "Phone"; APP, VACATION → null (they only repeat the subcategory / category name).
     */
    val label: String?,
    /** The day is today and the stretch runs up to now (it is still growing). */
    val ongoing: Boolean,
) {
    val ms: Long get() = interval.durationMs
}

/**
 * A typical full day for one row (section 2.8): daily totals over the period's full days, a day
 * without the row counting as zero. Null wherever the period has no full day.
 */
data class PerDay(
    val meanMs: Long,
    val medianMs: Long,
    /** Full days on which the row has any time. */
    val daysWith: Int,
    /** Full days in the period (= GlanceStats.fullDays), the denominator of [meanMs]. */
    val days: Int,
)

/** A subcategory of a category, or the category alone ([subcategory] null), over the period. */
data class GlanceGroup(
    val key: GlanceKey.GroupKey,
    val category: Category,
    val subcategory: Subcategory?,
    val ms: Long,
    val perDay: PerDay?,
    /** Chronological (date, then start), random-access; window it with subList, never rebuild it. */
    val instances: List<GlanceInstance>,
) {
    val instanceCount: Int get() = instances.size
}

data class GlanceCategory(
    val key: GlanceKey.CategoryKey,
    val category: Category,
    val ms: Long,
    val perDay: PerDay?,
    /** Largest first; ties: subcategory position, the category-alone group last. */
    val groups: List<GlanceGroup>,
) {
    val instanceCount: Int get() = groups.sumOf { it.instanceCount }

    /** The only group is "no subcategory": the row expands straight to its instances. */
    val ungroupedOnly: Boolean get() = groups.size == 1 && groups[0].subcategory == null
}

data class GlanceUnknown(
    val ms: Long,
    val perDay: PerDay?,
    /** Chronological, random-access. */
    val instances: List<GlanceInstance>,
) {
    val key: GlanceKey.UnknownKey get() = GlanceKey.UnknownKey
    val instanceCount: Int get() = instances.size
}

data class GlanceStats(
    val daysInPeriod: Int,
    /** Days of the period up to and including today. */
    val daysElapsed: Int,
    /** Days with any observed time (on or after coverage start, up to now). Today counts once it has begun. */
    val daysObserved: Int,
    /** daysInPeriod - daysObserved: before tracking began, or still ahead. Never part of the pie. */
    val daysNotCollected: Int,
    /** Days with any known (categorised) waking time. */
    val daysRecorded: Int,
    val includesToday: Boolean,
    /** Observed days covering their whole reporting day: the days a typical day is taken over (section 2.8). */
    val fullDays: Int,
    /** The observed day on which tracking began partway, when it is in the period; it is not a full day. */
    val partialFirstDay: LocalDate?,
)

data class GlanceView(
    val period: GlancePeriod,
    val today: LocalDate,
    /** Reporting day tracking began; null when nothing was ever observed. */
    val coverageStart: LocalDate?,
    val stats: GlanceStats,
    /** Sum of every category's ms plus unknown ms: waking time over the period, sleep excluded. */
    val wakingMs: Long,
    /** Waking time (categories plus unknown) of a typical full day; null without a full day. */
    val wakingPerDay: PerDay?,
    /** Every category with time in the period, largest first by full period totals; ties by category position. Exclusions never reorder it. */
    val categories: List<GlanceCategory>,
    /** Listed after all categories. */
    val unknown: GlanceUnknown,
) {
    /** O(1) lookup for windowing. */
    val groups: Map<GlanceKey.GroupKey, GlanceGroup> by lazy { categories.flatMap { it.groups }.associateBy { it.key } }

    fun instances(key: GlanceKey.InstancesKey): List<GlanceInstance> = when (key) {
        is GlanceKey.GroupKey -> groups[key]?.instances.orEmpty()
        GlanceKey.UnknownKey -> unknown.instances
    }
}

/** One reporting day's contribution, before it is folded into a period. */
data class GlanceDay(
    val date: LocalDate,
    val observed: Boolean,
    /** Observed for the whole reporting day: not today, and not begun partway by tracking (section 2.8). */
    val full: Boolean,
    /** Known and unknown stretches of the day's waking hours, chronological, disjoint, sleep left out. */
    val instances: List<GlanceInstance>,
)

/** Rows left out of the pie this session. Unknown can be left out like any category. */
data class GlanceExclusions(val categoryIds: Set<String> = emptySet(), val unknown: Boolean = false) {
    /** A group is left out with its category. */
    fun excludes(key: GlanceKey): Boolean = when (key) {
        is GlanceKey.CategoryKey -> key.categoryId in categoryIds
        is GlanceKey.GroupKey -> key.categoryId in categoryIds
        GlanceKey.UnknownKey -> unknown
    }

    /** CategoryKey or UnknownKey; GroupKey is ignored. */
    fun toggle(key: GlanceKey): GlanceExclusions = when (key) {
        is GlanceKey.CategoryKey -> copy(categoryIds = if (key.categoryId in categoryIds) categoryIds - key.categoryId else categoryIds + key.categoryId)
        is GlanceKey.GroupKey -> this
        GlanceKey.UnknownKey -> copy(unknown = !unknown)
    }
}

enum class GlanceEmpty {
    /** No day of the period was observed (before tracking began). */
    NOT_COLLECTED,
    /** Observed, but no waking time yet (e.g. today just after 04:00). */
    NOTHING_RECORDED,
    /** There is waking time, but every row that has some is excluded. */
    ALL_EXCLUDED,
}

/** One pie slice. [key] is a CategoryKey or UnknownKey. */
data class GlanceShare(
    val key: GlanceKey,
    val category: Category?,
    val ms: Long,
    /** ms / totalMs, exact; use it for arc sweeps. */
    val fraction: Double,
    /** Whole percent by largest remainder; the slices' percents sum to exactly 100. */
    val percent: Int,
) {
    /** Has time but rounds to 0 %: show "<1". */
    val belowOnePercent: Boolean get() = percent == 0
}

data class GlanceShares(
    /** Waking ms over the included rows: the pie's 100 %. */
    val totalMs: Long,
    /** Included rows with time, in list order (categories as in GlanceView.categories, unknown last). */
    val slices: List<GlanceShare>,
    /** Non-null exactly when slices is empty. */
    val empty: GlanceEmpty?,
) {
    /** The share of a row, or null when it is excluded or has no time. */
    fun of(key: GlanceKey): GlanceShare? = slices.firstOrNull { it.key == key }
}

object Glance {
    const val PAGE = 30

    /** One reporting day's waking hours as instances (rules in section 2). */
    fun day(view: DayView, today: LocalDate): GlanceDay {
        val observed = view.observedUntil > view.observedFrom
        val full = view.date != today && view.observedFrom == view.window.start && view.observedUntil == view.window.end
        val ongoingAt = if (view.isToday) view.observedUntil else null
        val waking = view.waking
        val out = ArrayList<GlanceInstance>()
        fun unknown(start: Long, end: Long) {
            out += GlanceInstance(view.date, Interval(start, end), null, null, null, null, ongoing = end == ongoingAt)
        }
        var cursor = waking.start
        for (block in view.life) {
            val part = block.interval.intersect(waking) ?: continue
            if (part.start > cursor) unknown(cursor, part.start)
            if (block.category.id != Builtin.SLEEP) {
                val subcategory = block.subcategory?.takeIf { it.category == block.category }
                val label = block.label.takeIf { it != block.defaultLabel }
                val last = out.lastOrNull()
                if (last != null && last.category == block.category && last.interval.end == part.start &&
                    last.subcategory == subcategory && last.source == block.source && last.label == label
                ) {
                    out[out.lastIndex] = last.copy(interval = Interval(last.interval.start, part.end), ongoing = part.end == ongoingAt)
                } else {
                    out += GlanceInstance(view.date, part, block.category, subcategory, block.source, label, ongoing = part.end == ongoingAt)
                }
            }
            cursor = maxOf(cursor, part.end)
        }
        if (waking.end > cursor) unknown(cursor, waking.end)
        return GlanceDay(view.date, observed, full, out)
    }

    /**
     * DayViews for every observable day of [period] (coverage start..today), built lazily one day
     * at a time from [source]; the caller may check for cancellation between elements.
     */
    fun days(
        period: GlancePeriod,
        today: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        source: DaySource,
        wakeOverrides: Map<LocalDate, Long>,
    ): Sequence<GlanceDay> {
        coverageStart ?: return emptySequence()
        val first = maxOf(period.start, ReportingDay.dateOf(coverageStart, zone, config.dayStartHour))
        val last = minOf(period.end, today)
        if (first.isAfter(last)) return emptySequence()
        return generateSequence(first) { d -> d.plusDays(1).takeIf { !it.isAfter(last) } }.map { date ->
            day(DayTimeline.build(date, zone, config, now, coverageStart, source, emptyList(), wakeOverrides[date]), today)
        }
    }

    /** Folds days (any order, each date at most once) into the period's tree. */
    fun assemble(period: GlancePeriod, today: LocalDate, coverageStart: LocalDate?, days: List<GlanceDay>): GlanceView {
        val inPeriod = days.filter { it.date in period }.sortedBy { it.date }
        val fullIndex = HashMap<LocalDate, Int>()
        inPeriod.filter { it.full }.forEach { fullIndex[it.date] = fullIndex.size }
        val n = fullIndex.size

        val groups = LinkedHashMap<GlanceKey.GroupKey, GroupAcc>()
        val unknown = RowAcc(n)
        var daysRecorded = 0
        // Days are in date order and each day's instances are chronological, so every list comes out sorted.
        for (day in inPeriod) {
            val dayIndex = fullIndex[day.date]
            var recorded = false
            for (instance in day.instances) {
                val category = instance.category
                val acc = if (category == null) {
                    unknown
                } else {
                    recorded = true
                    groups.getOrPut(GlanceKey.GroupKey(category.id, instance.subcategory?.id)) { GroupAcc(category, instance.subcategory, n) }
                }
                acc.instances += instance
                acc.ms += instance.ms
                if (dayIndex != null) acc.daily[dayIndex] += instance.ms
            }
            if (recorded) daysRecorded++
        }

        val categories = groups.entries.groupBy { it.key.categoryId }.map { (id, entries) ->
            val category = entries.first().value.category
            val daily = LongArray(n)
            val glanceGroups = entries.map { (key, acc) ->
                for (i in 0 until n) daily[i] += acc.daily[i]
                GlanceGroup(key, acc.category, acc.subcategory, acc.ms, perDay(acc.daily), acc.instances)
            }.sortedWith(
                compareByDescending<GlanceGroup> { it.ms }
                    .thenBy { it.subcategory == null }
                    .thenBy { it.subcategory?.position ?: 0 }
                    .thenBy { it.subcategory?.id.orEmpty() },
            )
            GlanceCategory(GlanceKey.CategoryKey(id), category, glanceGroups.sumOf { it.ms }, perDay(daily), glanceGroups)
        }.sortedWith(compareByDescending<GlanceCategory> { it.ms }.thenBy { it.category.position }.thenBy { it.category.id })

        val waking = unknown.daily.copyOf()
        for (acc in groups.values) for (i in 0 until n) waking[i] += acc.daily[i]

        val daysInPeriod = period.days
        val daysElapsed = if (today.isBefore(period.start)) 0 else GlancePeriod(period.scale, period.start, minOf(today, period.end)).days
        val daysObserved = inPeriod.count { it.observed }
        val firstDay = coverageStart?.let { c -> inPeriod.firstOrNull { it.date == c } }
        return GlanceView(
            period = period,
            today = today,
            coverageStart = coverageStart,
            stats = GlanceStats(
                daysInPeriod = daysInPeriod,
                daysElapsed = daysElapsed,
                daysObserved = daysObserved,
                daysNotCollected = daysInPeriod - daysObserved,
                daysRecorded = daysRecorded,
                includesToday = today in period,
                fullDays = n,
                partialFirstDay = firstDay?.takeIf { it.observed && !it.full && it.date != today }?.date,
            ),
            wakingMs = categories.sumOf { it.ms } + unknown.ms,
            wakingPerDay = perDay(waking),
            categories = categories,
            unknown = GlanceUnknown(unknown.ms, perDay(unknown.daily), unknown.instances),
        )
    }

    /** assemble(days(...).toList()): the one-call form used by tests. */
    fun build(
        period: GlancePeriod,
        today: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        source: DaySource,
        wakeOverrides: Map<LocalDate, Long>,
    ): GlanceView = assemble(
        period,
        today,
        coverageStart?.let { ReportingDay.dateOf(it, zone, config.dayStartHour) },
        days(period, today, zone, config, now, coverageStart, source, wakeOverrides).toList(),
    )

    /** The pie over what is still included (section 3). Pure; never re-queries. */
    fun shares(view: GlanceView, exclusions: GlanceExclusions): GlanceShares {
        val rows = ArrayList<Triple<GlanceKey, Category?, Long>>(view.categories.size + 1)
        for (c in view.categories) if (c.ms > 0 && !exclusions.excludes(c.key)) rows += Triple(c.key, c.category, c.ms)
        if (view.unknown.ms > 0 && !exclusions.unknown) rows += Triple(GlanceKey.UnknownKey, null, view.unknown.ms)
        if (rows.isEmpty()) {
            val empty = when {
                view.stats.daysObserved == 0 -> GlanceEmpty.NOT_COLLECTED
                view.wakingMs == 0L -> GlanceEmpty.NOTHING_RECORDED
                else -> GlanceEmpty.ALL_EXCLUDED
            }
            return GlanceShares(0, emptyList(), empty)
        }
        val total = rows.sumOf { it.third }
        val percents = percents(rows.map { it.third })
        return GlanceShares(
            totalMs = total,
            slices = rows.mapIndexed { i, (key, category, ms) -> GlanceShare(key, category, ms, ms.toDouble() / total, percents[i]) },
            empty = null,
        )
    }

    /** Whole percents of [values] by largest remainder, summing to 100 when any value is > 0 (all 0 otherwise). */
    fun percents(values: List<Long>): List<Int> {
        val total = values.sum()
        if (total <= 0) return List(values.size) { 0 }
        val out = IntArray(values.size) { (values[it] * 100 / total).toInt() }
        val left = 100 - out.sum()
        values.indices
            .sortedWith(compareByDescending<Int> { values[it] * 100 % total }.thenByDescending { values[it] }.thenBy { it })
            .take(left)
            .forEach { out[it]++ }
        return out.asList()
    }

    /** Mean and median of one row's [daily] totals, one entry per full day, zeros included; null when empty. */
    fun perDay(daily: LongArray): PerDay? {
        val n = daily.size
        if (n == 0) return null
        val sorted = daily.sortedArray()
        val median = if (n % 2 == 1) sorted[n / 2] else halfUp(sorted[n / 2 - 1] + sorted[n / 2], 2)
        return PerDay(meanMs = halfUp(daily.sum(), n.toLong()), medianMs = median, daysWith = daily.count { it > 0 }, days = n)
    }

    /** [sum] / [n] rounded half up, for non-negative sums. */
    private fun halfUp(sum: Long, n: Long): Long = (sum + n / 2) / n
}

/** One row being folded: its instances, total, and per-full-day totals. */
private open class RowAcc(n: Int) {
    val instances = ArrayList<GlanceInstance>()
    var ms = 0L
    val daily = LongArray(n)
}

private class GroupAcc(val category: Category, val subcategory: Subcategory?, n: Int) : RowAcc(n)
