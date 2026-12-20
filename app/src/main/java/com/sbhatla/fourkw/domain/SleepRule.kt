package com.sbhatla.fourkw.domain

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Sleep is assumed, never asked about: an idle phone period that overlaps the configured
 * sleep window by at least [Config.sleepMinOverlapMinutes] is sleep from start to end.
 */
object SleepRule {
    fun isSleep(idle: Interval, config: Config, zone: ZoneId): Boolean =
        overlapMs(idle, config.sleepStartMinute, config.sleepEndMinute, zone) >=
            config.sleepMinOverlapMinutes * MINUTE

    fun overlapMs(idle: Interval, startMinute: Int, endMinute: Int, zone: ZoneId): Long {
        if (startMinute == endMinute) return 0
        val startTime = LocalTime.of(startMinute / 60, startMinute % 60)
        val endTime = LocalTime.of(endMinute / 60, endMinute % 60)
        val wraps = endMinute < startMinute
        var date = Instant.ofEpochMilli(idle.start).atZone(zone).toLocalDate().minusDays(1)
        val lastDate = Instant.ofEpochMilli(idle.end).atZone(zone).toLocalDate()
        var total = 0L
        while (!date.isAfter(lastDate)) {
            val windowStart = date.atTime(startTime).atZone(zone).toInstant().toEpochMilli()
            val windowEnd = (if (wraps) date.plusDays(1) else date).atTime(endTime).atZone(zone).toInstant().toEpochMilli()
            if (windowEnd > windowStart) {
                total += idle.intersect(Interval(windowStart, windowEnd))?.durationMs ?: 0
            }
            date = date.plusDays(1)
        }
        return total
    }
}
