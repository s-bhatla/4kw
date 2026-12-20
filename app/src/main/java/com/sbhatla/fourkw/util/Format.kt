package com.sbhatla.fourkw.util

import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Format {
    /** Mirrors the system 12/24-hour setting; refreshed whenever the app comes to the foreground. */
    @Volatile
    var hour24: Boolean = true
        set(value) {
            field = value
            time = clock(value)
        }

    private var time = clock(hour24)
    private val weekday = DateTimeFormatter.ofPattern("EEE")
    private val longDate = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")

    fun time(at: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        time.format(Instant.ofEpochMilli(at).atZone(zone))

    fun range(interval: Interval, zone: ZoneId = ZoneId.systemDefault()): String {
        val s = Instant.ofEpochMilli(interval.start).atZone(zone)
        val e = Instant.ofEpochMilli(interval.end).atZone(zone)
        return if (s.toLocalDate() == e.toLocalDate()) {
            "${time.format(s)} – ${time.format(e)}"
        } else {
            "${weekday.format(s)} ${time.format(s)} – ${weekday.format(e)} ${time.format(e)}"
        }
    }

    fun date(interval: Interval, zone: ZoneId = ZoneId.systemDefault()): String =
        longDate.format(Instant.ofEpochMilli(interval.start).atZone(zone))

    private fun clock(hour24: Boolean) = DateTimeFormatter.ofPattern(if (hour24) "HH:mm" else "h:mm a")

    fun duration(ms: Long): String {
        val h = ms / HOUR
        val m = (ms % HOUR) / MINUTE
        return when {
            h == 0L -> "${m}m"
            m == 0L -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }
}
