package com.sbhatla.fourkw.ui

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.MINUTE
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Vertical scale of the day: 1dp per minute, so a full day is 1440dp. */
private val MinuteHeight: Dp = 1.dp
private val AxisWidth: Dp = 52.dp

/** Fits one full month; earlier months scroll into view. */
private val CalendarHeight: Dp = 300.dp

@Composable
fun TimelineScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val day by viewModel.day.collectAsStateWithLifecycle()
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val selectedDate by viewModel.date.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    var showCalendar by rememberSaveable { mutableStateOf(true) }
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    var selectedBlock by remember { mutableStateOf<Block?>(null) }
    var selectedGap by remember { mutableStateOf<GapInfo?>(null) }

    Column(modifier.fillMaxSize()) {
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
        calendar?.takeIf { showCalendar }?.let {
            MonthsCalendar(it, selectedDate, onSelect = viewModel::selectDate, modifier = Modifier.fillMaxWidth().height(CalendarHeight))
            HorizontalDivider()
        }
        val current = day ?: return@Column
        DayHeader(
            current,
            calendarShown = showCalendar,
            onToggleCalendar = { showCalendar = !showCalendar },
            onPrevious = { viewModel.shiftDay(-1) },
            onNext = { viewModel.shiftDay(1) },
            onToday = viewModel::goToToday,
        )
        Totals(current)
        DayLanes(current, onBlock = { selectedBlock = it }, onGap = { selectedGap = it })
    }

    selectedBlock?.let { block ->
        BlockDialog(
            block = block,
            onDismiss = { selectedBlock = null },
            onRelabel = { category ->
                viewModel.relabel(block.interval, category, null)
                selectedBlock = null
            },
            onDelete = {
                block.activityId?.let(viewModel::deleteActivity)
                selectedBlock = null
            },
        )
    }
    selectedGap?.let { gap ->
        AlertDialog(
            onDismissRequest = { selectedGap = null },
            confirmButton = {},
            title = { Text("What were you doing?") },
            text = {
                GapEditor(
                    gap = gap,
                    onSave = { category, note ->
                        viewModel.fillGap(gap.id, category, note)
                        selectedGap = null
                    },
                    onLeaveUnknown = {
                        viewModel.dismissGap(gap.id)
                        selectedGap = null
                    },
                )
            },
        )
    }
}

@Composable
private fun DayHeader(
    day: DayView,
    calendarShown: Boolean,
    onToggleCalendar: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onToggleCalendar) {
            Icon(
                Icons.Filled.DateRange,
                if (calendarShown) "Hide calendar" else "Show calendar",
                tint = if (calendarShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onPrevious) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day") }
        Text(
            DateTimeFormatter.ofPattern("EEE, d MMM").format(day.date) + if (day.isToday) " · Today" else "",
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        if (!day.isToday) TextButton(onClick = onToday) { Text("Today") }
        IconButton(onClick = onNext, enabled = !day.isToday) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day") }
    }
}

@Composable
private fun Totals(day: DayView) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        day.totals.forEach { (category, ms) -> TotalItem(category.color, category.label, ms) }
        if (day.unknownMs > 0) TotalItem(UnknownColor, "Unknown", day.unknownMs)
    }
}

