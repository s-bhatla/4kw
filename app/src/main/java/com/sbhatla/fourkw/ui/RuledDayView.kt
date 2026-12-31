package com.sbhatla.fourkw.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.DeviceActivity
import com.sbhatla.fourkw.domain.DeviceLane
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import com.sbhatla.fourkw.domain.RuledDay
import com.sbhatla.fourkw.domain.Slice
import com.sbhatla.fourkw.domain.SliceKind
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val RowHeight = 14.dp
private val RulerWidth = 28.dp

/** The lines keep one width on every screen, so a minute is always the same length (4.8dp). */
private val LineWidth = 48.dp
private val LabelWidth = 100.dp
private val PhoneWidth = 4.dp

/** A computer's bar at a whole line of use; the app's name follows it when the lane has room. */
private val LaneBarWidth = 30.dp
private val LaneBarHeight = 4.dp
private val LaneNameGap = 4.dp

/** Narrower than this, a lane drops its app names and keeps only its bar. */
private val LaneNameMin = 36.dp

/** The phone's icon is centred over its edge mark in a box this wide. */
private val PhoneHeadWidth = 18.dp
private val ColumnGap = 8.dp
private val KeyHeight = 40.dp

/** Minutes per line: unknown and pending lines are drawn as exactly this many short dashes, one per minute. */
private val MINUTES_PER_LINE = (RuledDay.SLICE_MS / MINUTE).toInt()

/** Share of a minute's width its dash covers; the rest is the gap that makes minutes countable. */
private const val DASH_FILL = 0.6f

/** Lines of open ruler drawn after now: an hour and a half. */
private val AHEAD_ROWS = (90 * MINUTE / RuledDay.SLICE_MS).toInt()

/** A computer's app is named again when it comes back after at least this long idle. */
private const val RENAME_AFTER_MS = 30 * MINUTE

/** Space under the last line so the detail panel never covers it. */
private val BottomRoom = 140.dp

/** One run of consecutive lines with the same meaning: positions are indices into the slice list. */
private class Run(val first: Int, val last: Int, val head: Slice)

/** A run's label: the name with the range under it when the run spans two lines or more, else both on one line. */
private class RunLabel(val first: TextLayoutResult, val second: TextLayoutResult?)

/**
 * The day as one drawing: ruler, lines, labels, phone marks, selection and the present moment are
 * painted in a single pass on their own layer, so scrolling moves pixels instead of rebuilding rows.
 * Only runs (not individual lines) get a touch target and a screen-reader label.
 */
