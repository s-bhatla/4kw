package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class CallsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()
    private val instagram = "com.instagram.android"

    private fun at(day: Int, hour: Int, minute: Int = 0, second: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    private fun signal(at: Long, type: PhoneEventType) = PhoneSignal(at, type)

    private fun layers(now: Long, signals: List<PhoneSignal>, apps: List<AppSession> = emptyList()) =
        Layers.derive(Catalog.DEFAULT, config, zone, now, signals, emptyList(), emptyList(), emptyList(), apps)

    @Test
    fun `a call runs from start to end across screen off and unlock`() {
        val activity = PhoneActivity.derive(
            listOf(
                signal(at(22, 10), PhoneEventType.UNLOCK),
                signal(at(22, 10, 10), PhoneEventType.CALL_START),
                signal(at(22, 10, 20), PhoneEventType.SCREEN_OFF),
                signal(at(22, 10, 30), PhoneEventType.CALL_START), // a second report of the same call
                signal(at(22, 10, 40), PhoneEventType.UNLOCK),
                signal(at(22, 10, 50), PhoneEventType.CALL_END),
            ),
            now = null,
        )
        assertEquals(listOf(Interval(at(22, 10, 10), at(22, 10, 50))), activity.calls)
        // Screen and lock keep their own meaning during the call.
        assertEquals(listOf(Interval(at(22, 10), at(22, 10, 20))), activity.sessions)
        assertEquals(listOf(Interval(at(22, 10, 20), at(22, 10, 40))), activity.idles)
    }

    @Test
    fun `brief call audio, an end without a start, and restarts do not make up calls`() {
        val activity = PhoneActivity.derive(
            listOf(
                signal(at(22, 9), PhoneEventType.CALL_END),
                signal(at(22, 10), PhoneEventType.CALL_START),
                signal(at(22, 10, 0, 20), PhoneEventType.CALL_END), // a voice note
                signal(at(22, 11), PhoneEventType.CALL_START),
                signal(at(22, 11, 30), PhoneEventType.TRACKING_STARTED), // what happened after is not known
                signal(at(22, 11, 45), PhoneEventType.CALL_END),
                signal(at(22, 12), PhoneEventType.CALL_START),
                signal(at(22, 12, 20), PhoneEventType.SHUTDOWN),
            ),
            now = null,
        )
        assertEquals(listOf(Interval(at(22, 11), at(22, 11, 30)), Interval(at(22, 12), at(22, 12, 20))), activity.calls)
    }

    @Test
    fun `a call still on counts up to now`() {
        val signals = listOf(signal(at(22, 14), PhoneEventType.CALL_START))
        assertEquals(listOf(Interval(at(22, 14), at(22, 14, 25))), PhoneActivity.derive(signals, now = at(22, 14, 25)).calls)
        assertEquals(emptyList<Interval>(), PhoneActivity.derive(signals, now = null).calls)
    }

    @Test
    fun `a call while in another app is the call, and the app only around it`() {
        val life = layers(
            now = at(22, 12),
            signals = listOf(
                signal(at(22, 9), PhoneEventType.TRACKING_STARTED),
                signal(at(22, 10), PhoneEventType.UNLOCK),
                signal(at(22, 10, 10), PhoneEventType.CALL_START),
                signal(at(22, 10, 20), PhoneEventType.SCREEN_OFF),
                signal(at(22, 10, 40), PhoneEventType.UNLOCK),
                signal(at(22, 10, 50), PhoneEventType.CALL_END),
                signal(at(22, 11), PhoneEventType.SCREEN_OFF),
            ),
            apps = listOf(
                AppSession(instagram, Interval(at(22, 10), at(22, 10, 20))),
                AppSession(instagram, Interval(at(22, 10, 40), at(22, 11))),
            ),
        ).resolve(Interval(at(22, 9), at(22, 12)))
        val calls = Catalog.DEFAULT.subcategory(Builtin.CALLS)
        assertEquals(
            listOf(
                Triple(Interval(at(22, 10), at(22, 10, 10)), BlockSource.APP, Catalog.DEFAULT.subcategory(Builtin.INSTAGRAM)),
                Triple(Interval(at(22, 10, 10), at(22, 10, 50)), BlockSource.CALL, calls),
                Triple(Interval(at(22, 10, 50), at(22, 11)), BlockSource.APP, Catalog.DEFAULT.subcategory(Builtin.INSTAGRAM)),
            ),
            life.map { Triple(it.interval, it.source, it.subcategory) },
        )
        assertEquals(Cat.SOCIAL, life[1].category)
    }

    @Test
    fun `a night call is cut out of sleep and the day still starts at the morning unlock`() {
        val source = layers(
            now = at(20, 12),
            signals = listOf(
                signal(at(19, 22), PhoneEventType.TRACKING_STARTED),
                signal(at(19, 22, 5), PhoneEventType.UNLOCK),
                signal(at(19, 23), PhoneEventType.SCREEN_OFF),
                signal(at(20, 2), PhoneEventType.CALL_START),
                signal(at(20, 2, 20), PhoneEventType.CALL_END),
                signal(at(20, 7, 30), PhoneEventType.UNLOCK),
            ),
        )
        val day = DayTimeline.build(LocalDate.of(2026, 12, 20), zone, config, at(20, 12), at(19, 22), source, emptyList(), null)
        assertEquals(
            listOf(
                BlockSource.SLEEP to Interval(at(20, 4), at(20, 7, 30)),
                BlockSource.PHONE to Interval(at(20, 7, 30), at(20, 12)),
            ),
            day.life.map { it.source to it.interval },
        )
        assertEquals(at(20, 7, 30), day.waking.start)
        val night = source.resolve(Interval(at(19, 23), at(20, 7, 30)))
        assertEquals(
            listOf(
                BlockSource.SLEEP to Interval(at(19, 23), at(20, 2)),
                BlockSource.CALL to Interval(at(20, 2), at(20, 2, 20)),
                BlockSource.SLEEP to Interval(at(20, 2, 20), at(20, 7, 30)),
            ),
            night.map { it.source to it.interval },
        )
    }

    @Test
    fun `a manual entry still wins over a call`() {
        val dinner = Block(Interval(at(22, 20), at(22, 21)), Cat.MEALS, BlockSource.MANUAL, "Meals")
        val life = Layers.derive(
            Catalog.DEFAULT, config, zone, at(22, 22),
            listOf(
                signal(at(22, 19), PhoneEventType.TRACKING_STARTED),
                signal(at(22, 20, 30), PhoneEventType.CALL_START),
                signal(at(22, 21, 15), PhoneEventType.CALL_END),
            ),
            emptyList(), emptyList(), listOf(dinner), emptyList(),
        ).resolve(Interval(at(22, 19), at(22, 22)))
        assertEquals(
            listOf(BlockSource.MANUAL to Interval(at(22, 20), at(22, 21)), BlockSource.CALL to Interval(at(22, 21), at(22, 21, 15))),
            life.map { it.source to it.interval },
        )
    }
}
