package com.sbhatla.fourkw.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.domain.wakingShares
import com.sbhatla.fourkw.util.Format
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

internal val Gutter: Dp = 16.dp

/** What the edit sheet corrects: a run's exact extent, and the entry behind it when there is one. */
internal data class EditTarget(val interval: Interval, val block: Block?)

@Composable
fun TimelineScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val day by viewModel.day.collectAsStateWithLifecycle()
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val selected by viewModel.date.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var weekMode by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var answering by remember { mutableStateOf<GapInfo?>(null) }

    val firstDayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }

    // The month folds to its selected week as one short animation, never tracking the finger:
    // scrolling the day only flips this flag, so a scroll never re-lays-out the screen.
    var folded by rememberSaveable { mutableStateOf(false) }
    val foldProgress = animateFloatAsState(if (folded) 1f else 0f, tween(220, easing = FastOutSlowInEasing), label = "fold")
    val foldAfterPx = with(LocalDensity.current) { 48.dp.toPx() }
    val autoFold = remember(foldAfterPx) {
        object : NestedScrollConnection {
            var travel = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                travel += consumed.y
                if (!folded && travel < -foldAfterPx) folded = true
                // Pulling down past the top of the day brings the month back.
                if (folded && available.y > 0f) folded = false
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                travel = 0f
                return Velocity.Zero
            }
        }
    }

    Column(modifier.fillMaxSize().nestedScroll(autoFold)) {
        if (!config.trackingEnabled || !permissions.complete) {
            Card(Modifier.fillMaxWidth().padding(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Observe my day", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(checked = config.trackingEnabled, onCheckedChange = viewModel::setTracking)
                    }
                    PermissionsPanel(permissions, onChanged = viewModel::refreshPermissions)
                }
            }
        }
        val cal = calendar ?: return@Column
        MonthHeader(
            cal = cal,
            selected = selected,
            firstDayOfWeek = firstDayOfWeek,
            weekMode = weekMode,
            folded = folded,
            fold = { foldProgress.value },
            onToggleFold = { folded = !folded },
            onSelect = viewModel::selectDate,
            onToday = viewModel::goToToday,
        )
        val current = day ?: return@Column
        ScaleSwitch(weekMode, onChange = { weekMode = it })
        GlanceHeader(current, cal, catalog, weekMode, firstDayOfWeek)
        RuledDayView(
            day = current,
            wholeDay = config.showWholeDay,
            phoneColor = catalog.category(Builtin.SCREEN).color,
            onAnswer = { answering = it },
            onEdit = { editing = it },
            onAdjust = { target, to -> target.block?.let { viewModel.adjust(target.interval, to, it) } },
            onSetWake = { at -> viewModel.setWake(current.date, at) },
        )
    }

    editing?.let { target ->
        EditSheet(
            target = target,
            catalog = catalog,
            onDismiss = { editing = null },
            onRelabel = { category, subcategory ->
                viewModel.relabel(target.interval, category, subcategory, null)
                editing = null
            },
            onDelete = {
                target.block?.activityId?.let(viewModel::deleteActivity)
                editing = null
            },
            onClear = {
                viewModel.clear(target.interval)
                editing = null
            },
        )
    }
    answering?.let { gap -> AnswerSheet(gap, catalog, viewModel, onDone = { answering = null }) }
}

