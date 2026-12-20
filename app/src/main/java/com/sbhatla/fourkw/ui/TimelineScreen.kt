package com.sbhatla.fourkw.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import com.sbhatla.fourkw.domain.RuledDay
import com.sbhatla.fourkw.domain.Slice
import com.sbhatla.fourkw.domain.SliceKind
import com.sbhatla.fourkw.domain.wakingShares
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

private val Gutter: Dp = 16.dp
private val RowHeight: Dp = 14.dp
private val RulerWidth: Dp = 28.dp
private val LabelWidth: Dp = 136.dp
private val PhoneWidth: Dp = 4.dp
private val ColumnGap: Dp = 8.dp

/** What the edit sheet corrects: a run's exact extent, and the entry behind it when there is one. */
private data class EditTarget(val interval: Interval, val block: Block?)

@Composable
fun TimelineScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val day by viewModel.day.collectAsStateWithLifecycle()
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val selected by viewModel.date.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    var weekMode by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var answering by remember { mutableStateOf<GapInfo?>(null) }

    // How far the month has folded towards its selected week, in px; driven by the day list's scroll.
    val density = LocalDensity.current
    val firstDayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val selectedRows = remember(selected) { monthRows(YearMonth.from(selected), firstDayOfWeek) }
    val maxFoldPx = with(density) { (gridHeight(selectedRows.size) - CellHeight).toPx() }
    var foldPx by rememberSaveable { mutableFloatStateOf(0f) }
    val fold = if (maxFoldPx > 0f) (foldPx / maxFoldPx).coerceIn(0f, 1f) else 0f
    val scope = rememberCoroutineScope()
    val folding = remember(maxFoldPx) {
        object : NestedScrollConnection {
            /** A gesture that started folding stays a fold gesture: its remainder and fling never scroll the day. */
            var foldingGesture = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f) return Offset.Zero
                if (foldPx < maxFoldPx) foldingGesture = true
                if (!foldingGesture) return Offset.Zero
                foldPx = (foldPx - available.y).coerceAtMost(maxFoldPx)
                return available
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f) return Offset.Zero
                val next = (foldPx - available.y).coerceAtLeast(0f)
                val used = foldPx - next
                foldPx = next
                return Offset(0f, used)
            }

            override suspend fun onPreFling(available: Velocity): Velocity =
                if (foldingGesture) available.also { foldingGesture = false } else Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                foldingGesture = false
                return Velocity.Zero
            }
        }
    }
    fun toggleFold() {
        scope.launch { animate(foldPx, if (fold > 0.5f) 0f else maxFoldPx) { value, _ -> foldPx = value } }
    }

    Column(modifier.fillMaxSize().nestedScroll(folding)) {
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
            fold = fold,
            onToggleFold = ::toggleFold,
            onSelect = viewModel::selectDate,
            onToday = viewModel::goToToday,
        )
        val current = day ?: return@Column
        ScaleSwitch(weekMode, onChange = { weekMode = it })
        GlanceHeader(current, cal, weekMode, firstDayOfWeek)
        RuledDayList(
            day = current,
            folded = fold >= 1f,
            onAnswer = { answering = it },
            onEdit = { editing = it },
        )
    }

    editing?.let { target ->
        EditSheet(
            target = target,
            onDismiss = { editing = null },
            onRelabel = { category ->
                viewModel.relabel(target.interval, category, null)
                editing = null
            },
            onDelete = {
                target.block?.activityId?.let(viewModel::deleteActivity)
                editing = null
            },
        )
    }
    answering?.let { gap -> AnswerSheet(gap, viewModel, onDone = { answering = null }) }
}

