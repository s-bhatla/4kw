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
    fun `a bare address reads Tailscale Serve's port, and odd input is refused`() {
        assertEquals("http://100.101.102.103:5601", AwClient.baseUrl("100.101.102.103"))
        assertEquals("http://100.101.102.103:5666", AwClient.baseUrl(" 100.101.102.103:5666 "))
        assertEquals("http://laptop.tail1234.ts.net:5601", AwClient.baseUrl("http://laptop.tail1234.ts.net:5601/"))
        assertNull(AwClient.baseUrl(""))
        assertNull(AwClient.baseUrl("100.101.102.103:port"))
        assertNull(AwClient.baseUrl("https://100.101.102.103"))
        assertNull(AwClient.baseUrl("100.101.102.103/api"))
        assertEquals("100.101.102.103", AwClient.host("http://100.101.102.103:5601"))
    }

    @Test
    fun `tailnet addresses are Tailscale's 100 dot 64 slash 10 and MagicDNS names, nothing either side`() {
        assertEquals(true, DeviceSetup.isTailnet("100.64.0.1"))
        assertEquals(true, DeviceSetup.isTailnet("100.127.255.254"))
        assertEquals(true, DeviceSetup.isTailnet("laptop.tail1234.ts.net"))
        assertEquals(false, DeviceSetup.isTailnet("100.63.255.255"))
        assertEquals(false, DeviceSetup.isTailnet("100.128.0.1"))
        assertEquals(false, DeviceSetup.isTailnet("192.168.0.6"))
        assertEquals(false, DeviceSetup.isTailnet("100.64.0"))
        assertEquals(false, DeviceSetup.isTailnet("100.64.0.256"))
    }

    @Test
    fun `every setup serves 5601 to ActivityWatch over Tailscale and prints the computer's address`() {
        for (os in DeviceSetup.Os.entries) {
            val script = DeviceSetup.script(os)
            assertEquals(os.name, true, "tailscale serve --bg --tcp 5601 tcp://localhost:5600" in script)
            // The address comes last, after serving worked, so it is what the owner types into 4kw.
            assertEquals(os.name, true, script.trimEnd().endsWith("tailscale ip -4"))
        }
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