@Composable
internal fun RuledDayView(
    day: DayView,
    /** Show everything observed instead of only the waking hours. */
    wholeDay: Boolean,
    phoneColor: Color,
    /** One lane per device, left of the phone lane: when someone was at that computer. */
    lanes: List<DeviceLane>,
    /** Devices being read right now. */
    syncing: Set<Long>,
    /** Tapping a device's icon reads it now. */
    onSyncDevice: (DeviceLane) -> Unit,
    onAnswer: (GapInfo) -> Unit,
    onEdit: (EditTarget) -> Unit,
    /** Moves a stretch of the day to new times, keeping what it is. */
    onAdjust: (EditTarget, Interval) -> Unit,
    /** Null goes back to the first unlock. */
    onSetWake: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    /** A stretch to select and scroll to once, when it falls on this day (arriving from Glance). */
    focus: Interval? = null,
    /** Called once [focus] has been selected. */
    onFocusHandled: () -> Unit = {},
) {
    val slices = remember(day, wholeDay) { RuledDay.slices(day, RuledDay.shown(day, wholeDay)) }
    val zone = remember { ZoneId.systemDefault() }
    var editingWake by remember(day.date) { mutableStateOf(false) }
    if (editingWake) {
        WakeDialog(day, zone, onDismiss = { editingWake = false }, onSet = {
            onSetWake(it)
            editingWake = false
        })
    }
    if (slices.isEmpty()) {
        LinesKey(day, zone, phoneColor, laneCount = 0, onEditWake = { editingWake = true })
        return
    }
    // Time each device was in use inside each line, lane by lane, drawn in the tint of the app most in front.
    val laneMs = remember(slices, lanes) { lanes.map { lane -> sliceCoverage(slices, lane.active) } }
    val laneApps = remember(slices, lanes) { lanes.map { lane -> sliceApps(slices, lane) } }
    val laneTints = remember(laneApps, phoneColor) {
        lanes.mapIndexed { j, lane -> Array(slices.size) { i -> laneApps[j][i]?.let { lane.tints[it] }?.let(::Color) ?: phoneColor } }
    }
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
    val labels: List<RunLabel> = remember(runs, nameStyle, density) {
        fun line(text: AnnotatedString) =
            measurer.measure(text, nameStyle, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = labelWidthPx))
        runs.map { run ->
            if (run.last > run.first) {
                RunLabel(line(runName(run.head, nameStyle)), line(runRange(run.head, zone)))
            } else {
                RunLabel(line(runName(run.head, nameStyle) + AnnotatedString(" ") + runRange(run.head, zone)), null)
            }
        }
    }
    val appMeasurer = rememberTextMeasurer(cacheSize = 32)
    val hourLabels = remember(density) {
        val style = Mono.Tiny.copy(color = Ink.Text2)
        List(24) { measurer.measure("%02d".format(it), style) }
    }
    val nowLabel = remember(day.observedUntil, day.isToday) {
        if (day.isToday) measurer.measure("NOW ${Format.time(day.observedUntil, zone)}", Mono.Tiny.copy(color = Ink.Text)) else null
    }
    val descriptions = remember(runs, laneMs) { runs.map { runDescription(it, slices, zone, lanes, laneMs) } }

    var selected by remember(day.date) { mutableStateOf<Run?>(null) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val retime = remember(day.date) { Retimer() }
    retime.lanes = lanes.size
    // Plain fields, read only by gestures and drawing: updating them never recomposes.
    retime.ruler = remember(day, wholeDay, slices, runs, firstIndex, rowCount, density) {
        val shown = RuledDay.shown(day, wholeDay)
        val anchors = buildList {
            day.life.forEach { add(it.interval.start); add(it.interval.end) }
            day.phoneSessions.forEach { add(it.start); add(it.end) }
            add(day.observedUntil)
        }.distinct().sorted().toLongArray()
        with(density) {
            Ruler(
                base = day.window.start + firstIndex * RuledDay.SLICE_MS,
                top = KeyHeight.toPx(),
                row = RowHeight.toPx(),
                rows = rowCount,
                lo = maxOf(shown.start, day.observedFrom),
                hi = shown.end,
                anchors = anchors,
                slices = slices,
                runs = runs,
            )
        }
    }
    // Derived, so a drag (which changes the times on every step) only redraws; this view recomposes on entering and leaving.
    val editing by remember(retime) { derivedStateOf { retime.session != null } }
    val retimeColor by remember(retime) { derivedStateOf { retime.session?.target?.block?.color ?: Ink.Text } }
    var pickingEdge by remember(day.date) { mutableStateOf<Edge?>(null) }
    BackHandler(enabled = editing) { retime.session = null }
    pickingEdge?.let { edge ->
        retime.session?.let { s ->
            EdgeTimeDialog(edge, if (edge == Edge.START) s.start else s.end, day, zone, onDismiss = { pickingEdge = null }, onSet = {
                retime.setEdge(edge, it)
                pickingEdge = null
            })
        }
    }
    val tagMeasurer = rememberTextMeasurer()

    LaunchedEffect(day.date) {
        // A stretch arriving from Glance places the day itself.
        if (focus != null && focus.overlaps(day.window)) return@LaunchedEffect
        val max = snapshotFlow { scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
        with(density) {
            val rowPx = RowHeight.toPx()
            val target = if (day.isToday) {
                val nowRows = (day.observedUntil - day.window.start - firstIndex * RuledDay.SLICE_MS).toFloat() / RuledDay.SLICE_MS
                KeyHeight.toPx() + nowRows * rowPx - scroll.viewportSize * 0.7f
            } else {
                val firstAwake = slices.indexOfFirst { it.category?.id != Builtin.SLEEP }.coerceAtLeast(0)
                KeyHeight.toPx() + (firstAwake - 2) * rowPx
            }
            scroll.scrollTo(target.toInt().coerceIn(0, max))
        }
    }

    LaunchedEffect(focus, runs) {
        val target = focus?.takeIf { it.overlaps(day.window) } ?: return@LaunchedEffect
        fun startOf(run: Run) = day.window.start + slices[run.first].index * RuledDay.SLICE_MS
        fun endOf(run: Run) = day.window.start + (slices[run.last].index + 1) * RuledDay.SLICE_MS
        val run = runs.firstOrNull { target.start >= startOf(it) && target.start < endOf(it) }
            ?: runs.firstOrNull { target.start < endOf(it) && target.end > startOf(it) }
        if (run != null) {
            val max = snapshotFlow { scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
            if (run.head.kind != SliceKind.PENDING) selected = run
            with(density) {
                val y = KeyHeight.toPx() + run.first * RowHeight.toPx() - scroll.viewportSize * 0.3f
                scroll.scrollTo(y.toInt().coerceIn(0, max))
            }
        }
        onFocusHandled()
    }

    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(KeyHeight + RowHeight * rowCount + BottomRoom)
                    .retimeGestures(retime, scroll, scope, onStart = {
                        selected = null
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }, onStep = { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }),
            ) {
                LinesKey(day, zone, phoneColor, laneCount = lanes.size, onEditWake = { editingWake = true })
                if (lanes.isNotEmpty()) LaneHeads(lanes, syncing, zone, onSyncDevice)
                Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                    drawDay(day, slices, runs, labels, hourLabels, nowLabel, minuteOfRow, firstIndex, selected, phoneColor, lanes, laneMs, laneApps, laneTints, appMeasurer, nameStyle)
                }
                Canvas(Modifier.fillMaxSize()) {
                    retime.session?.let { drawRetime(it, retime.ruler, retime.lanes, retimeColor, tagMeasurer, zone) }
                }
                runs.forEachIndexed { i, run ->
                    val description = descriptions[i]
                    val retimeLabel = if (run.head.kind == SliceKind.LIFE) "Change the times" else "Add an entry here"
                    Box(
                        Modifier
                            .offset(y = KeyHeight + RowHeight * run.first)
                            .fillMaxWidth()
                            .height(RowHeight * (run.last - run.first + 1))
                            .clickable(enabled = !editing, role = Role.Button) {
                                if (run.head.kind == SliceKind.PENDING) onAnswer(run.head.gap!!) else selected = if (selected === run) null else run
                            }
                            .semantics {
                                contentDescription = description
                                customActions = listOf(CustomAccessibilityAction(retimeLabel) { retime.startFor(run) })
                            },
                    )
                }
            }
        }
        if (editing) {
            RetimePanel(
                retime,
                onPickTime = { pickingEdge = it },
                onDone = { s ->
                    retime.session = null
                    val chosen = Interval(s.start, s.end)
                    when {
                        s.target == null -> onEdit(EditTarget(chosen, null))
                        chosen != s.target.interval -> onAdjust(s.target, chosen)
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        } else {
            selected?.let { run ->
                RunDetail(
                    run.head,
                    lanes = lanes,
                    onEdit = onEdit,
                    onRetime = {
                        selected = null
                        retime.startFor(run)
                    },
                    onClose = { selected = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/** Shortest stretch an edit leaves, and the grid ends snap to. */
private const val STEP_MS = 5 * MINUTE

/** An end within this of something observed (an unlock, another stretch's edge, now) lands exactly on it. */
private const val MAGNET_MS = 3 * MINUTE

/** A new entry starts this long, before any dragging. */
private const val NEW_MS = 15 * MINUTE

/** How far from an end a touch still picks it up while re-timing. */
private val HandleReach = 22.dp

/** Space the re-timing panel takes at the bottom of the day; dragging into it scrolls the day on. */
private val PanelReserve = 150.dp

/** Dragging within this of the top of the day scrolls it back. */
private val ScrollZone = 48.dp

internal enum class Edge { START, END }

/** A stretch being re-timed; [target] is what it was (null for a new entry). */
private data class Retime(val target: EditTarget?, val start: Long, val end: Long)

/** The day's lines as a time scale: row [rows] lines from [base], each [row] px tall, starting [top] px down. */
private class Ruler(
    val base: Long,
    val top: Float,
    val row: Float,
    val rows: Int,
    /** Edits stay within the shown, observed part of the day. */
    val lo: Long,
    val hi: Long,
    /** Observed edges an end snaps to, in time order. */
    val anchors: LongArray,
    val slices: List<Slice>,
    val runs: List<Run>,
) {
    fun timeAt(y: Float): Long = base + ((y - top) / row * RuledDay.SLICE_MS).toLong()

    fun rowOf(t: Long): Int = Math.floorDiv(t - base, RuledDay.SLICE_MS).toInt()

    fun centreY(row: Int): Float = top + row * this.row + this.row / 2

    /** Where on its line a moment falls, 0 at the line's start and 1 at its end. */
    fun fraction(t: Long, row: Int): Float = ((t - base - row * RuledDay.SLICE_MS).toFloat() / RuledDay.SLICE_MS).coerceIn(0f, 1f)

    /** The line an edge is drawn on: an end on a line boundary closes the line before it. */
    fun rowOfEdge(edge: Edge, t: Long): Int = if (edge == Edge.END) rowOf(t - 1) else rowOf(t)

    fun snap(t: Long): Long {
        val i = anchors.binarySearch(t).let { if (it >= 0) it else -it - 1 }
        val near = listOfNotNull(anchors.getOrNull(i - 1), anchors.getOrNull(i)).minByOrNull { abs(it - t) }
        val snapped = if (near != null && abs(near - t) <= MAGNET_MS) near else Math.round(t.toDouble() / STEP_MS) * STEP_MS
        return snapped.coerceIn(lo, hi)
    }
}

/** One drag: an end moved by the finger's travel, or, for a new entry, the span from [anchor] to the finger. */
private class Grab(val edge: Edge, val pressY: Float, val pressAt: Long, val edgeAt: Long, val anchor: Long?) {
    var moved = false
}

/** Re-timing state: the stretch being edited, and the scale it is edited on. */
@Stable
private class Retimer {
    var session by mutableStateOf<Retime?>(null)
    lateinit var ruler: Ruler

    /** Computer lanes shown, which places the columns. */
    var lanes = 0

    /** A long press on the day: a coloured stretch is picked up by its nearer end; anywhere else starts a new entry. */
    fun begin(y: Float): Grab? {
        val r = ruler
        val index = floor((y - r.top) / r.row).toInt()
        if (index !in r.slices.indices || r.hi - r.lo < STEP_MS) return null
        val t = r.timeAt(y).coerceIn(r.lo, r.hi)
        val head = r.runs.first { index in it.first..it.last }.head
        return if (head.kind == SliceKind.LIFE) {
            val extent = head.run
            session = Retime(EditTarget(extent, head.block), extent.start, extent.end)
            val edge = if (t - extent.start <= extent.end - t) Edge.START else Edge.END
            Grab(edge, y, t, if (edge == Edge.START) extent.start else extent.end, anchor = null)
        } else {
            val anchor = (Math.floorDiv(t, STEP_MS) * STEP_MS).coerceIn(r.lo, r.hi - STEP_MS)
            val end = (anchor + NEW_MS).coerceAtMost(r.hi)
            session = Retime(null, anchor, end)
            Grab(Edge.END, y, t, end, anchor)
        }
    }

    /** Picks up an end of the current stretch when the touch is near it; otherwise null. */
    fun grabEnd(x: Float, y: Float, columns: Columns, reach: Float): Grab? {
        val s = session ?: return null
        val r = ruler
        val startRow = r.rowOfEdge(Edge.START, s.start)
        val endRow = r.rowOfEdge(Edge.END, s.end)
        val dStart = abs(y - r.centreY(startRow))
        val dEnd = abs(y - r.centreY(endRow))
        if (minOf(dStart, dEnd) > reach) return null
        val edge = when {
            startRow != endRow -> if (dStart < dEnd) Edge.START else Edge.END
            // Both ends on one line: the nearer one across.
            else -> {
                val xs = columns.lineLeft + columns.lineSpan * r.fraction(s.start, startRow)
                val xe = columns.lineLeft + columns.lineSpan * r.fraction(s.end, endRow)
                if (abs(x - xs) <= abs(x - xe)) Edge.START else Edge.END
            }
        }
        return Grab(edge, y, r.timeAt(y), if (edge == Edge.START) s.start else s.end, anchor = null).also { it.moved = true }
    }

    /** Follows the finger at [y]; true when the stretch changed (one snap step). */
    fun move(grab: Grab, y: Float, slop: Float): Boolean {
        val s = session ?: return false
        val r = ruler
        if (!grab.moved && abs(y - grab.pressY) < slop) return false
        grab.moved = true
        val t = r.timeAt(y)
        val anchor = grab.anchor
        val next = if (anchor != null) {
            val f = r.snap(t)
            if (f >= anchor) s.copy(start = anchor, end = maxOf(f, anchor + STEP_MS).coerceAtMost(r.hi))
            else s.copy(start = minOf(f, anchor - STEP_MS).coerceAtLeast(r.lo), end = anchor)
        } else {
            val f = r.snap(grab.edgeAt + (t - grab.pressAt))
            if (grab.edge == Edge.START) s.copy(start = minOf(f, s.end - STEP_MS)) else s.copy(end = maxOf(f, s.start + STEP_MS))
        }
        if (next == s) return false
        session = next
        return true
    }

    /** An exact time typed for one end; the other end stays, at least one step away. */
    fun setEdge(edge: Edge, at: Long) {
        val s = session ?: return
        val r = ruler
        session = if (edge == Edge.START) s.copy(start = at.coerceIn(r.lo, s.end - STEP_MS)) else s.copy(end = at.coerceIn(s.start + STEP_MS, r.hi))
    }

    /** Re-timing without a drag (from the detail panel or a screen reader): the whole run, ready to change. */
    fun startFor(run: Run): Boolean {
        val r = ruler
        val head = run.head
        session = if (head.kind == SliceKind.LIFE) {
            Retime(EditTarget(head.run, head.block), head.run.start, head.run.end)
        } else {
            val start = maxOf(head.run.start, r.lo)
            val end = minOf(head.run.end, r.hi)
            if (end - start < STEP_MS) return false
            Retime(null, start, end)
        }
        return true
    }
}

/**
 * Horizontal layout of the day, shared by drawing and touch: ruler, lines, labels, then [lanes] computer
 * lanes sharing what is left, and the phone's mark at the right edge.
 */
private class Columns(width: Float, density: Density, lanes: Int) {
    val lineLeft: Float
    val lineRight: Float
    val labelLeft: Float
    val phoneLeft: Float
    private val lanesLeft: Float
    private val lanePitch: Float
    private val nameGap: Float

    /** Width of each computer lane: its bar, then its app names when they fit. */
    val laneSpan: Float

    /** Length of a computer's bar at a whole line of use. */
    val laneBar: Float

    /** Room for app names after each bar; zero when the lanes are too narrow for them. */
    val laneNames: Float
    val lineSpan: Float get() = lineRight - lineLeft

    /** Left edge of computer lane [i], counted from the left. */
    fun laneLeft(i: Int): Float = lanesLeft + i * lanePitch

    fun namesLeft(i: Int): Float = laneLeft(i) + laneBar + nameGap

    init {
        with(density) {
            val gutter = Gutter.toPx()
            val gap = ColumnGap.toPx()
            lineLeft = gutter + RulerWidth.toPx() + gap
            lineRight = lineLeft + LineWidth.toPx()
            labelLeft = lineRight + gap
            phoneLeft = width - gutter - PhoneWidth.toPx()
            lanesLeft = labelLeft + LabelWidth.toPx() + gap
            val room = (phoneLeft - gap - lanesLeft).coerceAtLeast(0f)
            lanePitch = if (lanes > 0) (room + gap) / lanes else 0f
            laneSpan = (lanePitch - gap).coerceAtLeast(0f)
            laneBar = minOf(LaneBarWidth.toPx(), laneSpan)
            nameGap = LaneNameGap.toPx()
            val names = laneSpan - laneBar - nameGap
            laneNames = if (names >= LaneNameMin.toPx()) names else 0f
        }
    }
}

/**
 * Long press picks up a stretch (or starts a new one) and the same finger drags it; once re-timing,
 * a plain drag near either end moves that end. Dragging near the top or the panel scrolls the day.
 */
private fun Modifier.retimeGestures(
    retime: Retimer,
    scroll: ScrollState,
    scope: CoroutineScope,
    onStart: () -> Unit,
    onStep: () -> Unit,
): Modifier = pointerInput(retime) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val columns = Columns(size.width.toFloat(), this, retime.lanes)
        var grab = retime.grabEnd(down.position.x, down.position.y, columns, HandleReach.toPx())
        var pointer = down.id
        if (grab != null) {
            down.consume()
        } else {
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            grab = retime.begin(press.position.y) ?: return@awaitEachGesture
            pointer = press.id
            onStart()
        }
        val active = grab
        var viewportY = down.position.y - scroll.value
        val slop = viewConfiguration.touchSlop
        val top = ScrollZone.toPx()
        val bottomReserve = PanelReserve.toPx()
        val maxStep = 18.dp.toPx()
        // Holding a finger near an edge keeps the day moving; the stretch follows the content under it.
        val autoscroll = scope.launch {
            while (true) {
                withFrameNanos { }
                val bottom = scroll.viewportSize - bottomReserve
                val step = when {
                    viewportY < top -> -maxStep * ((top - viewportY) / top).coerceIn(0f, 1f)
                    viewportY > bottom -> maxStep * ((viewportY - bottom) / top).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (step != 0f && scroll.scrollBy(step) != 0f && retime.move(active, viewportY + scroll.value, slop)) onStep()
            }
        }
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == pointer } ?: break
                change.consume()
                if (!change.pressed) break
                viewportY = change.position.y - scroll.value
                if (retime.move(active, change.position.y, slop)) onStep()
            }
        } finally {
            autoscroll.cancel()
        }
    }
}

/** The stretch being re-timed, bright over the dimmed day, with a mark and a time at each end. */
private fun DrawScope.drawRetime(s: Retime, r: Ruler, lanes: Int, color: Color, measurer: TextMeasurer, zone: ZoneId) {
    val columns = Columns(size.width, this, lanes)
    drawRect(Ink.Ground.copy(alpha = 0.72f), Offset(0f, r.top), Size(size.width, r.rows * r.row))

    val startRow = r.rowOfEdge(Edge.START, s.start)
    val endRow = r.rowOfEdge(Edge.END, s.end)
    val cap = 1.5.dp.toPx()
    for (row in startRow..endRow) {
        val x0 = columns.lineLeft + columns.lineSpan * r.fraction(s.start, row)
        val x1 = columns.lineLeft + columns.lineSpan * r.fraction(s.end, row)
        if (x1 - x0 > 2 * cap) drawLine(color, Offset(x0 + cap, r.centreY(row)), Offset(x1 - cap, r.centreY(row)), 3.dp.toPx(), StrokeCap.Round)
    }

    // Each end: a tick at its exact minute, a knob outside the stretch, and its time in the label column.
    fun mark(edge: Edge, t: Long, row: Int) {
        val x = columns.lineLeft + columns.lineSpan * r.fraction(t, row)
        val cy = r.centreY(row)
        val half = 6.dp.toPx()
        drawLine(Ink.Text, Offset(x, cy - half), Offset(x, cy + half), 1.5.dp.toPx())
        drawCircle(Ink.Text, 3.5.dp.toPx(), Offset(x, if (edge == Edge.START) cy - half else cy + half))
    }
    mark(Edge.START, s.start, startRow)
    mark(Edge.END, s.end, endRow)

    val style = Mono.Tiny.copy(color = Ink.Text)
    fun tag(text: String, row: Int) {
        val layout = measurer.measure(text, style)
        val cy = r.centreY(row)
        drawRect(Ink.Ground, Offset(columns.labelLeft - 2.dp.toPx(), cy - r.row / 2), Size(columns.phoneLeft - columns.labelLeft, r.row))
        drawText(layout, topLeft = Offset(columns.labelLeft, cy - layout.size.height / 2f))
    }
    if (startRow == endRow) {
        tag("${Format.time(s.start, zone)}–${Format.time(s.end, zone)}", startRow)
    } else {
        tag("FROM ${Format.time(s.start, zone)}", startRow)
        tag("TO ${Format.time(s.end, zone)}", endRow)
    }
}

/** While re-timing: what is being moved, its exact times (tap one to type it), and the way out. */
@Composable
private fun RetimePanel(retime: Retimer, onPickTime: (Edge) -> Unit, onDone: (Retime) -> Unit, modifier: Modifier) {
    val s = retime.session ?: return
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
                s.target?.block?.label ?: if (s.target == null) "New entry" else "Unknown",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = Ink.Text,
            )
            IconButton(onClick = { retime.session = null }) { Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = Ink.Text2) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TimeChip(Format.time(s.start), "Change the start time") { onPickTime(Edge.START) }
            Text("–", Modifier.padding(horizontal = 4.dp), style = Mono.Small, color = Ink.Text3)
            TimeChip(Format.time(s.end), "Change the end time") { onPickTime(Edge.END) }
            Text(Format.duration(s.end - s.start), Modifier.padding(start = 10.dp), style = Mono.Small, color = Ink.Text2)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Drag either end, or tap a time", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Ink.Text2)
            TextButton(onClick = { onDone(s) }) { Text(if (s.target == null) "Next" else "Save") }
        }
    }
}

