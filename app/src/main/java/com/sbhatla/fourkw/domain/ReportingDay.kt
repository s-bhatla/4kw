package com.sbhatla.fourkw.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A logical day runs from [Config.dayStartHour] to the same hour next day, DST-aware. */
object ReportingDay {
    fun bounds(date: LocalDate, zone: ZoneId, startHour: Int): Interval {
        val start = date.atTime(startHour, 0).atZone(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atTime(startHour, 0).atZone(zone).toInstant().toEpochMilli()
        return Interval(start, end)
    }

    fun dateOf(at: Long, zone: ZoneId, startHour: Int): LocalDate {
        val local = Instant.ofEpochMilli(at).atZone(zone)
        return if (local.hour < startHour) local.toLocalDate().minusDays(1) else local.toLocalDate()
    }
}