@Composable
private fun MonthHeader(
    cal: CalendarView,
    selected: LocalDate,
    firstDayOfWeek: java.time.DayOfWeek,
    weekMode: Boolean,
    folded: Boolean,
    /** Fold progress 0..1; read only in layout and draw so the animation never recomposes the grid. */
    fold: () -> Float,
    onToggleFold: () -> Unit,
    onSelect: (LocalDate) -> Unit,
    onToday: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = cal.months.indexOf(YearMonth.from(selected)).coerceAtLeast(0)) { cal.months.size }
    val selectedMonth = YearMonth.from(selected)
    LaunchedEffect(selectedMonth) {
        val index = cal.months.indexOf(selectedMonth)
        if (index >= 0 && index != pager.currentPage) pager.animateScrollToPage(index)
    }
    val shownMonth = cal.months.getOrElse(pager.currentPage) { selectedMonth }
    val shownRows = remember(shownMonth) { monthRows(shownMonth, firstDayOfWeek) }

    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = Gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            DateTimeFormatter.ofPattern("MMMM yyyy").format(shownMonth).uppercase(Locale.getDefault()),
            style = Mono.Label,
            color = Ink.Text,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            weekCode(selected),
            Modifier.border(1.dp, Ink.Outline, RoundedCornerShape(2.dp)).padding(horizontal = 5.dp, vertical = 3.dp),
            style = Mono.Small,
            color = Ink.Text2,
        )
        Spacer(Modifier.weight(1f))
        if (selected != cal.today) TextButton(onClick = onToday) { Text("Today") }
        IconButton(onClick = onToggleFold) {
            Icon(
                Icons.Filled.KeyboardArrowUp,
                contentDescription = if (folded) "Show the whole month" else "Fold the month to this week",
                modifier = Modifier.graphicsLayer { rotationZ = 180f * fold() },
                tint = Ink.Text,
            )
        }
    }
    WeekdayHeader(firstDayOfWeek, Modifier.padding(horizontal = Gutter).padding(bottom = 4.dp))
    val fullHeight = gridHeight(shownRows.size) + 6.dp
    val foldedHeight = CellHeight + 6.dp
    Box(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            // The pager is always measured at full height; only the reported height animates.
            .layout { measurable, constraints ->
                val full = fullHeight.roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = full, maxHeight = full))
                val height = (full + (foldedHeight.roundToPx() - full) * fold()).roundToInt()
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
    ) {
        HorizontalPager(state = pager, userScrollEnabled = !folded, modifier = Modifier.fillMaxWidth().height(fullHeight)) { page ->
            val month = cal.months[page]
            val rows = remember(month) { monthRows(month, firstDayOfWeek) }
            val foldRow = rows.indexOfFirst { selected in it }.takeIf { it >= 0 && month == selectedMonth } ?: 0
            Box(Modifier.fillMaxSize().padding(horizontal = Gutter).padding(top = 3.dp)) {
                MonthGrid(
                    month = month,
                    rows = rows,
                    calendar = cal,
                    selected = selected,
                    onSelect = onSelect,
                    selectWeek = weekMode,
                    modifier = Modifier.graphicsLayer { translationY = -RowPitch.toPx() * foldRow * fold() },
                )
            }
        }
    }
}

