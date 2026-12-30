package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DeviceActivityTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(hour: Int, minute: Int = 0, second: Int = 0): Long =
        LocalDate.of(2026, 12, 30).atTime(hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    private fun present(from: Long, to: Long) = DeviceSignal.Presence(Interval(from, to), away = false)
    private fun away(from: Long, to: Long) = DeviceSignal.Presence(Interval(from, to), away = true)
    private fun window(from: Long, to: Long, app: String, title: String? = null) = DeviceSignal.Window(Interval(from, to), app, title)

    @Test
    fun `active time is only what the AFK watcher reports as input, merged`() {
        val active = DeviceActivity.active(
            listOf(
                present(at(9), at(10)),
                away(at(10), at(11)),
                present(at(11), at(11, 30)),
                present(at(11, 30), at(12)),
                // Overlapping copies from a second AFK bucket on the same computer.
                present(at(11, 45), at(12, 15)),
            ),
        )
        assertEquals(listOf(Interval(at(9), at(10)), Interval(at(11), at(12, 15))), active)
    }

    @Test
    fun `windows alone are not activity, since without the AFK watcher nobody is known to be there`() {
        val signals = listOf(window(at(9), at(10), "Code.exe"))
        val active = DeviceActivity.active(signals)
        assertEquals(emptyList<Interval>(), active)
        assertEquals(emptyList<DeviceApp>(), DeviceActivity.apps(signals, active))
    }

    @Test
    fun `apps are cut to active time and the same app across a short gap stays one stretch`() {
        val signals = listOf(
            present(at(9), at(10)),
            away(at(10), at(10, 30)),
            present(at(10, 30), at(11)),
            window(at(8, 30), at(9, 20), "Code.exe"),
            window(at(9, 20), at(9, 20, 1), "brave.exe"),
            window(at(9, 20, 1), at(9, 40), "brave.exe"),
            window(at(9, 40), at(10, 45), "Code.exe"),
        )
        val apps = DeviceActivity.apps(signals, DeviceActivity.active(signals))
        assertEquals(
            listOf(
                DeviceApp("Code.exe", null, Interval(at(9), at(9, 20))),
                DeviceApp("brave.exe", null, Interval(at(9, 20), at(9, 40))),
                DeviceApp("Code.exe", null, Interval(at(9, 40), at(10))),
                DeviceApp("Code.exe", null, Interval(at(10, 30), at(10, 45))),
            ),
            apps,
        )
    }

    @Test
    fun `a new tab in the same browser is a new stretch`() {
        val signals = listOf(
            present(at(9), at(10)),
            window(at(9), at(9, 10), "brave.exe", "GitHub"),
            window(at(9, 10), at(9, 30), "brave.exe", "YouTube"),
        )
        assertEquals(
            listOf("GitHub", "YouTube"),
            DeviceActivity.apps(signals, DeviceActivity.active(signals)).map { it.title },
        )
    }

    @Test
    fun `uses read the same tab across short breaks as one line, and drop what was barely open`() {
        val apps = listOf(
            DeviceApp("brave.exe", "Video - YouTube", Interval(at(9), at(9, 10))),
            DeviceApp("explorer.exe", null, Interval(at(9, 10), at(9, 10, 20))),
            DeviceApp("brave.exe", "Video - YouTube", Interval(at(9, 11), at(9, 20))),
            DeviceApp("Code.exe", null, Interval(at(9, 30), at(9, 50))),
        )
        assertEquals(
            listOf(
                DeviceUse("brave.exe", "Video - YouTube", Interval(at(9), at(9, 20)), 19 * MINUTE),
                DeviceUse("Code.exe", null, Interval(at(9, 30), at(9, 45)), 15 * MINUTE),
            ),
            DeviceActivity.uses(apps, Interval(at(8), at(9, 45))),
        )
    }

    @Test
    fun `only browsers keep a title, without the browser's own name or an unread count`() {
        assertEquals("Lo-fi beats - YouTube", DeviceActivity.browserTitle("brave.exe", "(3) Lo-fi beats - YouTube - Brave"))
        assertEquals("Pull requests", DeviceActivity.browserTitle("Google Chrome", "Pull requests - Google Chrome"))
        assertEquals("Docs — Notes", DeviceActivity.browserTitle("firefox.exe", "Docs — Notes — Mozilla Firefox"))
        assertEquals(null, DeviceActivity.browserTitle("Code.exe", "secret.kt - 4kw - Visual Studio Code"))
        assertEquals(null, DeviceActivity.browserTitle("brave.exe", "  "))
    }

    @Test
    fun `apps on screen never share a tint, and an app keeps its tint when it shows up alone`() {
        val busy = DeviceActivity.tints(listOf("brave.exe" to 3L, "Code.exe" to 2L, "explorer.exe" to 1L, "slack.exe" to 1L))
        assertEquals(4, busy.values.toSet().size)
        assertEquals(busy["brave.exe"], DeviceActivity.tints(listOf("brave.exe" to 1L))["brave.exe"])
    }
}
