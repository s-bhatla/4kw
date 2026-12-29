package com.sbhatla.fourkw.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FormatTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(hour: Int, minute: Int) = LocalDateTime.of(2026, 12, 29, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @After
    fun restore() {
        Format.hour24 = true
    }

    @Test
    fun `compact ranges name the half of the day once when both ends share it`() {
        Format.hour24 = false
        assertEquals("9:45–10:10p", Format.compactRange(at(21, 45), at(22, 10), zone))
        assertEquals("11:30a–12:15p", Format.compactRange(at(11, 30), at(12, 15), zone))
        assertEquals("9:45p–", Format.compactRange(at(21, 45), null, zone))
    }

    @Test
    fun `compact ranges in 24-hour time are plain clock times`() {
        Format.hour24 = true
        assertEquals("21:45–22:10", Format.compactRange(at(21, 45), at(22, 10), zone))
        assertEquals("21:45–", Format.compactRange(at(21, 45), null, zone))
    }
}
