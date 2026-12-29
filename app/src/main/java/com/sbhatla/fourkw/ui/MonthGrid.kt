package com.sbhatla.fourkw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.DaySummary
import com.sbhatla.fourkw.util.Format
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

val CellHeight: Dp = 38.dp
val CellGap: Dp = 2.dp
val RowPitch: Dp = CellHeight + CellGap

/** Whole weeks covering [month], including the neighbouring months' days that complete them. */
fun monthRows(month: YearMonth, firstDayOfWeek: DayOfWeek): List<List<LocalDate>> {
    val lead = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    var start = month.atDay(1).minusDays(lead.toLong())
    val rows = ArrayList<List<LocalDate>>()
    while (!start.isAfter(month.atEndOfMonth())) {
        rows += (0L until 7L).map { start.plusDays(it) }
        start = start.plusDays(7)
    }
    return rows
}

fun gridHeight(rows: Int): Dp = RowPitch * rows - CellGap

@Composable
fun WeekdayHeader(firstDayOfWeek: DayOfWeek, modifier: Modifier = Modifier) {
    val letters = remember(firstDayOfWeek) {
        (0L until 7L).map { firstDayOfWeek.plus(it).getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CellGap)) {
        letters.forEach { Text(it, Modifier.weight(1f).padding(start = 3.dp), style = Mono.Tiny, color = Ink.Text3) }
    }
}

/** One month as solid colour cells. Only days of [month] up to today can be selected. */
@Composable
fun MonthGrid(
    month: YearMonth,
    rows: List<List<LocalDate>>,
    calendar: CalendarView,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    /** Bracket the whole week holding [selected] instead of the single day. */
    selectWeek: Boolean = false,
    /** A span being picked: its first and last days take brackets and collected days outside it dim. */
    range: ClosedRange<LocalDate>? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(CellGap)) {
        rows.forEach { week ->
            val weekSelected = selectWeek && selected in week
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(CellHeight)
                    .then(if (weekSelected) Modifier.cornerBrackets(outsetX = 3.dp, outsetY = 3.dp) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(CellGap),
            ) {
                week.forEach { date ->
                    DayCell(
                        date = date,
                        summary = calendar.days[date],
                        inMonth = YearMonth.from(date) == month,
                        isToday = date == calendar.today,
                        isSelected = if (range != null) date == range.start || date == range.endInclusive else !selectWeek && date == selected,
                        isFuture = date.isAfter(calendar.today),
                        dimmed = range != null && date !in range,
                        onSelect = onSelect,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    summary: DaySummary?,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    dimmed: Boolean,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(2.dp)
    val selectable = inMonth && !isFuture
    val bands = summary?.bands.orEmpty()
    val description = remember(summary, date) {
        buildString {
            append(DateTimeFormatter.ofPattern("EEEE d MMMM").format(date))
            if (isFuture) append(", ahead") else if (bands.isEmpty()) append(", nothing recorded")
            summary?.segments?.filter { it.second > 0 }?.forEach { (category, ms) -> append(", ${category.label} ${Format.duration(ms)}") }
        }
    }
    val base = modifier
        .then(if (isSelected) Modifier.cornerBrackets(outsetX = 3.dp, outsetY = 3.dp) else Modifier)
        .clip(shape)
        .then(
            when {
                !inMonth -> Modifier
                isFuture -> Modifier.border(1.dp, Ink.Hairline, shape)
                bands.isEmpty() -> Modifier.background(Ink.Surface1)
                else -> Modifier
            },
        )
        .then(
            if (selectable) {
                Modifier.clickable(role = Role.Button) { onSelect(date) }.semantics { contentDescription = description }
            } else {
                Modifier
            },
        )

    Box(base) {
        if (inMonth && !isFuture && bands.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize().alpha(if (dimmed) 0.3f else 1f)) {
                val total = bands.sumOf { it.ms }.toFloat()
                var y = 0f
                bands.forEach { band ->
                    val h = size.height * band.ms / total
                    // Unknown waking time takes the same grey as everywhere else, never the not-collected fill.
                    drawRect(band.category?.color ?: Ink.Unknown, Offset(0f, y), Size(size.width, h))
                    y += h
                }
            }
        }
        val numberColor = when {
            !inMonth -> Ink.Hairline
            isFuture || bands.isEmpty() -> Ink.Text3
            else -> Ink.Text
        }
        Text(
            "${date.dayOfMonth}",
            modifier = Modifier
                .then(if (inMonth && bands.isNotEmpty()) Modifier.background(Ink.Ground.copy(alpha = 0.62f), RoundedCornerShape(bottomEnd = 2.dp)) else Modifier)
                .padding(start = 3.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
            style = Mono.Tiny,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight(500),
            // Today stays findable when the brackets are on another day.
            textDecoration = if (isToday && !isSelected) TextDecoration.Underline else null,
            color = numberColor,
        )
    }
}
