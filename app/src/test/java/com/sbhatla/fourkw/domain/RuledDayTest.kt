package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RuledDayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 20)

    private fun at(hour: Int, minute: Int = 0, day: Int = 20): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun block(from: Long, to: Long, category: Category, label: String = category.label, source: BlockSource = BlockSource.MANUAL) =
        Block(Interval(from, to), category, source, label)

    /** A day observed from 04:00 until [now], with the given primary blocks, phone use and questions. */
    private fun day(now: Long, life: List<Block>, phone: List<Interval> = emptyList(), gaps: List<GapInfo> = emptyList()): DayView {
        val window = ReportingDay.bounds(date, zone, 4)
        val until = now.coerceAtMost(window.end)
        return DayView(date, window, window.start, until, life, phone, gaps, emptyList(), 0)
    }

    @Test
    fun `each line takes the category that holds most of its quarter hour, and labels carry exact times`() {
        val view = day(
            now = at(19),
            life = listOf(
                block(at(4), at(17, 35), Category.WORK),
                block(at(17, 35), at(18, 50), Category.EXERCISE, "Gym", BlockSource.LOCATION),
                block(at(18, 50), at(19), Category.MEALS),
            ),
        )
        val slices = RuledDay.slices(view)
        assertEquals(60, slices.size)
        // 17:30–17:45 is 5 min work, 10 min gym: gym wins the line.
        val line1730 = slices.first { it.interval.start == at(17, 30) }
        assertEquals(Category.EXERCISE, line1730.category)
        assertTrue(line1730.runStart)
        // The run's label shows the block's real start, not the rounded line.
        assertEquals(Interval(at(17, 35), at(18, 50)), line1730.run)
        val runLines = slices.filter { it.runId == line1730.runId }
        assertEquals(listOf(at(17, 30), at(17, 45), at(18), at(18, 15), at(18, 30)), runLines.map { it.interval.start })
        assertTrue(runLines.last().runEnd)
    }

    @Test
    fun `a pending question outranks what is underneath and unexplained time is unknown`() {
        val view = day(
            now = at(20),
            life = listOf(block(at(4), at(18), Category.WORK)),
            gaps = listOf(GapInfo(7, Interval(at(18, 45), at(19, 30)))),
        )
        val slices = RuledDay.slices(view)
        assertEquals(SliceKind.UNKNOWN, slices.first { it.interval.start == at(18) }.kind)
        val pending = slices.filter { it.kind == SliceKind.PENDING }
        assertEquals(listOf(at(18, 45), at(19), at(19, 15)), pending.map { it.interval.start })
        assertEquals(Interval(at(18, 45), at(19, 30)), pending.first().run)
        assertEquals(7L, pending.first().gap!!.id)
    }

    @Test
    fun `today ends at now with a partial line and an ongoing run`() {
        val view = day(
            now = at(21, 40),
            life = listOf(block(at(4), at(19, 30), Category.WORK), block(at(19, 30), at(21, 40), Category.SOCIAL, source = BlockSource.LOCATION)),
            phone = listOf(Interval(at(21), at(21, 10))),
        )
        val slices = RuledDay.slices(view)
        val last = slices.last()
        assertEquals(Interval(at(21, 30), at(21, 40)), last.interval)
        assertTrue(last.ongoing)
        assertFalse(slices.first().ongoing)
        assertEquals(10 * MINUTE, slices.first { it.interval.start == at(21) }.phoneMs)
    }

    @Test
    fun `the first line starts when tracking did, so filling it never claims unobserved time`() {
        val window = ReportingDay.bounds(date, zone, 4)
        val view = DayView(date, window, at(16, 1), at(16, 49), emptyList(), emptyList(), emptyList(), emptyList(), 48 * MINUTE)
        val slices = RuledDay.slices(view)
        assertEquals(Interval(at(16, 1), at(16, 15)), slices.first().interval)
        assertEquals(Interval(at(16, 1), at(16, 49)), slices.first().run)
    }

    @Test
    fun `calendar bands keep waking time in order and leave sleep out`() {
        val view = day(
            now = at(4, day = 21),
            life = listOf(
                block(at(4), at(7, 30), Category.SLEEP, source = BlockSource.SLEEP),
                block(at(7, 30), at(12), Category.WORK),
                block(at(13), at(23), Category.SOCIAL),
                block(at(23), at(4, day = 21), Category.SLEEP, source = BlockSource.SLEEP),
            ),
        )
        assertEquals(
            listOf(Band(Category.WORK, 270 * MINUTE), Band(null, 60 * MINUTE), Band(Category.SOCIAL, 600 * MINUTE)),
            view.wakingBands,
        )
    }
}
