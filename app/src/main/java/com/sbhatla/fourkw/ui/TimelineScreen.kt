package com.sbhatla.fourkw.ui

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.sbhatla.fourkw.domain.VacationStatus
import com.sbhatla.fourkw.domain.wakingShares
import com.sbhatla.fourkw.util.Format
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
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
    val vacation by viewModel.vacation.collectAsStateWithLifecycle()
    val focus by viewModel.timelineFocus.collectAsStateWithLifecycle()
    val lanes by viewModel.lanes.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var weekMode by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var helpingDevice by remember { mutableStateOf<Long?>(null) }
    var answering by remember { mutableStateOf<GapInfo?>(null) }

    val firstDayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }

    // The month and the day header fold away as one short animation, never tracking the finger, leaving the
    // compact day strip: scrolling the day only flips this flag, so a scroll never re-lays-out the screen.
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

    val undo = LocalUndo.current
    Column(modifier.fillMaxSize().nestedScroll(autoFold)) {
        if (!config.trackingEnabled || !permissions.complete) {
            // Only what still needs doing: the switch, and any grant that is missing.
            Card(Modifier.fillMaxWidth().padding(12.dp)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Observe my day", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        InkSwitch(checked = config.trackingEnabled, onCheckedChange = viewModel::setTracking)
                    }
                    PermissionsPanel(permissions, onChanged = viewModel::refreshPermissions, onlyMissing = true)
                }
            }
        }
        val cal = calendar
        if (cal == null) {
            // Still reading the days: the bar and an empty month, so nothing jumps when they arrive.
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    DateTimeFormatter.ofPattern("MMMM yyyy").format(selected).uppercase(Locale.getDefault()),
                    style = Mono.Label,
                    color = Ink.Text,
                )
            }
            Box(Modifier.padding(horizontal = Gutter).padding(top = 18.dp).fillMaxWidth().height(gridHeight(5)).background(Ink.Surface1, RoundedCornerShape(2.dp)))
            return@Column
        }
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
            belowBar = {
                vacation?.let { VacationLine(it, catalog.category(Builtin.VACATION).color, onEnd = { viewModel.setVacation(false) }) }
            },
        )
        val current = day ?: return@Column
        val shares = remember(current, cal, weekMode) { shares(current, cal, weekMode, firstDayOfWeek) }
        Column(Modifier.foldAway({ foldProgress.value })) {
            ScaleSwitch(weekMode, onChange = { weekMode = it })
            ShareHeader(current, shares, weekMode, firstDayOfWeek, catalog)
        }
        FoldedDayStrip(current, shares, weekMode, firstDayOfWeek, fold = { foldProgress.value }, onUnfold = { folded = false })
        RuledDayView(
            day = current,
            wholeDay = config.showWholeDay,
            plainBarColor = catalog.category(Builtin.SCREEN).color,
            lanes = lanes,
            syncing = syncing,
            onSyncDevice = { lane ->
                viewModel.syncDevice(lane.id) { error ->
                    Toast.makeText(context, error?.let { "${lane.name}: $it" } ?: "${lane.name} synced", Toast.LENGTH_SHORT).show()
                }
            },
            onDeviceHelp = { helpingDevice = it.id },
            onMoveLane = viewModel::moveLane,
            onAnswer = { answering = it },
            onEdit = { editing = it },
            onAdjust = { target, to -> target.block?.let { viewModel.adjust(target.interval, to, it) } },
            onSetWake = { at -> viewModel.setWake(current.date, at) },
            focus = focus,
            onFocusHandled = viewModel::consumeTimelineFocus,
        )
    }

    helpingDevice?.let { id -> DeviceHelpSheet(viewModel, id, onDismiss = { helpingDevice = null }) }
    editing?.let { target ->
        val block = target.block
        PickSheet(
            title = "What was this?",
            interval = target.interval,
            catalog = catalog,
            initial = block,
            onDismiss = { editing = null },
            onSave = { category, subcategory, note ->
                viewModel.relabel(target.interval, category, subcategory, note)
                editing = null
            },
            secondary = when {
                block == null -> null
                block.source == BlockSource.MANUAL && block.activityId != null -> "Remove entry" to {
                    viewModel.deleteActivity(block.activityId) { undo.offer("Entry removed", it) }
                    editing = null
                }
                else -> "Mark unknown" to {
                    viewModel.clear(target.interval) { undo.offer("Marked unknown", it) }
                    editing = null
                }
            },
        )
    }
    answering?.let { gap ->
        PickSheet(
            title = "What were you doing?",
            interval = gap.interval,
            catalog = catalog,
            onDismiss = { answering = null },
            onSave = { category, subcategory, note ->
                viewModel.fillGap(gap.id, category, subcategory, note)
                answering = null
            },
            secondary = "Leave unknown" to {
                viewModel.dismissGap(gap.id)
                answering = null
            },
        )
    }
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
    /** Status that belongs to the whole screen, between the bar and the month. */
    belowBar: @Composable () -> Unit,
) {
    val pager = rememberPagerState(initialPage = cal.months.indexOf(YearMonth.from(selected)).coerceAtLeast(0)) { cal.months.size }
    val selectedMonth = YearMonth.from(selected)
    LaunchedEffect(selectedMonth) {
        val index = cal.months.indexOf(selectedMonth)
        if (index >= 0 && index != pager.currentPage) pager.animateScrollToPage(index)
    }
    val shownMonth = cal.months.getOrElse(pager.currentPage) { selectedMonth }
    val shownRows = remember(shownMonth) { monthRows(shownMonth, firstDayOfWeek) }

    Row(
        Modifier.fillMaxWidth().foldAway(fold).height(56.dp).padding(start = Gutter, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
    // Vacation status belongs to the whole screen, so it stays when the month folds away.
    belowBar()
    Column(Modifier.fillMaxWidth().foldAway(fold)) {
        WeekdayHeader(firstDayOfWeek, Modifier.padding(horizontal = Gutter).padding(bottom = 4.dp))
        HorizontalPager(
            state = pager,
            userScrollEnabled = !folded,
            modifier = Modifier.fillMaxWidth().height(gridHeight(shownRows.size) + 6.dp),
        ) { page ->
            val month = cal.months[page]
            val rows = remember(month) { monthRows(month, firstDayOfWeek) }
            Box(Modifier.fillMaxSize().padding(horizontal = Gutter).padding(top = 3.dp)) {
                MonthGrid(
                    month = month,
                    rows = rows,
                    calendar = cal,
                    selected = selected,
                    onSelect = onSelect,
                    selectWeek = weekMode,
                )
            }
        }
    }
}

/**
 * Folds content away as [fold] runs 0 to 1 (or brings it in, with [appear]). The content is measured
 * whole and clipped to its share of that height, so nothing inside reflows while it moves; [fold] is
 * read only in layout and draw, so the animation never recomposes. Where the screen is too short for it,
 * the content stays pinned to the top and its bottom is cut off.
 */
private fun Modifier.foldAway(fold: () -> Float, appear: Boolean = false): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val shown = if (appear) fold() else 1f - fold()
        val height = (placeable.height * shown).roundToInt().coerceAtMost(constraints.maxHeight)
        layout(placeable.width, height) { placeable.placeRelative(0, 0) }
    }
    .graphicsLayer { alpha = if (appear) fold() else 1f - fold() }

/**
 * The day while the month is folded away: the date, the day code and time awake, the waking shares as one
 * bar with the largest three named, and the way back to the month.
 */
@Composable
private fun FoldedDayStrip(
    day: DayView,
    shares: List<Pair<Category?, Long>>,
    weekMode: Boolean,
    firstDayOfWeek: java.time.DayOfWeek,
    fold: () -> Float,
    onUnfold: () -> Unit,
) {
    val wakingMs = shares.sumOf { it.second }
    Column(Modifier.fillMaxWidth().foldAway(fold, appear = true)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = Gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // A week code is three times the width of a date, so it steps down to keep room for the shares.
            val titleSize = if (weekMode) 20.sp else 28.sp
            Text(headerTitle(day, weekMode), style = Mono.Display.copy(fontSize = titleSize, lineHeight = titleSize), color = Ink.Text)
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(headerCode(day, weekMode, firstDayOfWeek), style = Mono.Small, color = Ink.Text2)
                if (wakingMs > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Awake ", style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
                        Text(durationText(wakingMs), style = Mono.Small, color = Ink.Text2)
                    }
                }
            }
            if (wakingMs > 0) ShareStrip(shares, wakingMs, Modifier.weight(1f).padding(start = 18.dp)) else Spacer(Modifier.weight(1f))
            IconButton(onClick = onUnfold) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Show the month", tint = Ink.Text)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hairline))
    }
}