@Composable
private fun TimeChip(text: String, actionLabel: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = actionLabel, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.border(1.dp, Ink.Outline, RoundedCornerShape(2.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
            style = Mono.Small,
            color = Ink.Text,
        )
    }
}

/** Types one end's exact time; read inside this reporting day, like the wake-up time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EdgeTimeDialog(edge: Edge, at: Long, day: DayView, zone: ZoneId, onDismiss: () -> Unit, onSet: (Long) -> Unit) {
    val current = Instant.ofEpochMilli(at).atZone(zone)
    val state = rememberTimePickerState(current.hour, current.minute, is24Hour = Format.hour24)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ink.Surface2,
        title = { Text(if (edge == Edge.START) "Started at" else "Ended at") },
        text = { TimeInput(state) },
        confirmButton = { TextButton(onClick = { onSet(timeInDay(day, zone, state.hour, state.minute)) }) { Text("Set") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A clock time inside the reporting day: after midnight counts as the next morning. */
private fun timeInDay(day: DayView, zone: ZoneId, hour: Int, minute: Int): Long {
    val dayStart = Instant.ofEpochMilli(day.window.start).atZone(zone)
    var picked = dayStart.toLocalDate().atTime(hour, minute).atZone(zone)
    if (picked.isBefore(dayStart)) picked = picked.plusDays(1)
    return picked.toInstant().toEpochMilli()
}

