package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class WakingDayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()
    private val date = LocalDate.of(2026, 12, 20)

    private fun at(hour: Int, minute: Int = 0, day: Int = 20): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    /** Asleep 23:00 → 07:30, a short look at 07:30, back on the phone 12:00 → 23:30, asleep again until 08:00. */
    private val night = listOf(
        PhoneSignal(at(20, 0, day = 19), PhoneEventType.TRACKING_STARTED),
        PhoneSignal(at(23, 0, day = 19), PhoneEventType.SCREEN_OFF),
        PhoneSignal(at(7, 30), PhoneEventType.UNLOCK),
        PhoneSignal(at(7, 40), PhoneEventType.SCREEN_OFF),
        PhoneSignal(at(12), PhoneEventType.UNLOCK),
        PhoneSignal(at(23, 30), PhoneEventType.SCREEN_OFF),
        PhoneSignal(at(8, 0, day = 21), PhoneEventType.UNLOCK),
    )

    private fun build(signals: List<PhoneSignal>, now: Long, wake: Long? = null): DayView {
        val layers = Layers.derive(Catalog.DEFAULT, config, zone, now, signals, emptyList(), emptyList(), emptyList(), emptyList())
        return DayTimeline.build(date, zone, config, now, signals.first().at, layers, emptyList(), wake)
    }

    @Test
    fun `the day runs from waking up to falling asleep and sleep is left out of the shares`() {
        val day = build(night, now = at(10, 0, day = 21))
        assertEquals(Interval(at(7, 30), at(23, 30)), day.waking)
        assertFalse(day.wakeEdited)
        assertEquals(listOf(Cat.SCREEN), day.wakingTotals.map { it.first })
        assertEquals(10 * MINUTE + 11 * HOUR + 30 * MINUTE, day.wakingTotals.single().second)
        assertEquals(4 * HOUR + 20 * MINUTE, day.wakingUnknownMs)
        // Sleep is still there, just not inside the waking hours.
        assertTrue(day.totals.any { it.first == Cat.SLEEP })

        val slices = RuledDay.slices(day, RuledDay.shown(day, wholeDay = false))
        assertEquals(at(7, 30), slices.first().interval.start)
        assertEquals(at(23, 30), slices.last().interval.end)
        assertTrue(slices.none { it.category == Cat.SLEEP })
    }

    @Test
    fun `waking earlier than the first unlock ends the sleep there and the gap is unknown`() {
        val day = build(night, now = at(10, 0, day = 21), wake = at(6))
        assertTrue(day.wakeEdited)
        assertEquals(at(7, 30), day.detectedWake)
        assertEquals(Interval(at(6), at(23, 30)), day.waking)
        assertEquals(Interval(at(4), at(6)), day.life.first { it.category == Cat.SLEEP }.interval)
        assertEquals(90 * MINUTE + 4 * HOUR + 20 * MINUTE, day.wakingUnknownMs)
    }

    @Test
    fun `a later wake-up time starts the day later`() {
        val day = build(night, now = at(10, 0, day = 21), wake = at(9))
        assertEquals(Interval(at(9), at(23, 30)), day.waking)
        assertEquals(11 * HOUR + 30 * MINUTE, day.wakingTotals.single().second)
        assertEquals(3 * HOUR, day.wakingUnknownMs)
    }

    @Test
    fun `without a night's sleep the day starts at the first unlock`() {
        val signals = listOf(
            PhoneSignal(at(10), PhoneEventType.TRACKING_STARTED),
            PhoneSignal(at(10, 30), PhoneEventType.UNLOCK),
            PhoneSignal(at(11), PhoneEventType.SCREEN_OFF),
        )
        val day = build(signals, now = at(12))
        assertEquals(Interval(at(10, 30), at(12)), day.waking)
    }
}