/** The waking shares as one bar, in the legend's order with unknown as minute dashes, and the largest three with their percentages. */
@Composable
private fun ShareStrip(shares: List<Pair<Category?, Long>>, totalMs: Long, modifier: Modifier) {
    val description = shares.joinToString { (c, ms) -> "${c?.label ?: "Unknown"} ${percent(ms, totalMs)}%" }
    Column(modifier.semantics { contentDescription = "Waking time: $description" }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            val gap = 2.dp.toPx()
            val dash = 2.dp.toPx()
            val dashStep = 3.5.dp.toPx()
            val usable = size.width - gap * (shares.size - 1)
            var x = 0f
            shares.forEach { (category, ms) ->
                val w = usable * ms / totalMs
                if (category != null) {
                    drawRect(category.color, Offset(x, 0f), Size(w, size.height))
                } else {
                    var dx = 0f
                    while (dx < w) {
                        drawRect(Ink.Unknown, Offset(x + dx, 0f), Size(minOf(dash, w - dx), size.height))
                        dx += dashStep
                    }
                }
                x += w + gap
            }
        }
        FittingRow(gap = 10.dp, minEntry = 48.dp) {
            shares.sortedByDescending { it.second }.take(3).forEach { (category, ms) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Swatch(category)
                    // The name gives way to the figure: a cut name still has its percentage.
                    Text(
                        category?.label ?: "Unknown",
                        Modifier.weight(1f, fill = false).padding(start = 4.dp, end = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("${percent(ms, totalMs)}", style = Mono.Figure, color = Ink.Text, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Entries left to right, each given the room that is left, while that room still holds a swatch, a few
 * letters and a figure; entries past that are left out rather than cut to a sliver.
 */
@Composable
private fun FittingRow(gap: Dp, minEntry: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val minPx = minEntry.roundToPx()
        val placed = ArrayList<Pair<Placeable, Int>>()
        var x = 0
        for (m in measurables) {
            val room = constraints.maxWidth - x
            if (room < minPx) break
            val p = m.measure(Constraints(maxWidth = room))
            placed += p to x
            x += p.width + gapPx
        }
        val height = placed.maxOfOrNull { it.first.height } ?: 0
        layout(constraints.maxWidth, height) { placed.forEach { (p, px) -> p.placeRelative(px, (height - p.height) / 2) } }
    }
}

/**
 * Vacation mode is on: a ruled line in the vacation colour, since when, and the way to end it.
 * Once the owner is seen back home it asks instead.
 */
@Composable
private fun VacationLine(status: VacationStatus, color: Color, onEnd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = Gutter, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.width(24.dp).height(3.dp)) {
            drawLine(color, Offset(size.height / 2, size.height / 2), Offset(size.width - size.height / 2, size.height / 2), size.height, StrokeCap.Round)
        }
        val back = status.backHomeAt
        Text(
            if (back != null) "Back home" else "On vacation",
            Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.labelLarge,
            color = Ink.Text,
        )
        val zone = ZoneId.systemDefault()
        val sinceToday = Instant.ofEpochMilli(status.since).atZone(zone).toLocalDate() == LocalDate.now(zone)
        val since = when {
            back != null -> Format.time(back)
            sinceToday -> Format.time(status.since)
            else -> Format.dayTime(status.since).uppercase(Locale.getDefault())
        }
        Text(
            "SINCE $since",
            Modifier.padding(start = 8.dp).weight(1f),
            style = Mono.Small,
            color = Ink.Text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onEnd) { Text(if (back != null) "End vacation" else "End") }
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
                    .selectable(selected = on, role = Role.Tab) { onChange(week) }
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

/** Waking time per category for the day, or for its week in week mode. */
private fun shares(day: DayView, cal: CalendarView, weekMode: Boolean, firstDayOfWeek: java.time.DayOfWeek): List<Pair<Category?, Long>> {
    if (!weekMode) return day.wakingShares
    val start = weekStart(day.date, firstDayOfWeek)
    val week = (0L until 7L).mapNotNull { cal.days[start.plusDays(it)] }
    val totals = week.flatMap { it.wakingTotals }.groupBy({ it.first }, { it.second }).map { (c, ms) -> c to ms.sum() }
    return wakingShares(totals, week.sumOf { it.wakingUnknownMs })
}

private fun weekStart(date: LocalDate, firstDayOfWeek: java.time.DayOfWeek): LocalDate =
    date.minusDays(((date.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())

/** The header's large figure: the day of the month, or the week code in week mode. */
private fun headerTitle(day: DayView, weekMode: Boolean): String = if (weekMode) weekCode(day.date) else "${day.date.dayOfMonth}"

/** Under the large figure: "WED · D364", or the week's dates in week mode. */
private fun headerCode(day: DayView, weekMode: Boolean, firstDayOfWeek: java.time.DayOfWeek): String = if (weekMode) {
    val start = weekStart(day.date, firstDayOfWeek)
    "${DateTimeFormatter.ofPattern("MMM d").format(start).uppercase()}–${start.plusDays(6).dayOfMonth}"
} else {
    "${day.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()).uppercase()} · D${day.date.dayOfYear}"
}

@Composable
private fun ShareHeader(day: DayView, shares: List<Pair<Category?, Long>>, weekMode: Boolean, firstDayOfWeek: java.time.DayOfWeek, catalog: Catalog) {
    val wakingMs = shares.sumOf { it.second }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(headerTitle(day, weekMode), style = Mono.Display, color = Ink.Text)
            Text(
                headerCode(day, weekMode, firstDayOfWeek),
                style = Mono.Small,
                color = Ink.Text2,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (wakingMs > 0) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Awake ", style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
                    Text(durationText(wakingMs), style = Mono.Small, color = Ink.Text2)
                }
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
        Text(if (totalMs >= HOUR) hoursText(totalMs) else durationText(totalMs, 0.62f), style = Mono.Figure, color = Ink.Text)
    }
}

@Composable
private fun Legend(shares: List<Pair<Category?, Long>>, totalMs: Long, other: Category, modifier: Modifier) {
    // Up to eight entries; anything smaller folds into "Rest" so the legend never scrolls.
    val shown = if (shares.size <= 8) shares else shares.take(7)
    val rest = shares.drop(shown.size).sumOf { it.second }
    val entries = shown.map { (c, ms) -> Triple(c, c?.label ?: "Unknown", ms) } +
        if (rest > 0) listOf(Triple(other, "Rest", rest)) else emptyList()
    // Up to six fit beside the ring in one column, with room for whole names; only more need two.
    val columns = if (entries.size <= 6) 1 else 2
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (entries.size > 4) 2.dp else 3.dp)) {
        entries.chunked(columns).forEach { pair ->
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
                if (pair.size < columns) Spacer(Modifier.weight(1f))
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

/**
 * Week number in the same week convention the grid uses (the locale's first day of week). A week that
 * already belongs to next year (or still to last year) says which: "W01·27" on 29 December 2026.
 */
internal fun weekCode(date: LocalDate): String {
    val fields = WeekFields.of(Locale.getDefault())
    val week = "W%02d".format(date.get(fields.weekOfWeekBasedYear()))
    val year = date.get(fields.weekBasedYear())
    return if (year == date.year) week else "$week·%02d".format(year % 100)
}

private fun percent(ms: Long, total: Long): Int = if (total <= 0) 0 else ((ms * 100 + total / 2) / total).toInt()

