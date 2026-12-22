package com.sbhatla.fourkw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.RuledDay
import com.sbhatla.fourkw.domain.Slice
import com.sbhatla.fourkw.domain.SliceKind
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

private val RowHeight = 14.dp
private val RulerWidth = 28.dp
private val LabelWidth = 136.dp
private val PhoneWidth = 4.dp
private val ColumnGap = 8.dp
private val KeyHeight = 26.dp

/** Minutes per line: unknown and pending lines are drawn as exactly this many short dashes, one per minute. */
private const val MINUTES_PER_LINE = 15

/** Share of a minute's width its dash covers; the rest is the gap that makes minutes countable. */
private const val DASH_FILL = 0.6f

/** Quarter hours of open ruler drawn after now. */
private const val AHEAD_ROWS = 6

/** Space under the last line so the detail panel never covers it. */
private val BottomRoom = 140.dp

/** One run of consecutive lines with the same meaning: positions are indices into the slice list. */
private class Run(val first: Int, val last: Int, val head: Slice)

/**
 * The day as one drawing: ruler, lines, labels, phone marks, selection and the present moment are
 * painted in a single pass on their own layer, so scrolling moves pixels instead of rebuilding rows.
 * Only runs (not individual 15-minute lines) get a touch target and a screen-reader label.
 */
