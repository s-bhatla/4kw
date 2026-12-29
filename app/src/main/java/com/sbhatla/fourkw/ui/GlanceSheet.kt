package com.sbhatla.fourkw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.GlanceScale
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Choosing a period. Days, weeks and ranges are picked on the app's own month grid, so a day is
 * chosen by what it looked like; months and years show their waking composition as a strip.
 * Nothing changes until Show.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlancePeriodSheet(scale: GlanceScale, state: GlanceUiState, viewModel: MainViewModel, onDismiss: () -> Unit) {
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val bounds = state.bounds
    val period = state.period
    var a by remember {
        mutableStateOf(if (scale == GlanceScale.RANGE) bounds.clamp(period.start) else bounds.clamp(state.anchor))
    }
    var b by remember { mutableStateOf(if (scale == GlanceScale.RANGE) bounds.clamp(period.end) else bounds.clamp(state.anchor)) }
    // Range: the first tap was made and the last is awaited.
    var picking by remember { mutableStateOf(false) }
    val lo = minOf(a, b)
    val hi = maxOf(a, b)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Surface2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(
                when (scale) {
                    GlanceScale.DAY -> "Choose a day"
                    GlanceScale.WEEK -> "Choose a week"
                    GlanceScale.MONTH -> "Choose a month"
                    GlanceScale.YEAR -> "Choose a year"
                    GlanceScale.RANGE -> "Choose days"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                draftLabel(scale, lo, hi, picking),
                Modifier.padding(top = 2.dp),
                style = Mono.Small,
                color = Ink.Text2,
            )
            val cal = calendar
            if (cal == null) {
                Spacer(Modifier.height(gridHeight(6) + 80.dp))
            } else {
                when (scale) {
                    GlanceScale.DAY, GlanceScale.WEEK, GlanceScale.RANGE -> MonthPager(
                        cal = cal,
                        start = YearMonth.from(hi),
                        selected = a,
                        selectWeek = scale == GlanceScale.WEEK,
                        range = if (scale == GlanceScale.RANGE) lo..hi else null,
                        onSelect = { d ->
                            when {
                                scale != GlanceScale.RANGE -> { a = d; b = d }
                                !picking -> { a = d; b = d; picking = true }
                                else -> { b = d; picking = false }
                            }
                        },
                    )
                    GlanceScale.MONTH -> MonthChooser(cal, bounds.first, bounds.today, selected = YearMonth.from(a), onSelect = { a = it.atDay(1); b = a })
                    GlanceScale.YEAR -> YearChooser(cal, bounds.first.year..bounds.today.year, selected = a.year, onSelect = { a = LocalDate.of(it, 1, 1); b = a })
                }
            }
            if (scale == GlanceScale.RANGE) {
                val before = calendar?.let { YearMonth.from(bounds.first) } == YearMonth.from(hi)
                Text(
                    if (picking) {
                        "Now tap the last day."
                    } else {
                        "Tap the first day, then the last." + if (before) " Days before ${DateTimeFormatter.ofPattern("d MMM").format(bounds.first)} weren't collected." else ""
                    },
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Text3,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    enabled = !picking,
                    onClick = {
                        if (scale == GlanceScale.RANGE) {
                            viewModel.selectGlanceRange(lo, hi)
                        } else {
                            if (scale != period.scale) viewModel.setGlanceScale(scale)
                            viewModel.selectGlanceDate(a)
                        }
                        onDismiss()
                    },
                ) { Text("Show") }
            }
        }
    }
}

private val shortDay = DateTimeFormatter.ofPattern("EEE d MMM")
private val shortDate = DateTimeFormatter.ofPattern("MMM d")

private fun draftLabel(scale: GlanceScale, lo: LocalDate, hi: LocalDate, picking: Boolean): String = when (scale) {
    GlanceScale.DAY -> shortDay.format(lo)
    GlanceScale.WEEK -> {
        val fields = WeekFields.of(Locale.getDefault())
        val start = lo.with(fields.dayOfWeek(), 1)
        "${weekCode(start)} · ${shortDate.format(start)} – ${shortDate.format(start.plusDays(6))}"
    }
    GlanceScale.MONTH -> DateTimeFormatter.ofPattern("MMMM yyyy").format(lo)
    GlanceScale.YEAR -> "${lo.year}"
    GlanceScale.RANGE -> if (picking) {
        "${shortDate.format(lo)} – …"
    } else {
        val n = java.time.temporal.ChronoUnit.DAYS.between(lo, hi) + 1
        "${shortDate.format(lo)} – ${shortDate.format(hi)} · $n DAY${if (n == 1L) "" else "S"}"
    }
}.uppercase(Locale.getDefault())