private fun DrawScope.drawDay(
    day: DayView,
    slices: List<Slice>,
    runs: List<Run>,
    labels: List<RunLabel>,
    hourLabels: List<TextLayoutResult>,
    nowLabel: TextLayoutResult?,
    minuteOfRow: IntArray,
    firstIndex: Int,
    selected: Run?,
    phoneColor: Color,
    lanes: List<DeviceLane>,
    laneMs: List<LongArray>,
    laneApps: List<Array<String?>>,
    laneTints: List<Array<Color>>,
    appMeasurer: TextMeasurer,
    nameStyle: androidx.compose.ui.text.TextStyle,
) {
    val rowPx = RowHeight.toPx()
    val top = KeyHeight.toPx()
    val gutter = Gutter.toPx()
    val rulerRight = gutter + RulerWidth.toPx()
    val columns = Columns(size.width, this, lanes.size)
    val lineLeft = columns.lineLeft
    val phoneLeft = columns.phoneLeft
    val labelLeft = columns.labelLeft
    val lineRight = columns.lineRight
    val lineSpan = columns.lineSpan
    val rows = minuteOfRow.size
    val barHeight = LaneBarHeight.toPx()
    val barCorner = CornerRadius(1.dp.toPx())

    // Computer lanes: a spine where each starts (no use); past the last read a lane is faintly filled,
    // "not synced yet", never mistaken for time away.
    val lastObserved = slices.indexOfLast { it.interval.start < day.observedUntil }
    lanes.forEachIndexed { j, lane ->
        val left = columns.laneLeft(j)
        drawLine(Ink.Hairline, Offset(left - 0.5f, top), Offset(left - 0.5f, top + slices.size * rowPx), 1f)
        val synced = lane.syncedThrough ?: Long.MIN_VALUE
        val firstStale = slices.indexOfFirst { it.interval.end > synced && it.interval.start < day.observedUntil }
        if (firstStale >= 0) {
            for (i in firstStale..lastObserved) {
                val cy = top + i * rowPx + rowPx / 2
                drawRoundRect(Ink.Hairline, Offset(left, cy - barHeight / 2), Size(columns.laneBar, barHeight), barCorner)
            }
        }
    }

    // Ruler: a spine, a fine tick per line, longer each half hour and hour and longest every two, every hour labelled.
    drawLine(Ink.Hairline, Offset(rulerRight - 0.5f, top), Offset(rulerRight - 0.5f, top + rows * rowPx), 1f)
    for (r in 0 until rows) {
        val cy = top + r * rowPx + rowPx / 2
        val minute = minuteOfRow[r]
        val major = minute % 120 == 0
        val hourMark = minute % 60 == 0
        val halfMark = minute % 30 == 0
        val length = (if (major) 9.dp else if (hourMark) 6.dp else if (halfMark) 4.5.dp else 3.dp).toPx()
        val color = if (major) Ink.Text3 else if (halfMark) Ink.Outline else Ink.Hairline
        drawLine(color, Offset(rulerRight - length, cy), Offset(rulerRight, cy), 1.dp.toPx())
        if (hourMark) {
            val label = hourLabels[minute / 60]
            drawText(label, topLeft = Offset(rulerRight - 12.dp.toPx() - label.size.width, cy - label.size.height / 2f))
        }
    }

    // Lines: each slice draws only its own share of its line (late start, or now).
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
            drawRect(phoneColor, Offset(phoneLeft, cy - h / 2), Size(PhoneWidth.toPx(), h))
        }
        // A computer's bar is as long as its time in use on this line.
        laneMs.forEachIndexed { j, ms ->
            if (ms[i] > 0) {
                val w = (columns.laneBar * ms[i] / RuledDay.SLICE_MS).coerceIn(2.dp.toPx(), columns.laneBar)
                drawRoundRect(laneTints[j][i], Offset(columns.laneLeft(j), cy - barHeight / 2), Size(w, barHeight), barCorner)
            }
        }
    }

    val dashWidth = 2.dp.toPx()
    drawPoints(unknownDashes, PointMode.Lines, Ink.Unknown, dashWidth, StrokeCap.Butt)
    drawPoints(pendingDashes, PointMode.Lines, Ink.Red, dashWidth, StrokeCap.Butt)

    // The present, at its exact minute.
    val nowY = if (nowLabel != null) {
        top + (day.observedUntil - day.window.start - firstIndex * RuledDay.SLICE_MS).toFloat() / RuledDay.SLICE_MS * rowPx
    } else {
        null
    }

    // Labels at the start of each run; one the NOW stamp would cover moves just below it.
    val nowHalf = (nowLabel?.size?.height ?: 0) / 2f
    runs.forEachIndexed { i, run ->
        val label = labels[i]
        val height = if (label.second != null) 2 * rowPx else rowPx
        var y = top + run.first * rowPx
        if (nowY != null && y < nowY + nowHalf && y + height > nowY - nowHalf) y = nowY + nowHalf + 1.dp.toPx()
        drawText(label.first, topLeft = Offset(labelLeft, y + (rowPx - label.first.size.height) / 2f))
        label.second?.let { drawText(it, topLeft = Offset(labelLeft, y + rowPx + (rowPx - it.size.height) / 2f)) }
    }

    // Each computer's app, named where it changes or comes back after a long idle, in its tint.
    // A name on the present's line would sit under the NOW line, so it is left to the run detail.
    if (columns.laneNames > 0f) {
        val nameConstraints = Constraints(maxWidth = columns.laneNames.toInt())
        lanes.indices.forEach { j ->
            var named: String? = null
            var idleMs = 0L
            slices.forEachIndexed { i, slice ->
                val app = laneApps[j][i]
                if (laneMs[j][i] == 0L || app == null) {
                    idleMs += slice.interval.durationMs
                    return@forEachIndexed
                }
                if (app != named || idleMs >= RENAME_AFTER_MS) {
                    val layout = appMeasurer.measure(
                        DeviceActivity.appName(app),
                        nameStyle.copy(color = laneTints[j][i]),
                        TextOverflow.Ellipsis,
                        softWrap = false,
                        maxLines = 1,
                        constraints = nameConstraints,
                    )
                    val y = top + i * rowPx + (rowPx - layout.size.height) / 2f
                    if (nowY == null || y > nowY + nowHalf || y + layout.size.height < nowY - nowHalf) {
                        drawText(layout, topLeft = Offset(columns.namesLeft(j), y))
                    }
                    named = app
                }
                idleMs = 0L
            }
        }
    }

    // Selection: corner brackets around the run's lines.
    selected?.let { run ->
        val len = 7.dp.toPx()
        val w = 1.5.dp.toPx()
        // 3dp out at the sides, so the right corners stay clear of the label column.
        val l = lineLeft - 3.dp.toPx()
        val r = lineRight + 3.dp.toPx()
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

    if (nowLabel != null && nowY != null) {
        val y = nowY
        val textLeft = size.width - gutter - nowLabel.size.width
        drawLine(Ink.Text, Offset(lineLeft, y), Offset(textLeft - 6.dp.toPx(), y), 1.dp.toPx())
        drawText(nowLabel, topLeft = Offset(textLeft, y - nowLabel.size.height / 2f))
    }
}

