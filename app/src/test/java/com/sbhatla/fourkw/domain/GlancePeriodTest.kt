package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class GlancePeriodTest {
    private fun dec(day: Int): LocalDate = LocalDate.of(2026, 12, day)

    private val bounds = GlanceBounds(dec(20), dec(29))

    @Test
    fun `a week starts on the locale's first day and runs seven days`() {
        val monday = GlancePeriod.of(GlanceScale.WEEK, dec(23), DayOfWeek.MONDAY)
        assertEquals(GlancePeriod(GlanceScale.WEEK, dec(21), dec(27)), monday)
        assertEquals(GlancePeriod(GlanceScale.WEEK, dec(20), dec(26)), GlancePeriod.of(GlanceScale.WEEK, dec(23), DayOfWeek.SUNDAY))
        assertEquals(7, monday.days)
        // The first day itself starts its week.
        assertEquals(monday, GlancePeriod.of(GlanceScale.WEEK, dec(21), DayOfWeek.MONDAY))
    }

    @Test
    fun `months and years are whole calendar months and years`() {
        assertEquals(GlancePeriod(GlanceScale.MONTH, dec(1), dec(31)), GlancePeriod.of(GlanceScale.MONTH, dec(29), DayOfWeek.MONDAY))
        assertEquals(29, GlancePeriod.of(GlanceScale.MONTH, LocalDate.of(2028, 2, 10), DayOfWeek.MONDAY).days)
        assertEquals(
            GlancePeriod(GlanceScale.YEAR, LocalDate.of(2026, 1, 1), dec(31)),
            GlancePeriod.of(GlanceScale.YEAR, dec(29), DayOfWeek.MONDAY),
        )
        assertEquals(GlancePeriod(GlanceScale.DAY, dec(29), dec(29)), GlancePeriod.of(GlanceScale.DAY, dec(29), DayOfWeek.MONDAY))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a range is never derived from one date`() {
        GlancePeriod.of(GlanceScale.RANGE, dec(29), DayOfWeek.MONDAY)
    }

    @Test
    fun `stepping keeps the shape, and a range moves by its own length`() {
        val january = GlancePeriod.of(GlanceScale.MONTH, LocalDate.of(2028, 1, 31), DayOfWeek.MONDAY)
        assertEquals(GlancePeriod(GlanceScale.MONTH, LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29)), january.shift(1))
        assertEquals(GlancePeriod(GlanceScale.MONTH, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)), january.shift(-11))

        val week = GlancePeriod(GlanceScale.WEEK, dec(21), dec(27))
        assertEquals(GlancePeriod(GlanceScale.WEEK, dec(14), dec(20)), week.shift(-1))

        val range = GlancePeriod(GlanceScale.RANGE, dec(1), dec(10))
        assertEquals(GlancePeriod(GlanceScale.RANGE, dec(11), dec(20)), range.shift(1))
        assertEquals(GlancePeriod(GlanceScale.RANGE, LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 30)), range.shift(-1))

        assertEquals(GlancePeriod(GlanceScale.YEAR, LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31)), GlancePeriod.of(GlanceScale.YEAR, dec(29), DayOfWeek.MONDAY).shift(-1))
    }

    @Test
    fun `stepping stops before tracking began and after today`() {
        val week = GlancePeriod(GlanceScale.WEEK, dec(21), dec(27))
        assertTrue(bounds.canShift(week, -1))
        assertFalse(bounds.canShift(week.shift(-1), -1))
        val current = GlancePeriod.of(GlanceScale.WEEK, dec(29), DayOfWeek.MONDAY)
        assertFalse(bounds.canShift(current, 1))
        assertTrue(bounds.canShift(current, -1))
    }

    @Test
    fun `a picked range is put in order and kept within coverage and today`() {
        assertEquals(GlancePeriod(GlanceScale.RANGE, dec(20), dec(29)), GlancePeriod.range(dec(31), dec(15), bounds))
        assertEquals(GlancePeriod(GlanceScale.RANGE, dec(22), dec(24)), GlancePeriod.range(dec(24), dec(22), bounds))
        assertTrue(dec(24) in GlancePeriod(GlanceScale.RANGE, dec(22), dec(24)))
        assertFalse(dec(25) in GlancePeriod(GlanceScale.RANGE, dec(22), dec(24)))
    }
}
