package com.sbhatla.fourkw.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceEventMergeTest {
    private fun row(eventId: Long, start: Long, end: Long, id: Long = 0) =
        DeviceEventEntity(id = id, deviceId = 1, bucketId = "aw-watcher-afk_LAPTOP", eventId = eventId, kind = DeviceBucketKind.AFK, startAt = start, endAt = end, away = false)

    @Test
    fun `reading the same events again changes nothing`() {
        val stored = mapOf(7L to row(7, 100, 200, id = 1), 8L to row(8, 200, 300, id = 2))
        assertEquals(stored.values.toList(), mergeDeviceEvents(stored, listOf(row(7, 100, 200), row(8, 200, 300))))
    }

    @Test
    fun `an event that grew, or came back clipped to the range asked for, keeps everything known about it`() {
        val stored = mapOf(7L to row(7, 100, 200, id = 1))
        // Clipped at the start of the requested range, but extended by heartbeats since the last read.
        assertEquals(listOf(row(7, 100, 260, id = 1)), mergeDeviceEvents(stored, listOf(row(7, 150, 260))))
    }

    @Test
    fun `an event split across two requests in one read becomes one row`() {
        assertEquals(listOf(row(9, 0, 120)), mergeDeviceEvents(emptyMap(), listOf(row(9, 0, 60), row(9, 60, 120))))
    }
}
