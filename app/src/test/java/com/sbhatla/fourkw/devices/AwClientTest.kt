package com.sbhatla.fourkw.devices

import com.sbhatla.fourkw.data.DeviceBucketEntity
import com.sbhatla.fourkw.data.DeviceBucketKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class AwClientTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun `a bare address tries the setup's port, then ActivityWatch's own, and odd input is refused`() {
        assertEquals(listOf("http://192.168.0.106:5601", "http://192.168.0.106:5600"), AwClient.baseUrls("192.168.0.106"))
        assertEquals(listOf("http://192.168.0.106:5666"), AwClient.baseUrls(" 192.168.0.106:5666 "))
        assertEquals(listOf("http://laptop.local:5600"), AwClient.baseUrls("http://laptop.local:5600/"))
        assertEquals(emptyList<String>(), AwClient.baseUrls(""))
        assertEquals(emptyList<String>(), AwClient.baseUrls("192.168.0.106:port"))
        assertEquals(emptyList<String>(), AwClient.baseUrls("https://192.168.0.106"))
        assertEquals(emptyList<String>(), AwClient.baseUrls("192.168.0.106/api"))
    }

    @Test
    fun `the Wi-Fi search covers this phone's network but never more than a slash 24, and skips the phone`() {
        val hosts = DeviceSync.neighbours("192.168.0.103", 24)
        assertEquals(253, hosts.size)
        assertEquals("192.168.0.1", hosts.first())
        assertEquals("192.168.0.254", hosts.last())
        assertEquals(false, "192.168.0.103" in hosts)
        assertEquals(253, DeviceSync.neighbours("10.1.7.20", 16).size)
        assertEquals(listOf("10.0.0.1", "10.0.0.2"), DeviceSync.neighbours("10.0.0.3", 29).take(2))
        assertEquals(5, DeviceSync.neighbours("10.0.0.3", 29).size)
    }

    @Test
    fun `every setup forwards 5601 to ActivityWatch for this phone only`() {
        for (os in DeviceSetup.Os.entries) {
            val script = DeviceSetup.script(os, "192.168.0.103")
            assertEquals(os.name, true, "5601" in script && "127.0.0.1" in script && "5600" in script)
            assertEquals(os.name, true, "192.168.0.103" in script)
        }
        val windows = DeviceSetup.script(DeviceSetup.Os.WINDOWS, "192.168.0.103")
        // Running it again replaces the earlier forward and rule instead of failing or piling up rules.
        assertEquals(true, windows.indexOf("portproxy delete") < windows.indexOf("portproxy add"))
        assertEquals(true, windows.indexOf("Remove-NetFirewallRule") < windows.indexOf("New-NetFirewallRule"))
        assertEquals(true, "-RemoteAddress 192.168.0.103" in windows)
        // The heredoc ends on its own line, or the shell keeps reading.
        assertEquals(true, DeviceSetup.script(DeviceSetup.Os.MAC, "192.168.0.103").lines().contains("EOF"))
        assertEquals(true, "range=192.168.0.103/32" in DeviceSetup.script(DeviceSetup.Os.LINUX, "192.168.0.103"))
    }

    @Test
    fun `info from the Python server`() {
        val info = AwClient.parseInfo(
            """{"hostname": "LAPTOP-S5FMKA3H", "version": "v0.14.4", "testing": false, "device_id": "b703fa0b-f82b-44a6-be90-a36ff8a1fba3", "profile": "default"}""",
        )
        assertEquals(AwInfo("LAPTOP-S5FMKA3H", "v0.14.4", "b703fa0b-f82b-44a6-be90-a36ff8a1fba3"), info)
    }

    @Test
    fun `events from both servers with offsets, fractions and Z, skipping events without an id`() {
        val events = AwClient.parseEvents(
            """[
              {"id": 41, "timestamp": "2026-12-30T10:02:26.729000+00:00", "duration": 12.5, "data": {"app": "Code.exe", "title": "x"}},
              {"id": 40, "timestamp": "2026-12-30T15:30:00+05:30", "duration": 60, "data": {"status": "not-afk"}},
              {"id": null, "timestamp": "2026-12-30T09:00:00Z", "duration": 1, "data": {}},
              {"id": 39, "timestamp": "2026-12-30T09:00:00Z", "duration": 0.0, "data": {"status": "afk"}}
            ]""",
        )
        assertEquals(
            listOf(
                AwEvent(41, ms("2026-12-30T10:02:26.729Z"), ms("2026-12-30T10:02:39.229Z"), "Code.exe", null, "x"),
                AwEvent(40, ms("2026-12-30T10:00:00Z"), ms("2026-12-30T10:01:00Z"), null, "not-afk"),
                AwEvent(39, ms("2026-12-30T09:00:00Z"), ms("2026-12-30T09:00:00Z"), null, "afk"),
            ),
            events,
        )
    }

    @Test
    fun `only this computer's window and AFK buckets are read, not aw-sync copies of others`() {
        val buckets = AwClient.parseBuckets(
            """{
              "aw-watcher-afk_LAPTOP": {"id": "aw-watcher-afk_LAPTOP", "type": "afkstatus", "hostname": "LAPTOP"},
              "aw-watcher-window_LAPTOP": {"id": "aw-watcher-window_LAPTOP", "type": "currentwindow", "hostname": "laptop"},
              "aw-watcher-web-brave_LAPTOP": {"id": "aw-watcher-web-brave_LAPTOP", "type": "web.tab.current", "hostname": "LAPTOP"},
              "aw-watcher-afk_MAC-synced-from-MAC": {"id": "aw-watcher-afk_MAC-synced-from-MAC", "type": "afkstatus", "hostname": "MAC"}
            }""",
        )
        assertEquals(
            mapOf("aw-watcher-afk_LAPTOP" to DeviceBucketKind.AFK, "aw-watcher-window_LAPTOP" to DeviceBucketKind.WINDOW),
            buckets.mapNotNull { b -> DeviceSync.kindOf(b, "LAPTOP")?.let { b.id to it } }.toMap(),
        )
    }

    @Test
    fun `AFK events with an unknown status and windows without an app are dropped`() {
        val afk = DeviceBucketEntity(1, "aw-watcher-afk_LAPTOP", DeviceBucketKind.AFK, null)
        val window = DeviceBucketEntity(1, "aw-watcher-window_LAPTOP", DeviceBucketKind.WINDOW, null)
        assertEquals(true, DeviceSync.toRow(AwEvent(1, 0, 10, null, "afk"), 1, afk)?.away)
        assertEquals(false, DeviceSync.toRow(AwEvent(2, 0, 10, null, "not-afk"), 1, afk)?.away)
        assertNull(DeviceSync.toRow(AwEvent(3, 0, 10, null, "unknown"), 1, afk))
        assertEquals("Code.exe", DeviceSync.toRow(AwEvent(4, 0, 10, "Code.exe", null), 1, window)?.app)
        assertNull(DeviceSync.toRow(AwEvent(6, 0, 10, "Code.exe", null, "secret.kt - Visual Studio Code"), 1, window)?.title)
        assertEquals("GitHub", DeviceSync.toRow(AwEvent(7, 0, 10, "brave.exe", null, "GitHub - Brave"), 1, window)?.title)
        assertNull(DeviceSync.toRow(AwEvent(5, 0, 10, null, null), 1, window))
    }
}