@Composable
private fun TotalItem(color: Color, label: String, ms: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ColorDot(color)
        Text("$label ${Format.duration(ms)}", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun DayLanes(day: DayView, onBlock: (Block) -> Unit, onGap: (GapInfo) -> Unit) {
    val totalMinutes = (day.window.durationMs / MINUTE).toInt()
    val observedFromMinutes = ((day.observedFrom - day.window.start) / MINUTE).toInt()
    val observedMinutes = ((day.observedUntil - day.window.start) / MINUTE).toInt()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(day.date) {
        // maxValue is 0 until the 24h column is measured; scrolling earlier would clamp to the top.
        snapshotFlow { scroll.maxValue }.first { it > 0 }
        if (day.isToday) {
            // Keep the now-marker about two thirds down whatever space the lanes actually get.
            val nowPx = with(density) { (MinuteHeight * observedMinutes).toPx() }.toInt()
            scroll.scrollTo((nowPx - scroll.viewportSize * 2 / 3).coerceAtLeast(0))
        } else {
            scroll.scrollTo(0)
        }
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Box(Modifier.width(AxisWidth))
        LaneTitle("Life", 2f)
        LaneTitle("Phone", 1f)
    }
    Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(MinuteHeight * totalMinutes)
                .padding(end = 8.dp)
                .drawBehind {
                    val hourPx = (MinuteHeight * 60).toPx()
                    val startX = AxisWidth.toPx()
                    var y = 0f
                    while (y <= size.height) {
                        drawLine(gridColor, Offset(startX, y), Offset(size.width, y), strokeWidth = 1f)
                        y += hourPx
                    }
                },
        ) {
            TimeAxis(day.window)
            Lane(weight = 2f, observedFromMinutes, observedMinutes, isToday = day.isToday) {
                day.life.forEach { block ->
                    BlockBox(day.window, block.interval, block.category.color, block.label) { onBlock(block) }
                }
                day.pendingGaps.forEach { gap ->
                    val clipped = gap.interval.intersect(day.window) ?: return@forEach
                    GapBox(day.window, clipped) { onGap(gap) }
                }
            }
            Lane(weight = 1f, observedFromMinutes, observedMinutes, isToday = day.isToday) {
                day.phoneSessions.forEach { session ->
                    BlockBox(day.window, session, Category.PHONE.color, "") {
                        onBlock(Block(session, Category.PHONE, BlockSource.PHONE, "Phone"))
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.LaneTitle(title: String, weight: Float) {
    Text(
        title,
        Modifier.weight(weight).padding(horizontal = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TimeAxis(window: Interval) {
    val context = LocalContext.current
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h a"
    val formatter = remember(pattern) { DateTimeFormatter.ofPattern(pattern) }
    val zone = remember { ZoneId.systemDefault() }
    Box(Modifier.width(AxisWidth).fillMaxHeight()) {
        var at = window.start
        while (at < window.end) {
            val minutes = ((at - window.start) / MINUTE).toInt()
            Text(
                formatter.format(Instant.ofEpochMilli(at).atZone(zone)),
                Modifier.offset(y = MinuteHeight * minutes).padding(start = 8.dp, top = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            at += HOUR
        }
    }
}

@Composable
private fun RowScope.Lane(
    weight: Float,
    observedFromMinutes: Int,
    observedMinutes: Int,
    isToday: Boolean,
    content: @Composable () -> Unit,
) {
    val nowColor = MaterialTheme.colorScheme.error
    Box(Modifier.weight(weight).fillMaxHeight().padding(horizontal = 3.dp)) {
        // Observed but unexplained time shows as the grey lane itself; not-collected and future time stay blank.
        Box(
            Modifier
                .offset(y = MinuteHeight * observedFromMinutes)
                .fillMaxWidth()
                .height(MinuteHeight * (observedMinutes - observedFromMinutes))
                .background(UnknownColor.copy(alpha = 0.22f), RoundedCornerShape(4.dp)),
        )
        content()
        if (isToday) {
            Box(Modifier.offset(y = MinuteHeight * observedMinutes).fillMaxWidth().height(2.dp).background(nowColor))
        }
    }
}

@Composable
private fun BlockBox(window: Interval, interval: Interval, color: Color, label: String, onClick: () -> Unit) {
    val top = ((interval.start - window.start) / MINUTE).toInt()
    val minutes = (interval.durationMs / MINUTE).toInt()
    val textColor = if (color.luminance() > 0.45f) Color.Black else Color.White
    Box(
        Modifier
            .offset(y = MinuteHeight * top)
            .fillMaxWidth()
            .height(MinuteHeight * maxOf(minutes, 2))
            .clip(RoundedCornerShape(4.dp))
            .background(color)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        if (minutes >= 16 && label.isNotEmpty()) {
            Text(
                label,
                color = textColor,
                style = MaterialTheme.typography.labelMedium,
                maxLines = if (minutes >= 36) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun GapBox(window: Interval, interval: Interval, onClick: () -> Unit) {
    val top = ((interval.start - window.start) / MINUTE).toInt()
    val minutes = (interval.durationMs / MINUTE).toInt()
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .offset(y = MinuteHeight * top)
            .fillMaxWidth()
            .height(MinuteHeight * maxOf(minutes, 2))
            .border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.error), shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        if (minutes >= 16) {
            Text("Unaccounted · tap to fill", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun BlockDialog(block: Block, onDismiss: () -> Unit, onRelabel: (Category) -> Unit, onDelete: () -> Unit) {
    var relabelTo by remember(block) { mutableStateOf<Category?>(null) }
    val source = when (block.source) {
        BlockSource.MANUAL -> "Entered by you"
        BlockSource.SLEEP -> "Assumed: phone idle overnight"
        BlockSource.LOCATION -> "Inferred from location"
        BlockSource.PHONE -> "Phone in use (unlocked)"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(block.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${Format.range(block.interval)}  ·  ${Format.duration(block.interval.durationMs)}")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ColorDot(block.category.color)
                    Text(block.category.label)
                }
                Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (block.source != BlockSource.MANUAL) {
                    Text("Actually, this was…", style = MaterialTheme.typography.labelLarge)
                    CategoryChips(selected = relabelTo, onSelect = { relabelTo = it })
                }
            }
        },
        confirmButton = {
            if (block.source == BlockSource.MANUAL) {
                TextButton(onClick = onDelete) { Text("Delete entry") }
            } else {
                TextButton(onClick = { relabelTo?.let(onRelabel) }, enabled = relabelTo != null) { Text("Relabel") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
