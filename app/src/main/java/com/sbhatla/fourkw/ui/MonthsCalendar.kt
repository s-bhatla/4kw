package com.sbhatla.fourkw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import java.time.temporal.WeekFields
import java.util.Locale

private val CellHeight: Dp = 40.dp
private val StripHeight: Dp = 6.dp

/**
 * Many months, scrolled vertically, newest at the bottom. Each past day carries a stacked strip of its
 * category mix over the whole day; grey is observed-but-unknown, the empty track is not collected.
 */
@Composable
fun MonthsCalendar(
    calendar: CalendarView,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = calendar.months.lastIndex.coerceAtLeast(0))
    val selectedIndex = calendar.months.indexOf(YearMonth.from(selected))
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    val firstDayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }

    LazyColumn(modifier, state = listState) {
        items(calendar.months, key = { it.toString() }) { month ->
            Month(month, firstDayOfWeek, calendar, selected, onSelect)
        }
    }
}

@Composable
private fun Month(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
    calendar: CalendarView,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val title = remember(month) { DateTimeFormatter.ofPattern("MMMM yyyy").format(month) }
    val weekdays = remember(firstDayOfWeek) {
        (0L until 7L).map { firstDayOfWeek.plus(it).getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
    }
    val leadingBlanks = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    val cells: List<LocalDate?> = List(leadingBlanks) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach {
                Text(
                    it,
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f)) {
                        if (date != null) {
                            DayCell(date, calendar.days[date], date == calendar.today, date == selected, date.isAfter(calendar.today), onSelect)
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    summary: DaySummary?,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    onSelect: (LocalDate) -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val colors = MaterialTheme.colorScheme
    val description = buildString {
        append(DateTimeFormatter.ofPattern("d MMMM").format(date))
        summary?.segments?.forEach { (category, ms) -> append(", ${category.label} ${Format.duration(ms)}") }
        if (summary != null && summary.unknownMs > 0) append(", unknown ${Format.duration(summary.unknownMs)}")
    }
    Column(
        Modifier
            .padding(2.dp)
            .fillMaxWidth()
            .height(CellHeight)
            .clip(shape)
            .then(if (isSelected) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
            .then(if (isFuture) Modifier else Modifier.clickable { onSelect(date) })
            .semantics { contentDescription = description }
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "${date.dayOfMonth}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = when {
                isToday -> colors.primary
                isFuture -> colors.onSurfaceVariant.copy(alpha = 0.4f)
                else -> colors.onSurface
            },
        )
        // A day with nothing observed gets no strip at all: not collected must never read as unknown.
        if (summary != null && summary.notCollectedMs < summary.dayMs) DayStrip(summary)
    }
}

@Composable
private fun DayStrip(summary: DaySummary) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(StripHeight)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        summary.segments.forEach { (category, ms) ->
            if (ms > 0) Box(Modifier.weight(ms.toFloat()).height(StripHeight).background(category.color))
        }
        if (summary.unknownMs > 0) Box(Modifier.weight(summary.unknownMs.toFloat()).height(StripHeight).background(UnknownColor))
        if (summary.notCollectedMs > 0) Spacer(Modifier.weight(summary.notCollectedMs.toFloat()))
    }
}