/** Day or week scope for the waking-time ring. */
@Composable
private fun ScaleSwitch(weekMode: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter - 8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(false to "DAY", true to "WEEK").forEach { (week, label) ->
            val on = week == weekMode
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Tab) { onChange(week) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    Modifier.then(if (on) Modifier.cornerBrackets(length = 5.dp, outsetX = 5.dp, outsetY = 4.dp) else Modifier),
                    style = Mono.Small,
                    color = if (on) Ink.Text else Ink.Text3,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text("% of waking time", style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun GlanceHeader(day: DayView, cal: CalendarView, catalog: Catalog, weekMode: Boolean, firstDayOfWeek: java.time.DayOfWeek) {
    val shares = remember(day, cal, weekMode) {
        if (!weekMode) {
            day.wakingShares
        } else {
            val lead = (day.date.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
            val start = day.date.minusDays(lead.toLong())
            val week = (0L until 7L).mapNotNull { cal.days[start.plusDays(it)] }
            val totals = week.flatMap { it.wakingTotals }.groupBy({ it.first }, { it.second }).map { (c, ms) -> c to ms.sum() }
            wakingShares(totals, week.sumOf { it.wakingUnknownMs })
        }
    }
    val wakingMs = shares.sumOf { it.second }
    val weekStart = day.date.minusDays(((day.date.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(if (weekMode) weekCode(day.date) else "${day.date.dayOfMonth}", style = Mono.Display, color = Ink.Text)
            Text(
                if (weekMode) {
                    "${DateTimeFormatter.ofPattern("MMM d").format(weekStart).uppercase()}–${weekStart.plusDays(6).dayOfMonth}"
                } else {
                    "${day.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()).uppercase()} · D${day.date.dayOfYear}"
                },
                style = Mono.Small,
                color = Ink.Text2,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (wakingMs > 0) {
                Text(
                    "AWAKE ${hoursMinutes(wakingMs)}",
                    style = Mono.Small,
                    color = Ink.Text3,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (wakingMs > 0) {
            WakingRing(shares, wakingMs)
            Legend(shares, wakingMs, catalog.category(Builtin.OTHER), Modifier.weight(1f))
        } else {
            // One empty state: no ring claiming a measured zero.
            Text(
                when {
                    day.isToday -> "Nothing observed yet today."
                    weekMode -> "Nothing was recorded this week."
                    else -> "Nothing was recorded this day."
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text2,
            )
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hairline))
}

@Composable
private fun WakingRing(shares: List<Pair<Category?, Long>>, totalMs: Long) {
    val description = shares.joinToString { (c, ms) -> "${c?.label ?: "Unknown"} ${percent(ms, totalMs)}%" }
    Box(Modifier.size(72.dp).semantics { contentDescription = "Waking time: $description" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            if (totalMs <= 0) {
                drawArc(Ink.Hairline, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                return@Canvas
            }
            val gap = if (shares.size > 1) 2f else 0f
            var angle = -90f
            shares.forEach { (category, ms) ->
                val sweep = 360f * ms / totalMs
                if (sweep > gap) {
                    drawArc(category?.color ?: Ink.Unknown, angle + gap / 2, sweep - gap, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                }
                angle += sweep
            }
        }
        Text(if (totalMs >= HOUR) "${totalMs / HOUR}H" else "${totalMs / MINUTE}M", style = Mono.Figure, color = Ink.Text)
    }
}

@Composable
private fun Legend(shares: List<Pair<Category?, Long>>, totalMs: Long, other: Category, modifier: Modifier) {
    // Up to eight entries; anything smaller folds into "Rest" so the legend never scrolls.
    val shown = if (shares.size <= 8) shares else shares.take(7)
    val rest = shares.drop(shown.size).sumOf { it.second }
    val entries = shown.map { (c, ms) -> Triple(c, c?.label ?: "Unknown", ms) } +
        if (rest > 0) listOf(Triple(other, "Rest", rest)) else emptyList()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (category, name, ms) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Swatch(category)
                        Text(
                            name,
                            Modifier.padding(start = 5.dp).weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Text2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("${percent(ms, totalMs)}", style = Mono.Figure, color = Ink.Text)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A filled square for a category; unknown is a dashed outline, so it never reads as a grey category. */
@Composable
private fun Swatch(category: Category?) {
    Canvas(Modifier.size(8.dp)) {
        if (category != null) {
            drawRect(category.color)
        } else {
            val w = 1.dp.toPx()
            drawRect(
                Ink.Text3,
                topLeft = Offset(w / 2, w / 2),
                size = Size(size.width - w, size.height - w),
                style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 1.5.dp.toPx()))),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSheet(
    target: EditTarget,
    catalog: Catalog,
    onDismiss: () -> Unit,
    onRelabel: (Category, Subcategory?) -> Unit,
    onDelete: () -> Unit,
    /** Says nothing is known about this time. */
    onClear: () -> Unit,
) {
    var choice by remember(target) { mutableStateOf<Category?>(null) }
    var subChoice by remember(target) { mutableStateOf<Subcategory?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Ink.Surface2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("What was this?", style = MaterialTheme.typography.titleMedium)
            Text("${Format.range(target.interval)} · ${Format.duration(target.interval.durationMs)}", style = Mono.Small, color = Ink.Text2)
            CategoryPicker(catalog, choice, subChoice, onSelect = { c, s ->
                choice = c
                subChoice = s
            })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                when (target.block?.source) {
                    null -> Unit
                    BlockSource.MANUAL -> TextButton(onClick = onDelete) { Text("Remove entry") }
                    else -> TextButton(onClick = onClear) { Text("Mark unknown") }
                }
                Button(onClick = { choice?.let { onRelabel(it, subChoice) } }, enabled = choice != null) { Text("Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnswerSheet(gap: GapInfo, catalog: Catalog, viewModel: MainViewModel, onDone: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDone, containerColor = Ink.Surface2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("What were you doing?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            GapEditor(
                gap = gap,
                catalog = catalog,
                onSave = { category, subcategory, note ->
                    viewModel.fillGap(gap.id, category, subcategory, note)
                    onDone()
                },
                onLeaveUnknown = {
                    viewModel.dismissGap(gap.id)
                    onDone()
                },
            )
        }
    }
}

/** Week number in the same week convention the grid uses (the locale's first day of week). */
private fun weekCode(date: LocalDate): String =
    "W%02d".format(date.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear()))

private fun percent(ms: Long, total: Long): Int = if (total <= 0) 0 else ((ms * 100 + total / 2) / total).toInt()

private fun hoursMinutes(ms: Long): String = "%dH%02d".format(ms / HOUR, (ms % HOUR) / MINUTE)