@Composable
internal fun RuledDayView(day: DayView, onAnswer: (GapInfo) -> Unit, onEdit: (EditTarget) -> Unit, modifier: Modifier = Modifier) {
    val slices = remember(day) { RuledDay.slices(day) }
    if (slices.isEmpty()) return
    val zone = remember { ZoneId.systemDefault() }
    val runs = remember(slices) {
        val out = ArrayList<Run>()
        var start = 0
        slices.forEachIndexed { i, slice ->
            if (slice.runEnd) {
                out += Run(start, i, slices[start])
                start = i + 1
            }
        }
        out
    }
    val firstIndex = slices.first().index
    val dayRows = (day.window.durationMs / RuledDay.SLICE_MS).toInt()
    // Today shows a short stretch of bare ruler past now (open time, not unknown time), not the whole
    // remaining day: a scroll or fold never lands in hours of empty future.
    val rowCount = if (day.isToday) minOf(dayRows - firstIndex, slices.size + AHEAD_ROWS) else slices.size
    val minuteOfRow = remember(day.window, firstIndex, rowCount) {
        IntArray(rowCount) {
            val local = Instant.ofEpochMilli(day.window.start + (firstIndex + it) * RuledDay.SLICE_MS).atZone(zone)
            local.hour * 60 + local.minute
        }
    }

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val nameStyle = MaterialTheme.typography.labelSmall
    val labelWidthPx = with(density) { LabelWidth.roundToPx() }
    val labels: List<TextLayoutResult> = remember(runs, nameStyle, density) {
        runs.map { run -> measurer.measure(runLabel(run.head, zone, nameStyle), nameStyle, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = labelWidthPx)) }
    }
    val hourLabels = remember(density) { List(24) { measurer.measure("%02d".format(it), Mono.Tiny.copy(color = Ink.Text2)) } }
    val nowLabel = remember(day.observedUntil, day.isToday) {
        if (day.isToday) measurer.measure("NOW ${Format.time(day.observedUntil, zone)}", Mono.Tiny.copy(color = Ink.Text)) else null
    }
    val descriptions = remember(runs) { runs.map { runDescription(it, slices, zone) } }

    var selected by remember(day.date) { mutableStateOf<Run?>(null) }
    val scroll = rememberScrollState()

    LaunchedEffect(day.date) {
        val max = snapshotFlow { scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
        with(density) {
            val rowPx = RowHeight.toPx()
            val target = if (day.isToday) {
                val nowRows = (day.observedUntil - day.window.start - firstIndex * RuledDay.SLICE_MS).toFloat() / RuledDay.SLICE_MS
                KeyHeight.toPx() + nowRows * rowPx - scroll.viewportSize * 0.7f
            } else {
                val firstAwake = slices.indexOfFirst { it.category != Category.SLEEP }.coerceAtLeast(0)
                KeyHeight.toPx() + (firstAwake - 2) * rowPx
            }
            scroll.scrollTo(target.toInt().coerceIn(0, max))
        }
    }

    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(KeyHeight + RowHeight * rowCount + BottomRoom)) {
                LinesKey()
                Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                    drawDay(day, slices, runs, labels, hourLabels, nowLabel, minuteOfRow, firstIndex, selected)
                }
                runs.forEachIndexed { i, run ->
                    val description = descriptions[i]
                    Box(
                        Modifier
                            .offset(y = KeyHeight + RowHeight * run.first)
                            .fillMaxWidth()
                            .height(RowHeight * (run.last - run.first + 1))
                            .clickable(role = Role.Button) {
                                if (run.head.kind == SliceKind.PENDING) onAnswer(run.head.gap!!) else selected = if (selected === run) null else run
                            }
                            .semantics { contentDescription = description },
                    )
                }
            }
        }
        selected?.let { run ->
            RunDetail(run.head, onEdit = onEdit, onClose = { selected = null }, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

private fun DrawScope.drawDay(
    day: DayView,
    slices: List<Slice>,
    runs: List<Run>,
    labels: List<TextLayoutResult>,
    hourLabels: List<TextLayoutResult>,
    nowLabel: TextLayoutResult?,
    minuteOfRow: IntArray,
    firstIndex: Int,
    selected: Run?,
) {
    val rowPx = RowHeight.toPx()
    val top = KeyHeight.toPx()
    val gutter = Gutter.toPx()
    val gap = ColumnGap.toPx()
    val rulerRight = gutter + RulerWidth.toPx()
    val lineLeft = rulerRight + gap
    val phoneLeft = size.width - gutter - PhoneWidth.toPx()
    val labelLeft = phoneLeft - gap - LabelWidth.toPx()
    val lineRight = labelLeft - gap
    val lineSpan = lineRight - lineLeft
    val rows = minuteOfRow.size

    // Ruler: a spine, a fine tick per quarter hour, longer each hour, labelled every two hours.
    drawLine(Ink.Hairline, Offset(rulerRight - 0.5f, top), Offset(rulerRight - 0.5f, top + rows * rowPx), 1f)
    for (r in 0 until rows) {
        val cy = top + r * rowPx + rowPx / 2
        val minute = minuteOfRow[r]
        val major = minute % 120 == 0
        val hourMark = minute % 60 == 0
        val length = (if (major) 9.dp else if (hourMark) 6.dp else 3.dp).toPx()
        drawLine(if (major) Ink.Text3 else if (hourMark) Ink.Outline else Ink.Hairline, Offset(rulerRight - length, cy), Offset(rulerRight, cy), 1.dp.toPx())
        if (major) {
            val label = hourLabels[minute / 60]
            drawText(label, topLeft = Offset(rulerRight - 12.dp.toPx() - label.size.width, cy - label.size.height / 2f))
        }
    }

    // Lines: each slice draws only its own share of its quarter hour (late start, or now).
    // Unknown and pending time is one short dash per minute; a minute is drawn when its centre is covered.
    // Dashes are collected as start/end pairs and drawn in one call per colour.
    val unknownDashes = ArrayList<Offset>()
    val pendingDashes = ArrayList<Offset>()
    val pitch = lineSpan / MINUTES_PER_LINE
    val halfDash = pitch * DASH_FILL / 2
    slices.forEachIndexed { i, slice ->
        val boundary = day.window.start + slice.index * RuledDay.SLICE_MS
        val from = ((slice.interval.start - boundary).toFloat() / RuledDay.SLICE_MS).coerceIn(0f, 1f)
        val to = ((slice.interval.end - boundary).toFloat() / RuledDay.SLICE_MS).coerceIn(0f, 1f)
        val cy = top + i * rowPx + rowPx / 2
        val x0 = lineLeft + lineSpan * from
        val x1 = lineLeft + lineSpan * to
        when (slice.kind) {
            SliceKind.LIFE -> {
                val cap = 1.5.dp.toPx()
                drawLine(slice.block!!.color, Offset(x0 + cap, cy), Offset(x1 - cap, cy), 3.dp.toPx(), StrokeCap.Round)
            }
            SliceKind.UNKNOWN, SliceKind.PENDING -> {
                val dashes = if (slice.kind == SliceKind.PENDING) pendingDashes else unknownDashes
                for (m in 0 until MINUTES_PER_LINE) {
                    val centre = (m + 0.5f) / MINUTES_PER_LINE
                    if (centre < from || centre > to) continue
                    val cx = lineLeft + pitch * (m + 0.5f)
                    dashes += Offset(cx - halfDash, cy)
                    dashes += Offset(cx + halfDash, cy)
                }
            }
        }
        if (slice.phoneMs > 0) {
            val h = (rowPx * slice.phoneMs / RuledDay.SLICE_MS).coerceIn(3.dp.toPx(), rowPx)
            drawRect(Category.SCREEN.color, Offset(phoneLeft, cy - h / 2), Size(PhoneWidth.toPx(), h))
        }
    }

    val dashWidth = 2.dp.toPx()
    drawPoints(unknownDashes, PointMode.Lines, Ink.Unknown, dashWidth, StrokeCap.Butt)
    drawPoints(pendingDashes, PointMode.Lines, Ink.Red, dashWidth, StrokeCap.Butt)

    // Labels at the start of each run.
    runs.forEachIndexed { i, run ->
        val label = labels[i]
        val rowTop = top + run.first * rowPx
        drawText(label, topLeft = Offset(labelLeft, rowTop + (rowPx - label.size.height) / 2f))
    }

    // Selection: corner brackets around the run's lines.
    selected?.let { run ->
        val len = 7.dp.toPx()
        val w = 1.5.dp.toPx()
        val l = lineLeft - 5.dp.toPx()
        val r = lineRight + 5.dp.toPx()
        val t = top + run.first * rowPx + 2.dp.toPx()
        val b = top + (run.last + 1) * rowPx - 2.dp.toPx()
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(Ink.Text, Offset(x, y), Offset(x + dx * len, y), w, StrokeCap.Square)
            drawLine(Ink.Text, Offset(x, y), Offset(x, y + dy * len), w, StrokeCap.Square)
        }
        corner(l, t, 1f, 1f)
        corner(r, t, -1f, 1f)
        corner(l, b, 1f, -1f)
        corner(r, b, -1f, -1f)
    }

    // The present, placed at its exact minute.
    if (nowLabel != null) {
        val rowsSinceFirst = (day.observedUntil - day.window.start - firstIndex * RuledDay.SLICE_MS).toFloat() / RuledDay.SLICE_MS
        val y = top + rowsSinceFirst * rowPx
        val textLeft = size.width - gutter - nowLabel.size.width
        drawLine(Ink.Text, Offset(lineLeft, y), Offset(textLeft - 6.dp.toPx(), y), 1.dp.toPx())
        drawText(nowLabel, topLeft = Offset(textLeft, y - nowLabel.size.height / 2f))
    }
}

private fun runLabel(head: Slice, zone: ZoneId, nameStyle: androidx.compose.ui.text.TextStyle): AnnotatedString {
    val start = Format.time(head.run.start, zone)
    val range = if (head.ongoing) "$start–" else "$start–${Format.time(head.run.end, zone)}"
    val pending = head.kind == SliceKind.PENDING
    val name = when (head.kind) {
        SliceKind.LIFE -> head.block!!.label
        SliceKind.PENDING -> "Answer"
        SliceKind.UNKNOWN -> "Unknown"
    }
    return buildAnnotatedString {
        withStyle(nameStyle.toSpanStyle().copy(color = if (pending) Ink.Red else Ink.Text2)) { append(name) }
        withStyle(Mono.Small.toSpanStyle().copy(color = if (pending) Ink.Red else Ink.Text3)) { append(" $range") }
    }
}

private fun runDescription(run: Run, slices: List<Slice>, zone: ZoneId): String {
    val head = run.head
    val what = when (head.kind) {
        SliceKind.LIFE -> head.block!!.label
        SliceKind.PENDING -> "Unaccounted, tap to answer"
        SliceKind.UNKNOWN -> "Unknown"
    }
    val phone = if ((run.first..run.last).any { slices[it].phoneMs > 0 }) ", phone in use" else ""
    return "$what, ${Format.range(head.run, zone)}$phone"
}

/** How to read the lines: what one line is, and what the edge mark means. */
@Composable
private fun LinesKey() {
    Row(
        Modifier.fillMaxWidth().height(KeyHeight).padding(start = Gutter + RulerWidth + ColumnGap, end = Gutter, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Line = 15 min · dash = 1 min", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
        Text("Phone in use", style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(end = 6.dp))
        Box(Modifier.width(PhoneWidth).height(10.dp).background(Category.SCREEN.color))
    }
}

/** What a run is and where it came from, pinned above the bottom of the day so nothing below moves. */
@Composable
private fun RunDetail(head: Slice, onEdit: (EditTarget) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val block = head.block
    val source = when (block?.source) {
        BlockSource.MANUAL -> "Entered by you"
        BlockSource.SLEEP -> "Assumed from overnight idle time"
        BlockSource.LOCATION -> "From location"
        BlockSource.APP -> "From app usage"
        BlockSource.PHONE -> "Phone was unlocked"
        null -> "Nothing observed explains this time"
    }
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter, vertical = 10.dp)
            .background(Ink.Surface2, RoundedCornerShape(2.dp))
            .border(1.dp, Ink.Outline, RoundedCornerShape(2.dp))
            .padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                block?.let { listOf(it.label, it.subcategory?.label, it.category.label).filterNotNull().distinct().joinToString(" · ") } ?: "Unknown",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = Ink.Text,
            )
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close details", tint = Ink.Text2) }
        }
        Text("${Format.range(head.run)} · ${Format.duration(head.run.durationMs)}", style = Mono.Small, color = Ink.Text2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(source, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Ink.Text2)
            val action = when (block?.source) {
                null -> "Fill in"
                BlockSource.MANUAL -> "Edit"
                else -> "Correct"
            }
            TextButton(onClick = { onEdit(EditTarget(head.run, block)) }) { Text(action) }
        }
    }
}