@Composable
private fun MonthPager(
    cal: CalendarView,
    start: YearMonth,
    selected: LocalDate,
    selectWeek: Boolean,
    range: ClosedRange<LocalDate>?,
    onSelect: (LocalDate) -> Unit,
) {
    val firstDayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val pager = rememberPagerState(initialPage = cal.months.indexOf(start).takeIf { it >= 0 } ?: cal.months.lastIndex.coerceAtLeast(0)) { cal.months.size }
    val scope = rememberCoroutineScope()
    val shown = cal.months.getOrElse(pager.currentPage) { start }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            DateTimeFormatter.ofPattern("MMMM yyyy").format(shown).uppercase(Locale.getDefault()),
            Modifier.weight(1f),
            style = Mono.Label,
            color = Ink.Text,
        )
        val colors = IconButtonDefaults.iconButtonColors(contentColor = Ink.Text, disabledContentColor = Ink.Outline)
        IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0, colors = colors) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
        }
        IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < cal.months.lastIndex, colors = colors) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
        }
    }
    WeekdayHeader(firstDayOfWeek, Modifier.padding(bottom = 4.dp))
    HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(gridHeight(6) + 6.dp)) { page ->
        val month = cal.months[page]
        val rows = remember(month) { monthRows(month, firstDayOfWeek) }
        Box(Modifier.fillMaxSize().padding(top = 3.dp)) {
            MonthGrid(
                month = month,
                rows = rows,
                calendar = cal,
                selected = selected,
                onSelect = onSelect,
                selectWeek = selectWeek,
                range = range,
            )
        }
    }
}

/** Waking time per category over [dates], largest first, for a composition strip. */
private fun composition(cal: CalendarView, dates: Sequence<LocalDate>): List<Pair<Category, Long>> {
    val totals = HashMap<Category, Long>()
    dates.forEach { d -> cal.days[d]?.wakingTotals?.forEach { (c, ms) -> totals[c] = (totals[c] ?: 0L) + ms } }
    return totals.entries.map { it.key to it.value }.filter { it.second > 0 }.sortedByDescending { it.second }
}

@Composable
private fun Strip(parts: List<Pair<Category, Long>>, modifier: Modifier) {
    Canvas(modifier.height(6.dp).clip(RoundedCornerShape(1.dp))) {
        val total = parts.sumOf { it.second }.toFloat()
        var x = 0f
        parts.forEach { (c, ms) ->
            val w = size.width * ms / total
            drawRect(c.color, Offset(x, 0f), Size(w, size.height))
            x += w
        }
    }
}

@Composable
private fun MonthChooser(cal: CalendarView, first: LocalDate, today: LocalDate, selected: YearMonth, onSelect: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(selected.year) }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$year", Modifier.weight(1f), style = Mono.Label, color = Ink.Text)
        val colors = IconButtonDefaults.iconButtonColors(contentColor = Ink.Text, disabledContentColor = Ink.Outline)
        IconButton(onClick = { year-- }, enabled = year > first.year, colors = colors) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
        IconButton(onClick = { year++ }, enabled = year < today.year, colors = colors) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..12).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { m ->
                    val ym = YearMonth.of(year, m)
                    val future = ym > YearMonth.from(today)
                    val parts = remember(cal, ym) { composition(cal, generateSequence(ym.atDay(1)) { it.plusDays(1) }.takeWhile { !it.isAfter(ym.atEndOfMonth()) }) }
                    val has = parts.isNotEmpty()
                    val name = ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
                    Column(
                        Modifier
                            .weight(1f)
                            .height(64.dp)
                            .then(if (ym == selected) Modifier.cornerBrackets(outsetX = 3.dp, outsetY = 3.dp) else Modifier)
                            .clip(RoundedCornerShape(2.dp))
                            .then(
                                when {
                                    future -> Modifier
                                    has -> Modifier.background(Ink.Surface3)
                                    else -> Modifier.background(Ink.Surface1)
                                },
                            )
                            .clickable(enabled = has, role = Role.Button) { onSelect(ym) }
                            .semantics { contentDescription = name + if (has) "" else ", nothing recorded" }
                            .padding(8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(name, style = MaterialTheme.typography.labelMedium, color = if (has) Ink.Text else Ink.Text3)
                        if (has) Strip(parts, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun YearChooser(cal: CalendarView, years: IntRange, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        years.reversed().forEach { y ->
            val parts = remember(cal, y) { composition(cal, cal.days.keys.asSequence().filter { it.year == y }) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .then(if (y == selected) Modifier.cornerBrackets(outsetX = 0.dp, outsetY = 0.dp) else Modifier)
                    .clickable(role = Role.Button) { onSelect(y) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("$y", Modifier.width(56.dp), style = Mono.Label, color = Ink.Text)
                if (parts.isNotEmpty()) Strip(parts, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            }
        }
    }
}