private fun runName(head: Slice, nameStyle: androidx.compose.ui.text.TextStyle): AnnotatedString {
    val name = when (head.kind) {
        SliceKind.LIFE -> head.block!!.label
        SliceKind.PENDING -> "Answer"
        SliceKind.UNKNOWN -> "Unknown"
    }
    return buildAnnotatedString {
        withStyle(nameStyle.toSpanStyle().copy(color = if (head.kind == SliceKind.PENDING) Ink.Red else Ink.Text2)) { append(name) }
    }
}

private fun runRange(head: Slice, zone: ZoneId): AnnotatedString {
    val range = Format.compactRange(head.run.start, head.run.end.takeUnless { head.ongoing }, zone)
    return buildAnnotatedString {
        withStyle(Mono.Small.toSpanStyle().copy(color = if (head.kind == SliceKind.PENDING) Ink.Red else Ink.Text3)) { append(range) }
    }
}

/** Time inside each slice covered by [intervals] (chronological, disjoint). */
private fun sliceCoverage(slices: List<Slice>, intervals: List<Interval>): LongArray {
    val out = LongArray(slices.size)
    var k = 0
    slices.forEachIndexed { i, slice ->
        while (k < intervals.size && intervals[k].end <= slice.interval.start) k++
        var m = k
        while (m < intervals.size && intervals[m].start < slice.interval.end) {
            out[i] += intervals[m].intersect(slice.interval)?.durationMs ?: 0
            m++
        }
    }
    return out
}

