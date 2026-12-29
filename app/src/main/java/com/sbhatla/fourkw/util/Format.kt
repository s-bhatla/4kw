package com.sbhatla.fourkw.util

import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import java.time.Instant
import java.time.LocalTime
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
    private val hourMinute12 = DateTimeFormatter.ofPattern("h:mm")
    private val weekday = DateTimeFormatter.ofPattern("EEE")
    private val longDate = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
    private val dayMonth = DateTimeFormatter.ofPattern("EEE d MMM")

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

    /** "Sat 26 Dec". */
    fun day(at: Long, zone: ZoneId = ZoneId.systemDefault()): String = dayMonth.format(Instant.ofEpochMilli(at).atZone(zone))

    /** A clock time given as minutes after midnight, in the owner's 12/24-hour setting. */
    fun timeOfDay(minute: Int): String = time.format(LocalTime.of(minute / 60 % 24, minute % 60))

    /**
     * A range for a tight column: "21:45–22:10", or in 12-hour time "9:45–10:10p" and "11:30a–12:15p".
     * A null [end] (still going) leaves the range open: "9:45p–".
     */
    fun compactRange(start: Long, end: Long?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (hour24) return "${time(start, zone)}–${end?.let { time(it, zone) }.orEmpty()}"
        val s = Instant.ofEpochMilli(start).atZone(zone)
        fun half(hour: Int) = if (hour < 12) "a" else "p"
        if (end == null) return "${hourMinute12.format(s)}${half(s.hour)}–"
        val e = Instant.ofEpochMilli(end).atZone(zone)
        val from = hourMinute12.format(s) + if (half(s.hour) != half(e.hour)) half(s.hour) else ""
        return "$from–${hourMinute12.format(e)}${half(e.hour)}"
    }

    /** "Sat 26 Dec 09:12". */
    fun dayTime(at: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = Instant.ofEpochMilli(at).atZone(zone)
        return "${dayMonth.format(t)} ${time.format(t)}"
    }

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
