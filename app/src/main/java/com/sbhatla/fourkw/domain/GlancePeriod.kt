package com.sbhatla.fourkw.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class GlanceScale { DAY, WEEK, MONTH, YEAR, RANGE }

/** Reporting days [start]..[end], both inclusive. */
data class GlancePeriod(val scale: GlanceScale, val start: LocalDate, val end: LocalDate) {
    init { require(!end.isBefore(start)) }

    /** Number of reporting days in the period, inclusive. */
    val days: Int get() = (ChronoUnit.DAYS.between(start, end) + 1).toInt()

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    /**
     * The period [steps] periods later (negative = earlier), same shape:
     * DAY ±1 day, WEEK ±7 days, MONTH whole calendar months, YEAR whole years,
     * RANGE moves by its own length (`days`) and keeps it.
     */
    fun shift(steps: Int): GlancePeriod = when (scale) {
        GlanceScale.DAY -> GlancePeriod(scale, start.plusDays(steps.toLong()), end.plusDays(steps.toLong()))
        GlanceScale.WEEK -> GlancePeriod(scale, start.plusWeeks(steps.toLong()), end.plusWeeks(steps.toLong()))
        GlanceScale.MONTH -> start.plusMonths(steps.toLong()).withDayOfMonth(1).let { GlancePeriod(scale, it, it.with(TemporalAdjusters.lastDayOfMonth())) }
        GlanceScale.YEAR -> start.plusYears(steps.toLong()).withDayOfYear(1).let { GlancePeriod(scale, it, it.with(TemporalAdjusters.lastDayOfYear())) }
        GlanceScale.RANGE -> (days.toLong() * steps).let { GlancePeriod(scale, start.plusDays(it), end.plusDays(it)) }
    }

    companion object {
        /**
         * The DAY / WEEK / MONTH / YEAR period containing [anchor]. A week starts on [firstDayOfWeek],
         * with the same lead as the Timeline grid: (anchor.dayOfWeek.value - firstDayOfWeek.value + 7) % 7.
         * Not for RANGE (throws IllegalArgumentException).
         */
        fun of(scale: GlanceScale, anchor: LocalDate, firstDayOfWeek: DayOfWeek): GlancePeriod = when (scale) {
            GlanceScale.DAY -> GlancePeriod(scale, anchor, anchor)
            GlanceScale.WEEK -> {
                val start = anchor.minusDays(((anchor.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())
                GlancePeriod(scale, start, start.plusDays(6))
            }
            GlanceScale.MONTH -> GlancePeriod(scale, anchor.withDayOfMonth(1), anchor.with(TemporalAdjusters.lastDayOfMonth()))
            GlanceScale.YEAR -> GlancePeriod(scale, anchor.withDayOfYear(1), anchor.with(TemporalAdjusters.lastDayOfYear()))
            GlanceScale.RANGE -> throw IllegalArgumentException("A RANGE is picked, not derived from one date")
        }

        /** A RANGE from two picked dates, in either order, each clamped into [bounds]. */
        fun range(a: LocalDate, b: LocalDate, bounds: GlanceBounds): GlancePeriod {
            val x = bounds.clamp(a)
            val y = bounds.clamp(b)
            return if (x.isAfter(y)) GlancePeriod(GlanceScale.RANGE, y, x) else GlancePeriod(GlanceScale.RANGE, x, y)
        }
    }
}

/**
 * What can be looked at: [first] is the reporting day tracking began (coverage start), or [today]
 * when nothing was ever observed; [today] is the current reporting day (04:00 rule), never the calendar date.
 */
data class GlanceBounds(val first: LocalDate, val today: LocalDate) {
    fun clamp(date: LocalDate): LocalDate = date.coerceIn(first, today)

    /** Whether [period].shift(steps) still overlaps [first]..[today]; drives prev/next enabled state. */
    fun canShift(period: GlancePeriod, steps: Int): Boolean =
        period.shift(steps).let { !it.end.isBefore(first) && !it.start.isAfter(today) }
}