/** Per slice, the app most in front on [lane]; null where no app is known. */
private fun sliceApps(slices: List<Slice>, lane: DeviceLane): Array<String?> = Array(slices.size) { i ->
    val slice = slices[i].interval
    val ms = HashMap<String, Long>()
    for (a in lane.apps) {
        val part = a.interval.intersect(slice) ?: continue
        ms[a.app] = (ms[a.app] ?: 0) + part.durationMs
    }
    ms.maxByOrNull { it.value }?.key
}

private fun runDescription(run: Run, slices: List<Slice>, zone: ZoneId, lanes: List<DeviceLane>, laneMs: List<LongArray>): String {
    val head = run.head
    val what = when (head.kind) {
        SliceKind.LIFE -> head.block!!.label
        SliceKind.PENDING -> "Unaccounted, tap to answer"
        SliceKind.UNKNOWN -> "Unknown"
    }
    val phone = if ((run.first..run.last).any { slices[it].phoneMs > 0 }) ", phone in use" else ""
    val devices = lanes.indices.filter { j -> (run.first..run.last).any { laneMs[j][it] > 0 } }.joinToString("") { ", ${lanes[it].name} in use" }
    return "$what, ${Format.range(head.run, zone)}$phone$devices"
}

/**
 * Each computer's icon and name over its lane (the icon alone when the lane is too narrow for names):
 * tap reads that device now, long press says when it was last read.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LaneHeads(lanes: List<DeviceLane>, syncing: Set<Long>, zone: ZoneId, onSync: (DeviceLane) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(KeyHeight)) {
        val columns = Columns(constraints.maxWidth.toFloat(), density, lanes.size)
        val named = columns.laneNames > 0f
        lanes.forEachIndexed { j, lane ->
            val busy = lane.id in syncing
            Row(
                Modifier
                    .offset { IntOffset(columns.laneLeft(j).roundToInt(), 0) }
                    .width(with(density) { columns.laneSpan.toDp() })
                    .fillMaxHeight()
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = "Sync ${lane.name} now",
                        onLongClick = { Toast.makeText(context, laneStatus(lane, zone), Toast.LENGTH_SHORT).show() },
                        onClick = { onSync(lane) },
                    )
                    .semantics { contentDescription = "${lane.name}: ${laneStatus(lane, zone)}" }
                    .graphicsLayer { alpha = if (busy) 0.5f else 1f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DeviceGlyph(lane.icon, if (busy) Ink.Text3 else Ink.Text2)
                if (named) {
                    Text(
                        lane.name,
                        Modifier.padding(start = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // The phone keeps its place at the right edge, its icon centred over its marks.
        Box(
            Modifier
                .offset { IntOffset((columns.phoneLeft + (PhoneWidth.toPx() - PhoneHeadWidth.toPx()) / 2).roundToInt(), 0) }
                .width(PhoneHeadWidth)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            DeviceGlyph(null, Ink.Text2)
        }
    }
}

private fun laneStatus(lane: DeviceLane, zone: ZoneId): String =
    lane.syncedThrough?.let { "synced ${Format.dayTime(it, zone)}" } ?: "not synced yet"

/**
 * When the day began (tap to correct it); without computer lanes, also how to read the lines and what
 * the edge mark means. With lanes, their heads take the rest of the row.
 */