@Composable
private fun MonthHeader(
    cal: CalendarView,
    selected: LocalDate,
    firstDayOfWeek: java.time.DayOfWeek,
    weekMode: Boolean,
    fold: Float,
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
                contentDescription = if (fold > 0.5f) "Show the whole month" else "Fold the month to this week",
                modifier = Modifier.rotate(180f * fold),
                tint = Ink.Text,
            )
        }
    }
    WeekdayHeader(firstDayOfWeek, Modifier.padding(horizontal = Gutter).padding(bottom = 4.dp))
    val fullHeight = gridHeight(shownRows.size)
    Box(Modifier.fillMaxWidth().height(lerp(fullHeight, CellHeight, fold) + 6.dp).clipToBounds()) {
        HorizontalPager(state = pager, userScrollEnabled = fold < 0.05f, modifier = Modifier.fillMaxSize()) { page ->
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
                    modifier = Modifier
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .offset(y = -RowPitch * foldRow * fold),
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
private fun GlanceHeader(day: DayView, cal: CalendarView, weekMode: Boolean, firstDayOfWeek: java.time.DayOfWeek) {
    val shares = remember(day, cal, weekMode) {
        if (!weekMode) {
            day.wakingShares
        } else {
            val lead = (day.date.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
            val start = day.date.minusDays(lead.toLong())
            val week = (0L until 7L).mapNotNull { cal.days[start.plusDays(it)] }
            val totals = week.flatMap { it.segments }.groupBy({ it.first }, { it.second }).map { (c, ms) -> c to ms.sum() }
            wakingShares(totals, week.sumOf { it.unknownMs })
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
            Legend(shares, wakingMs, Modifier.weight(1f))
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
private fun Legend(shares: List<Pair<Category?, Long>>, totalMs: Long, modifier: Modifier) {
    // Up to eight entries; anything smaller folds into "Rest" so the legend never scrolls.
    val shown = if (shares.size <= 8) shares else shares.take(7)
    val rest = shares.drop(shown.size).sumOf { it.second }
    val entries = shown.map { (c, ms) -> Triple(c, c?.shortLabel ?: "Unknown", ms) } +
        if (rest > 0) listOf(Triple(Category.OTHER, "Rest", rest)) else emptyList()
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

@Composable
private fun RuledDayList(day: DayView, folded: Boolean, onAnswer: (GapInfo) -> Unit, onEdit: (EditTarget) -> Unit) {
    val slices = remember(day) { RuledDay.slices(day) }
    var selectedRun by remember(day.date) { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }

    // Re-anchored after folding too: the list's viewport changes height with the month.
    LaunchedEffect(day.date, slices.isNotEmpty(), folded) {
        if (slices.isEmpty()) return@LaunchedEffect
        val viewport = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        val rowPx = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.takeIf { it > 0 } ?: 1
        val target = if (day.isToday) {
            // Now sits near the bottom: the day so far reads downwards into the present.
            (slices.size + 2 - viewport / rowPx + 2).coerceAtLeast(0)
        } else {
            (slices.indexOfFirst { it.category != Category.SLEEP } - 2).coerceAtLeast(0)
        }
        listState.scrollToItem(target)
    }

    // The header already says nothing was recorded; the empty list stays empty.
    if (slices.isEmpty()) return

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 24.dp)) {
        item(key = "key") { LinesKey() }
        items(slices, key = { it.index }) { slice ->
            RuledLine(
                slice = slice,
                day = day,
                zone = zone,
                selected = slice.runId == selectedRun,
                onClick = {
                    when (slice.kind) {
                        SliceKind.PENDING -> onAnswer(slice.gap!!)
                        else -> selectedRun = if (selectedRun == slice.runId) null else slice.runId
                    }
                },
            )
            if (slice.runEnd && slice.runId == selectedRun) RunDetail(slice, onEdit)
        }
        if (day.isToday) {
            item(key = "now") { NowLine(day.observedUntil, zone) }
            // The rest of today as bare ruler: open time, not unknown time.
            val firstAhead = slices.last().index + 1
            val total = (day.window.durationMs / RuledDay.SLICE_MS).toInt()
            items((firstAhead until total).toList(), key = { "ahead-$it" }) { index ->
                val local = Instant.ofEpochMilli(day.window.start + index * RuledDay.SLICE_MS).atZone(zone)
                Row(Modifier.fillMaxWidth().height(RowHeight).padding(horizontal = Gutter)) {
                    RulerTick(local.hour * 60 + local.minute, local.hour)
                }
            }
        }
    }
}

@Composable
private fun RuledLine(slice: Slice, day: DayView, zone: ZoneId, selected: Boolean, onClick: () -> Unit) {
    val boundary = day.window.start + slice.index * RuledDay.SLICE_MS
    val local = remember(boundary) { Instant.ofEpochMilli(boundary).atZone(zone) }
    val minute = local.hour * 60 + local.minute
    // A slice can start late (tracking began mid-slice) or end early (now): draw only its own share of the line.
    val from = ((slice.interval.start - boundary).toFloat() / RuledDay.SLICE_MS).coerceIn(0f, 1f)
    val to = ((slice.interval.end - boundary).toFloat() / RuledDay.SLICE_MS).coerceIn(0f, 1f)
    val description = remember(slice) { lineDescription(slice, zone) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = Gutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
    ) {
        RulerTick(minute, local.hour)
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(if (selected) Modifier.cornerBrackets(outsetX = 5.dp, outsetY = (-2).dp, top = slice.runStart, bottom = slice.runEnd) else Modifier),
        ) {
            val y = size.height / 2
            val start = size.width * from
            val end = size.width * to
            val cap = 1.5.dp.toPx()
            when (slice.kind) {
                SliceKind.LIFE -> drawLine(slice.category!!.color, Offset(start + cap, y), Offset(end - cap, y), 3.dp.toPx(), StrokeCap.Round)
                SliceKind.UNKNOWN -> drawLine(Ink.Unknown, Offset(start, y), Offset(end, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                SliceKind.PENDING -> drawLine(Ink.Red, Offset(start, y), Offset(end, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            }
        }
        Box(Modifier.width(LabelWidth)) {
            if (slice.runStart) RunLabel(slice, zone)
        }
        Canvas(Modifier.width(PhoneWidth).fillMaxHeight()) {
            if (slice.phoneMs > 0) {
                val h = (size.height * slice.phoneMs / RuledDay.SLICE_MS).coerceIn(3.dp.toPx(), size.height)
                drawRect(Category.PHONE.color, Offset(0f, (size.height - h) / 2), Size(size.width, h))
            }
        }
    }
}

/** The hour axis as a ruler: a fine tick per quarter, longer each hour, labelled every two hours. */
@Composable
private fun RulerTick(minuteOfDay: Int, hour: Int) {
    val major = minuteOfDay % 120 == 0
    val hourMark = minuteOfDay % 60 == 0
    Box(Modifier.width(RulerWidth).fillMaxHeight()) {
        Canvas(Modifier.fillMaxSize()) {
            drawLine(Ink.Hairline, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f)
            val length = when {
                major -> 9.dp
                hourMark -> 6.dp
                else -> 3.dp
            }.toPx()
            drawLine(if (major) Ink.Text3 else if (hourMark) Ink.Outline else Ink.Hairline, Offset(size.width - length, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        }
        if (major) {
            Text(
                "%02d".format(hour),
                Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
                style = Mono.Tiny,
                color = Ink.Text2,
            )
        }
    }
}

@Composable
private fun RunLabel(slice: Slice, zone: ZoneId) {
    val start = Format.time(slice.run.start, zone)
    val range = if (slice.ongoing) "$start–" else "$start–${Format.time(slice.run.end, zone)}"
    val name = when (slice.kind) {
        SliceKind.LIFE -> slice.block!!.label
        SliceKind.PENDING -> "Answer"
        SliceKind.UNKNOWN -> "Unknown"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            color = if (slice.kind == SliceKind.PENDING) Ink.Red else Ink.Text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(" $range", style = Mono.Small, color = if (slice.kind == SliceKind.PENDING) Ink.Red else Ink.Text3, maxLines = 1)
    }
}

@Composable
private fun RunDetail(slice: Slice, onEdit: (EditTarget) -> Unit) {
    val block = slice.block
    val source = when (block?.source) {
        BlockSource.MANUAL -> "Entered by you"
        BlockSource.SLEEP -> "Assumed from overnight idle time"
        BlockSource.LOCATION -> "From location"
        BlockSource.PHONE -> "Phone was unlocked"
        null -> "Nothing observed explains this time"
    }
    Row(Modifier.fillMaxWidth().padding(start = Gutter + RulerWidth + ColumnGap, end = Gutter, top = 2.dp, bottom = 6.dp)) {
        Column(
            Modifier
                .weight(1f)
                .border(1.dp, Ink.Hairline, RoundedCornerShape(2.dp))
                .background(Ink.Surface1, RoundedCornerShape(2.dp))
                .padding(start = 10.dp, top = 8.dp, bottom = 2.dp, end = 4.dp),
        ) {
            Text(
                listOfNotNull(block?.label, block?.category?.label?.takeIf { it != block.label }).joinToString(" · ").ifEmpty { "Unknown" },
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text,
            )
            Text(
                "${Format.range(slice.run)} · ${Format.duration(slice.run.durationMs)}",
                style = Mono.Small,
                color = Ink.Text2,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(source, style = MaterialTheme.typography.bodySmall, color = Ink.Text2, modifier = Modifier.padding(top = 2.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                val action = when (block?.source) {
                    null -> "Fill in"
                    BlockSource.MANUAL -> "Edit"
                    else -> "Correct"
                }
                TextButton(onClick = { onEdit(EditTarget(slice.run, block)) }) { Text(action) }
            }
        }
    }
}

/** How to read the lines: what one line is, and what the edge mark means. */
@Composable
private fun LinesKey() {
    Row(
        Modifier.fillMaxWidth().padding(start = Gutter + RulerWidth + ColumnGap, end = Gutter, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("One line per 15 min", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
        Text("Phone in use", style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(end = 6.dp))
        Box(Modifier.width(PhoneWidth).height(10.dp).background(Category.PHONE.color))
    }
}

@Composable
private fun NowLine(now: Long, zone: ZoneId) {
    Row(
        Modifier.fillMaxWidth().height(20.dp).padding(start = Gutter + RulerWidth + ColumnGap, end = Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(Ink.Text))
        Text("NOW ${Format.time(now, zone)}", style = Mono.Tiny, color = Ink.Text, modifier = Modifier.padding(start = 6.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSheet(target: EditTarget, onDismiss: () -> Unit, onRelabel: (Category) -> Unit, onDelete: () -> Unit) {
    var choice by remember(target) { mutableStateOf<Category?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Ink.Surface2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("What was this?", style = MaterialTheme.typography.titleMedium)
            Text("${Format.range(target.interval)} · ${Format.duration(target.interval.durationMs)}", style = Mono.Small, color = Ink.Text2)
            CategoryChips(selected = choice, onSelect = { choice = it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (target.block?.source == BlockSource.MANUAL) TextButton(onClick = onDelete) { Text("Remove entry") }
                Button(onClick = { choice?.let(onRelabel) }, enabled = choice != null) { Text("Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnswerSheet(gap: GapInfo, viewModel: MainViewModel, onDone: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDone, containerColor = Ink.Surface2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("What were you doing?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            GapEditor(
                gap = gap,
                onSave = { category, note ->
                    viewModel.fillGap(gap.id, category, note)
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

private fun lineDescription(slice: Slice, zone: ZoneId): String {
    val what = when (slice.kind) {
        SliceKind.LIFE -> slice.block!!.label
        SliceKind.PENDING -> "Unaccounted, tap to answer"
        SliceKind.UNKNOWN -> "Unknown"
    }
    val phone = if (slice.phoneMs > 0) ", phone in use" else ""
    return "$what, ${Format.range(slice.interval, zone)}$phone"
}

/** Week number in the same week convention the grid uses (the locale's first day of week). */
private fun weekCode(date: LocalDate): String =
    "W%02d".format(date.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear()))

private fun percent(ms: Long, total: Long): Int = if (total <= 0) 0 else ((ms * 100 + total / 2) / total).toInt()

private fun hoursMinutes(ms: Long): String = "%dH%02d".format(ms / HOUR, (ms % HOUR) / MINUTE)
