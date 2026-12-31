package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class VacationModeTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val home = KnownPlace(1, "Home", 12.9716, 77.5946, 150, PlaceKind.HOME, Cat.OTHER)

    // About 2 km from home: out, but nowhere near the far-away distance.
    private fun away(at: Long) = Fix(at, 12.9896, 77.5946, 20f)

    private fun atHome(at: Long) = Fix(at, home.lat, home.lon, 20f)

    @Test
    fun `away runs from the first fix outside home to the next fix at home, however sparse`() {
        val fixes = listOf(atHome(at(26, 8)), away(at(26, 9)), away(at(26, 14)), atHome(at(26, 20)))
        val stretches = VacationMode.away(fixes, listOf(home), listOf(Interval(at(26, 0), at(28, 0))), 10, now = at(27, 12))
        assertEquals(listOf(Interval(at(26, 9), at(26, 20))), stretches)
    }

    @Test
    fun `only time while vacation mode was on counts, and a stretch still away runs to now`() {
        val fixes = listOf(away(at(26, 9)), atHome(at(26, 12)), away(at(26, 15)))
        val periods = listOf(Interval(at(26, 10), at(26, 11)), Interval(at(26, 16), at(26, 18)))
        val stretches = VacationMode.away(fixes, listOf(home), periods, 10, now = at(26, 17))
        assertEquals(listOf(Interval(at(26, 10), at(26, 11)), Interval(at(26, 16), at(26, 17))), stretches)
    }

    @Test
    fun `without home nothing is away`() {
        assertEquals(emptyList<Interval>(), VacationMode.away(listOf(away(at(26, 9))), emptyList(), listOf(Interval(at(26, 0), at(27, 0))), 10, at(26, 12)))
    }

    @Test
    fun `vacation claims away time over going out and phone use, but not over sleep or the owner's entries`() {
        val signals = listOf(
            PhoneSignal(at(26, 9), PhoneEventType.UNLOCK),
            PhoneSignal(at(26, 10), PhoneEventType.SCREEN_OFF),
        )
        val manual = listOf(Block(Interval(at(26, 12), at(26, 13)), Cat.MEALS, BlockSource.MANUAL, "Lunch"))
        val layers = Layers.derive(
            catalog = Catalog.DEFAULT,
            config = Config(),
            zone = zone,
            now = at(26, 18),
            signals = signals,
            fixes = listOf(away(at(26, 8)), away(at(26, 9)), away(at(26, 17))),
            places = listOf(home),
            manual = manual,
            apps = emptyList(),
            vacations = listOf(Interval(at(26, 7), at(26, 18))),
        )
        val life = layers.resolve(Interval(at(26, 8), at(26, 18)))
        assertEquals(
            listOf(Builtin.VACATION to Interval(at(26, 8), at(26, 12)), Builtin.MEALS to Interval(at(26, 12), at(26, 13)), Builtin.VACATION to Interval(at(26, 13), at(26, 18))),
            life.map { it.category.id to it.interval },
        )
    }

    @Test
    fun `back home once a stay at home follows time away and has lasted`() {
        val since = at(26, 9)
        val fixes = listOf(atHome(at(26, 8)), away(at(26, 10)), away(at(27, 18)), atHome(at(27, 19)), atHome(at(27, 19, 15)))
        assertEquals(at(27, 19), VacationMode.backHomeSince(fixes, listOf(home), since, 10))
        // Just arrived: not yet.
        assertNull(VacationMode.backHomeSince(fixes.dropLast(1), listOf(home), since, 10))
    }

    @Test
    fun `arriving at a second home is coming back`() {
        val second = KnownPlace(2, "Second home", 13.9716, 77.5946, 150, PlaceKind.HOME, Cat.OTHER)
        val atSecond = { t: Long -> Fix(t, second.lat, second.lon, 20f) }
        val fixes = listOf(atHome(at(26, 8)), away(at(26, 10)), atSecond(at(27, 19)), atSecond(at(27, 19, 15)))
        assertEquals(at(27, 19), VacationMode.backHomeSince(fixes, listOf(home, second), at(26, 9), 10))
        assertEquals(
            listOf(Interval(at(26, 10), at(27, 19))),
            VacationMode.away(fixes, listOf(second, home), listOf(Interval(at(26, 0), at(28, 0))), 10, now = at(28, 0)),
        )
    }

    @Test
    fun `turning vacation mode on at home is not coming back`() {
        val fixes = listOf(away(at(26, 6)), atHome(at(26, 7)), atHome(at(26, 10)), atHome(at(26, 11)))
        assertNull(VacationMode.backHomeSince(fixes, listOf(home), since = at(26, 9), minDwellMinutes = 10))
    }

    @Test
    fun `a stray fix outside home is not a trip away`() {
        val fixes = listOf(atHome(at(26, 10)), away(at(26, 11)), atHome(at(26, 11, 5)), atHome(at(26, 11, 30)))
        assertNull(VacationMode.backHomeSince(fixes, listOf(home), since = at(26, 9), minDwellMinutes = 10))
    }
}
