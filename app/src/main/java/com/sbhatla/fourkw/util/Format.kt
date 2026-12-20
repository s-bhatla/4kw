package com.sbhatla.fourkw.util

import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object Format {
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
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
