package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AppUsageTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(hour: Int, minute: Int = 0, second: Int = 0): Long =
        LocalDate.of(2026, 12, 22).atTime(hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    private val youtube = "com.google.android.youtube"
    private val instagram = "com.instagram.android"
    private val launcher = "com.bbk.launcher2"

    private fun front(at: Long, pkg: String) = UsageSignal(at, UsageKind.FOREGROUND, pkg)
    private fun back(at: Long, pkg: String) = UsageSignal(at, UsageKind.BACKGROUND, pkg)

    @Test
    fun `switching apps ends one session and starts the next`() {
        val sessions = AppUsage.sessions(
            listOf(
                front(at(10), launcher),
                front(at(10, 1), youtube),
                back(at(10, 1), launcher), // the launcher's pause arrives after YouTube already resumed
                front(at(10, 20), instagram),
                back(at(10, 20), youtube),
                UsageSignal(at(10, 30), UsageKind.LOCKED),
            ),
        )
        assertEquals(
            listOf(
                AppSession(launcher, Interval(at(10), at(10, 1))),
                AppSession(youtube, Interval(at(10, 1), at(10, 20))),
                AppSession(instagram, Interval(at(10, 20), at(10, 30))),
            ),
            sessions.closed,
        )
        assertNull(sessions.openSince)
    }

    @Test
    fun `moving between screens of one app stays one session`() {
        val sessions = AppUsage.sessions(
            listOf(
                front(at(10), youtube),
                back(at(10, 5), youtube),
                front(at(10, 5, 1), youtube),
                back(at(10, 9), youtube),
            ),
        )
        assertEquals(listOf(AppSession(youtube, Interval(at(10), at(10, 9)))), sessions.closed)
    }

    @Test
    fun `the app still in front is held back and its start reported`() {
        val sessions = AppUsage.sessions(listOf(front(at(10), launcher), front(at(10, 2), youtube)))
        assertEquals(listOf(AppSession(launcher, Interval(at(10), at(10, 2)))), sessions.closed)
        assertEquals(at(10, 2), sessions.openSince)
    }

    @Test
    fun `only apps with a subcategory become blocks, and only while the phone was in use`() {
        val blocks = AppUsage.screenBlocks(
            apps = listOf(
                AppSession(launcher, Interval(at(9, 59), at(10))),
                AppSession(youtube, Interval(at(10), at(10, 40))),
                AppSession(instagram, Interval(at(11), at(11, 10))),
            ),
            phoneSessions = listOf(Interval(at(9, 59), at(10, 30)), Interval(at(10, 35), at(10, 50))),
            catalog = Catalog.DEFAULT,
        )
        assertEquals(
            listOf(
                Interval(at(10), at(10, 30)) to Sub.YOUTUBE,
                Interval(at(10, 35), at(10, 40)) to Sub.YOUTUBE,
            ),
            blocks.map { it.interval to it.subcategory },
        )
        blocks.forEach { assertEquals(Cat.SCREEN, it.category) }
    }

    @Test
    fun `a day shows YouTube inside phone time, and the rest of the phone time stays plain`() {
        val signals = listOf(
            PhoneSignal(at(9), PhoneEventType.TRACKING_STARTED),
            PhoneSignal(at(10), PhoneEventType.UNLOCK),
            PhoneSignal(at(11), PhoneEventType.SCREEN_OFF),
        )
        val layers = Layers.derive(
            Catalog.DEFAULT, Config(), zone, at(12), signals, emptyList(), emptyList(), emptyList(),
            apps = listOf(AppSession(youtube, Interval(at(10, 15), at(10, 45)))),
        )
        val life = layers.resolve(Interval(at(9), at(12)))
        assertEquals(
            listOf(
                Triple(Interval(at(10), at(10, 15)), BlockSource.PHONE, null),
                Triple(Interval(at(10, 15), at(10, 45)), BlockSource.APP, Sub.YOUTUBE),
                Triple(Interval(at(10, 45), at(11)), BlockSource.PHONE, null),
            ),
            life.map { Triple(it.interval, it.source, it.subcategory) },
        )
    }
}