@Composable
private fun LinesKey(day: DayView, zone: ZoneId, phoneColor: Color, laneCount: Int, onEditWake: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(KeyHeight).padding(start = Gutter + RulerWidth + ColumnGap - 8.dp, end = Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Nothing observed yet: no wake-up time to claim.
        val observed = day.life.isNotEmpty() || day.phoneSessions.isNotEmpty() || day.wakeEdited
        val wake = if (observed) Format.time(day.waking.start, zone) else "—"
        Row(
            Modifier
                .fillMaxHeight()
                .clickable(role = Role.Button, onClickLabel = "Change when the day began", onClick = onEditWake)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Woke ", style = MaterialTheme.typography.labelSmall, color = Ink.Text2)
            Text(wake, style = Mono.Small, color = if (day.wakeEdited) Ink.Text else Ink.Text2)
            Icon(Icons.Filled.Edit, contentDescription = null, tint = Ink.Text3, modifier = Modifier.padding(start = 4.dp).size(12.dp))
        }
        if (laneCount == 0) {
            Text(
                "Line = $MINUTES_PER_LINE min · dash = 1 min",
                Modifier.weight(1f).padding(start = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Phone", style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(end = 6.dp))
            Box(Modifier.width(PhoneWidth).height(10.dp).background(phoneColor))
        }
    }
}

/** Corrects when the day began; the time is read inside this reporting day (after midnight counts as the next morning). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WakeDialog(day: DayView, zone: ZoneId, onDismiss: () -> Unit, onSet: (Long?) -> Unit) {
    val current = Instant.ofEpochMilli(day.waking.start).atZone(zone)
    val state = rememberTimePickerState(current.hour, current.minute, is24Hour = Format.hour24)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ink.Surface2,
        title = { Text("When did you wake up?") },
        text = {
            Column {
                TimeInput(state)
                Text(
                    "First unlock: ${Format.time(day.detectedWake, zone)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Text2,
                )
                if (day.wakeEdited) {
                    TextButton(onClick = { onSet(null) }, modifier = Modifier.padding(top = 4.dp)) { Text("Use the first unlock") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSet(timeInDay(day, zone, state.hour, state.minute)) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** What a run is and where it came from, pinned above the bottom of the day so nothing below moves. */
@Composable
private fun RunDetail(
    head: Slice,
    lanes: List<DeviceLane>,
    onEdit: (EditTarget) -> Unit,
    onRetime: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val block = head.block
    val source = when (block?.source) {
        BlockSource.MANUAL -> "Entered by you"
        BlockSource.SLEEP -> "Assumed from overnight idle time"
        BlockSource.LOCATION -> "From location"
        BlockSource.APP -> "From app usage"
        BlockSource.PHONE -> "Phone was unlocked"
        BlockSource.VACATION -> "Away from Home with vacation mode on"
        null -> "Nothing observed explains this time"
    }
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter, vertical = 10.dp)
            .background(Ink.Surface2, RoundedCornerShape(2.dp))
            .border(1.dp, Ink.Outline, RoundedCornerShape(2.dp))
            // A computer's list can outgrow the space under an unfolded month; the panel scrolls rather than lose its actions.
            .verticalScroll(rememberScrollState())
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
        // What each computer had in front meanwhile; evidence beside the day, not part of it.
        lanes.forEach { DeviceUseDetail(it, head.run) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(source, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Ink.Text2)
            val action = when (block?.source) {
                null -> "Fill in"
                BlockSource.MANUAL -> "Edit"
                else -> "Correct"
            }
            TextButton(onClick = onRetime) { Text("Times") }
            TextButton(onClick = { onEdit(EditTarget(head.run, block)) }) { Text(action) }
        }
    }
}
