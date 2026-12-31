package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class StoredTimelineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()
    private val date = LocalDate.of(2026, 12, 20)

    private fun at(hour: Int, minute: Int = 0, day: Int = 20): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    /** Asleep 23:00 → 07:30, then on the phone 07:30 → 08:00. */
    private val signals = listOf(
        PhoneSignal(at(20, 0, day = 19), PhoneEventType.TRACKING_STARTED),
        PhoneSignal(at(23, 0, day = 19), PhoneEventType.SCREEN_OFF),
        PhoneSignal(at(7, 30), PhoneEventType.UNLOCK),
        PhoneSignal(at(8), PhoneEventType.SCREEN_OFF),
    )

    private fun layers(now: Long, manual: List<Block> = emptyList(), cleared: List<Interval> = emptyList()) =
        Layers.derive(Catalog.DEFAULT, config, zone, now, signals, emptyList(), emptyList(), manual, emptyList(), cleared)

    @Test
    fun `time the owner cleared stays unknown even where sleep was inferred`() {
        val life = layers(at(9), cleared = listOf(Interval(at(6, 30), at(7, 30)))).resolve(Interval(at(4), at(9)))
        assertEquals(
            listOf(Interval(at(4), at(6, 30)) to Cat.SLEEP, Interval(at(7, 30), at(8)) to Cat.SCREEN),
            life.map { it.interval to it.category },
        )
    }

    @Test
    fun `a stored day is exactly its entries, and its stored first unlock starts it when no sleep says otherwise`() {
        val stored = StoredTimeline(
            entries = listOf(Block(Interval(at(10), at(12)), Cat.WORK, BlockSource.MANUAL, "Work")),
            phone = emptyList(),
            firstUnlocks = listOf(at(9, 45)),
        )
        val day = DayTimeline.build(date, zone, config, now = at(12, day = 22), coverageStart = at(20, 0, day = 19), stored, emptyList(), null)
        assertEquals(listOf(Interval(at(10), at(12))), day.life.map { it.interval })
        assertEquals(at(9, 45), day.waking.start)
        // Everything else in the day is unknown: nothing is inferred for a stored day.
        assertEquals(day.window.durationMs - 2 * HOUR, day.unknownMs)
    }

    @Test
    fun `the calendar reads stored days before the boundary and infers the rest`() {
        val boundary = ReportingDay.bounds(date, zone, config.dayStartHour).start
        val stored = StoredTimeline(listOf(Block(Interval(at(10, day = 19), at(11, day = 19)), Cat.HOBBY, BlockSource.MANUAL, "Hobby")), emptyList(), emptyList())
        val source = SplitSource(boundary, stored, layers(at(9)))
        val day19 = ReportingDay.bounds(LocalDate.of(2026, 12, 19), zone, config.dayStartHour)
        assertEquals(listOf(Cat.HOBBY), source.life(day19).map { it.category })
        val day20 = Interval(at(4), at(9))
        assertEquals(listOf(Cat.SLEEP, Cat.SCREEN), source.life(day20).map { it.category })
        assertEquals(at(7, 30), source.firstUnlock(day20))
    }

    @Test
    fun `an entry inside a pending question shows, and only the rest still asks`() {
        val window = ReportingDay.bounds(date, zone, 4)
        val gap = GapInfo(3, Interval(at(14), at(16)))
        val view = DayView(
            date = date, window = window, observedFrom = window.start, observedUntil = at(17), waking = Interval(window.start, at(17)),
            detectedWake = window.start, wakeEdited = false,
            life = listOf(Block(Interval(at(14), at(15)), Cat.HEALTH, BlockSource.MANUAL, "Gym")),
            phoneSessions = emptyList(), pendingGaps = listOf(gap),
            totals = emptyList(), unknownMs = 0, wakingTotals = emptyList(), wakingUnknownMs = 0,
        )
        val slices = RuledDay.slices(view, RuledDay.shown(view, wholeDay = true))
        val lines = slices.filter { it.interval.start >= at(14) && it.interval.end <= at(16) }
        val perHour = (HOUR / RuledDay.SLICE_MS).toInt()
        assertTrue(lines.take(perHour).all { it.kind == SliceKind.LIFE && it.category == Cat.HEALTH })
        assertTrue(lines.drop(perHour).all { it.kind == SliceKind.PENDING })
        assertEquals(Interval(at(15), at(16)), lines[perHour].run)
    }
}
