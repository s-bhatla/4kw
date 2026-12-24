package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

class CalendarTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun layers(now: Long, signals: List<PhoneSignal>, manual: List<Block> = emptyList()) =
        Layers.derive(Catalog.DEFAULT, config, zone, now, signals, emptyList(), emptyList(), manual, emptyList())

    @Test
    fun `time before tracking began is not collected, not unknown`() {
        val start = at(20, 15)
        val now = at(20, 16)
        val signals = listOf(PhoneSignal(start, PhoneEventType.TRACKING_STARTED))
        val view = DayTimeline.build(LocalDate.of(2026, 12, 20), zone, config, now, start, layers(now, signals), emptyList(), null)
        assertEquals(start, view.observedFrom)
        assertEquals(HOUR, view.unknownMs)
    }

    @Test
    fun `day strip adds up to the whole day and skips the future`() {
        val start = at(18, 10)
        val now = at(20, 10)
        val signals = listOf(
            PhoneSignal(start, PhoneEventType.TRACKING_STARTED),
            PhoneSignal(at(18, 23), PhoneEventType.SCREEN_OFF),
            PhoneSignal(at(19, 7), PhoneEventType.UNLOCK),
        )
        val manual = listOf(Block(Interval(at(19, 9), at(19, 17)), Cat.WORK, BlockSource.MANUAL, "Work"))
        val calendar = Calendar.build(
            today = LocalDate.of(2026, 12, 20),
            firstMonth = YearMonth.of(2026, 12),
            zone = zone,
            config = config,
            now = now,
            coverageStart = start,
            source = layers(now, signals, manual),
            wakeOverrides = emptyMap(),
        )

        val day19 = calendar.days.getValue(LocalDate.of(2026, 12, 19))
        // 19 Dec 04:00 → 20 Dec 04:00: sleep 04:00–07:00, work 09:00–17:00, phone use 07:00–09:00 and 17:00–04:00.
        assertEquals(listOf(Cat.WORK, Cat.SLEEP, Cat.SCREEN), day19.segments.map { it.first })
        assertEquals(8 * HOUR, day19.segments.first { it.first == Cat.WORK }.second)
        assertEquals(day19.dayMs, day19.segments.sumOf { it.second } + day19.unknownMs + day19.notCollectedMs)
        assertEquals(0L, day19.notCollectedMs)

        val day18 = calendar.days.getValue(LocalDate.of(2026, 12, 18))
        assertEquals(6 * HOUR, day18.notCollectedMs) // 04:00–10:00, before tracking began

        val today = calendar.days.getValue(LocalDate.of(2026, 12, 20))
        assertEquals(18 * HOUR, today.notCollectedMs) // 10:00 → 04:00 tomorrow is still ahead
        assertNull(calendar.days[LocalDate.of(2026, 12, 21)])
    }

    @Test
    fun `calendar always spans at least three months and reaches back to the first observation`() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(YearMonth.of(2026, 10), Calendar.firstMonth(today, null, zone, 4))
        assertEquals(YearMonth.of(2026, 10), Calendar.firstMonth(today, at(19, 12), zone, 4))
        val longAgo = LocalDateTime.of(2026, 3, 2, 12, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(YearMonth.of(2026, 3), Calendar.firstMonth(today, longAgo, zone, 4))
        val view = Calendar.build(today, YearMonth.of(2026, 10), zone, config, at(20, 12), null, layers(at(20, 12), emptyList()), emptyMap())
        assertEquals(3, view.months.size)
        assertTrue(view.days.values.all { it.segments.isEmpty() && it.unknownMs == 0L })
    }
}
