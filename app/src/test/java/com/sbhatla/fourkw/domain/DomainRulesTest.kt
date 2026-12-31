package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class DomainRulesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun signal(at: Long, type: PhoneEventType) = PhoneSignal(at, type)

    // Home at an arbitrary point; offsets in degrees ≈ 111 km per degree latitude.
    private val home = KnownPlace(1, "Home", 12.9716, 77.5946, 150, PlaceKind.HOME, Cat.OTHER)
    private val gym = KnownPlace(2, "Gym", 12.9816, 77.5946, 100, PlaceKind.GYM, Cat.HEALTH, Sub.GYM)

    private fun fixAt(at: Long, place: KnownPlace) = Fix(at, place.lat, place.lon, 20f)

    @Test
    fun `lock-screen peeks do not split an idle period`() {
        val activity = PhoneActivity.derive(
            listOf(
                signal(at(19, 10), PhoneEventType.UNLOCK),
                signal(at(19, 11), PhoneEventType.SCREEN_OFF),
                signal(at(19, 11, 30), PhoneEventType.SCREEN_ON),
                signal(at(19, 11, 31), PhoneEventType.SCREEN_OFF),
                signal(at(19, 12), PhoneEventType.SCREEN_ON),
                signal(at(19, 12, 1), PhoneEventType.UNLOCK),
            ),
            now = null,
        )
        assertEquals(listOf(Interval(at(19, 11), at(19, 12, 1))), activity.idles)
        assertEquals(listOf(Interval(at(19, 10), at(19, 11))), activity.sessions)
    }

    @Test
    fun `tracking restart breaks the idle chain so unobserved time is never a gap`() {
        val activity = PhoneActivity.derive(
            listOf(
                signal(at(19, 10), PhoneEventType.SCREEN_OFF),
                signal(at(19, 12), PhoneEventType.TRACKING_STARTED),
                signal(at(19, 13), PhoneEventType.UNLOCK),
            ),
            now = null,
        )
        assertTrue(activity.idles.isEmpty())
    }

    @Test
    fun `overnight idle across midnight is sleep and evening idle is not`() {
        val night = Interval(at(19, 22, 30), at(20, 7, 15))
        val evening = Interval(at(19, 18), at(19, 22, 30))
        assertTrue(SleepRule.isSleep(night, config, zone))
        assertEquals(false, SleepRule.isSleep(evening, config, zone))
        assertEquals(emptyList<Interval>(), GapDetector.unaccounted(night, config, zone, emptyList()))
    }

    @Test
    fun `idle shorter than threshold never prompts and longer one does`() {
        val short = Interval(at(19, 15), at(19, 15, 29))
        val long = Interval(at(19, 15), at(19, 16, 45))
        assertTrue(GapDetector.unaccounted(short, config, zone, emptyList()).isEmpty())
        assertEquals(listOf(long), GapDetector.unaccounted(long, config, zone, emptyList()))
    }

    @Test
    fun `gym visit covers its part of a gap and a short leftover is dropped`() {
        val idle = Interval(at(19, 17, 40), at(19, 19, 30))
        val fixes = listOf(
            fixAt(at(19, 17, 35), home),
            fixAt(at(19, 18, 0), gym),
            fixAt(at(19, 18, 30), gym),
            fixAt(at(19, 19, 0), gym),
            fixAt(at(19, 19, 20), home),
        )
        val slots = LocationSlots.derive(fixes, listOf(home, gym), farAwayKm = 50, minDwellMinutes = 10, now = at(19, 19, 30))
        assertEquals(1, slots.size)
        assertEquals(Cat.HEALTH, slots.single().category(Catalog.DEFAULT))
        assertEquals(Sub.GYM, slots.single().subcategory(Catalog.DEFAULT))
        assertEquals(Interval(at(19, 18), at(19, 19, 20)), slots.single().interval)
        // 17:40–18:00 (20 min) and 19:20–19:30 (10 min) remain: both under 30 min.
        assertTrue(GapDetector.unaccounted(idle, config, zone, slots.map { it.interval }).isEmpty())
    }

    @Test
    fun `single fix near a place is a pass-by, not a visit`() {
        val fixes = listOf(fixAt(at(19, 17), home), fixAt(at(19, 17, 10), gym), fixAt(at(19, 17, 20), home))
        assertTrue(LocationSlots.derive(fixes, listOf(home, gym), 50, 10, at(19, 18)).isEmpty())
    }

    @Test
    fun `out of home nearby is going out, far away is vacation, without home nothing is inferred`() {
        val nearby = Fix(at(19, 20), home.lat + 0.05, home.lon, 50f)
        val far = Fix(at(19, 20), home.lat + 2.0, home.lon, 50f)
        fun kindOf(fix: Fix, places: List<KnownPlace>) =
            LocationSlots.derive(listOf(fix, fix.copy(at = fix.at + 20 * MINUTE)), places, 50, 10, fix.at + HOUR).map { it.kind }
        assertEquals(listOf(SlotKind.OUT), kindOf(nearby, listOf(home)))
        assertEquals(listOf(SlotKind.FAR), kindOf(far, listOf(home)))
        assertEquals(emptyList<SlotKind>(), kindOf(nearby, emptyList()))
    }

    @Test
    fun `every place saved as Home is home, and out or far is measured from the nearest`() {
        val second = KnownPlace(3, "Second home", home.lat + 2.0, home.lon, 150, PlaceKind.HOME, Cat.OTHER)
        fun kindOf(fix: Fix, places: List<KnownPlace>) =
            LocationSlots.derive(listOf(fix, fix.copy(at = fix.at + 20 * MINUTE)), places, 50, 10, fix.at + HOUR).map { it.kind }
        // Either order: the first saved Home doesn't shadow the other.
        for (homes in listOf(listOf(home, second), listOf(second, home))) {
            assertEquals(emptyList<SlotKind>(), kindOf(Fix(at(19, 20), second.lat, second.lon, 20f), homes))
            assertEquals(listOf(SlotKind.OUT), kindOf(Fix(at(19, 20), second.lat + 0.05, second.lon, 50f), homes))
            assertEquals(listOf(SlotKind.FAR), kindOf(Fix(at(19, 20), home.lat + 1.0, home.lon, 50f), homes))
        }
    }

    @Test
    fun `primary layer never double counts and manual entries win`() {
        val window = Interval(at(19, 4), at(20, 4))
        val manual = Block(Interval(at(19, 9), at(19, 10)), Cat.WORK, BlockSource.MANUAL, "Work")
        val phone = Block(Interval(at(19, 8, 30), at(19, 9, 30)), Cat.SCREEN, BlockSource.PHONE, "Phone")
        val resolved = PrimaryLayer.resolve(window, listOf(listOf(manual), listOf(phone)))
        assertEquals(
            listOf(Interval(at(19, 8, 30), at(19, 9)) to Cat.SCREEN, Interval(at(19, 9), at(19, 10)) to Cat.WORK),
            resolved.map { it.interval to it.category },
        )
        assertEquals(90 * MINUTE, resolved.sumOf { it.interval.durationMs })
    }

    @Test
    fun `reporting day runs 04 to 04 and handles a DST day`() {
        assertEquals(LocalDate.of(2026, 12, 19), ReportingDay.dateOf(at(20, 3, 59), zone, 4))
        assertEquals(LocalDate.of(2026, 12, 20), ReportingDay.dateOf(at(20, 4, 0), zone, 4))
        val ny = ZoneId.of("America/New_York")
        // Clocks jump at 02:00 on 8 March, inside the reporting day labelled 7 March.
        assertEquals(23 * HOUR, ReportingDay.bounds(LocalDate.of(2026, 3, 7), ny, 4).durationMs)
        assertEquals(24 * HOUR, ReportingDay.bounds(LocalDate.of(2026, 3, 8), ny, 4).durationMs)
    }
}
