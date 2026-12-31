package com.sbhatla.fourkw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.DeviceActivity
import com.sbhatla.fourkw.domain.DeviceLane
import com.sbhatla.fourkw.domain.DeviceUse
import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.util.Format
import java.time.ZoneId

/** Lines of the list shown before "Show all". */
private const val COLLAPSED = 5

/**
 * What one device was used for during a stretch of the day: how long it was in use, a strip of its apps
 * across the stretch, and the list of apps and tabs in order. Evidence beside the day, never part of it.
 */
@Composable
internal fun DeviceUseDetail(lane: DeviceLane, span: Interval) {
    val activeMs = remember(lane, span) { lane.active.sumOf { it.intersect(span)?.durationMs ?: 0L } }
    if (activeMs == 0L) return
    val uses = remember(lane, span) { DeviceActivity.uses(lane.apps, span) }
    var expanded by remember(lane.id, span) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp, end = 10.dp)) {
        HorizontalDivider(color = Ink.Hairline)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            DeviceGlyph(lane.icon, Ink.Text2, size = 14.dp)
            Text(lane.name, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
            Text("in use ", style = MaterialTheme.typography.bodySmall, color = Ink.Text3)
            Text(durationText(activeMs), style = Mono.Small, color = Ink.Text2)
        }
        UseStrip(lane, span, Modifier.fillMaxWidth().padding(top = 8.dp).height(26.dp))
        when {
            uses.isNotEmpty() -> {
                val shown = if (expanded) uses else uses.take(COLLAPSED)
                Column(Modifier.padding(top = 2.dp)) {
                    shown.forEach { UseRow(it, lane.tints[it.app]?.let(::Color) ?: Ink.Text2) }
                }
                if (uses.size > COLLAPSED) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Show all ${uses.size}") }
                }
            }
            lane.isThisPhone && lane.apps.none { it.interval.overlaps(span) } -> Hint("Android's usage record has no apps for this time.")
            lane.apps.isEmpty() -> Hint("No window watcher there, so which apps were open isn't known.")
            else -> Hint("Only brief switches between apps, none open for a full minute.")
        }
    }
}

/** The stretch as a line: each app's time in its tint, the hours ticked, the stretch's ends named. */
@Composable
private fun UseStrip(lane: DeviceLane, span: Interval, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val zone = remember { ZoneId.systemDefault() }
    val style = Mono.Tiny.copy(color = Ink.Text3)
    val startLabel = remember(span) { measurer.measure(Format.time(span.start, zone), style) }
    val endLabel = remember(span) { measurer.measure(Format.time(span.end, zone), style) }
    Canvas(modifier) {
        val w = size.width
        fun x(t: Long) = w * (t - span.start).toFloat() / span.durationMs.coerceAtLeast(1)
        val barTop = 0f
        val barH = 10.dp.toPx()
        drawLine(Ink.Hairline, Offset(0f, barH / 2), Offset(w, barH / 2), 1.dp.toPx())
        // Whole hours inside the stretch.
        var hour = (span.start / HOUR + 1) * HOUR
        while (hour < span.end) {
            drawLine(Ink.Outline, Offset(x(hour), barH + 1.dp.toPx()), Offset(x(hour), barH + 4.dp.toPx()), 1.dp.toPx())
            hour += HOUR
        }
        val gap = 0.75.dp.toPx()
        val minW = 1.5.dp.toPx()
        for (a in lane.apps) {
            val part = a.interval.intersect(span) ?: continue
            val x0 = x(part.start)
            val x1 = x(part.end)
            val width = maxOf(minW, x1 - x0 - gap)
            drawRect(lane.tints[a.app]?.let(::Color) ?: Ink.Text2, Offset(x0, barTop), Size(width, barH))
        }
        drawText(startLabel, topLeft = Offset(0f, size.height - startLabel.size.height))
        drawText(endLabel, topLeft = Offset(w - endLabel.size.width, size.height - endLabel.size.height))
    }
}

/** "12:37–12:46 ● Video title - YouTube  brave   10m": when, which app or tab, and how long it was in front. */
@Composable
private fun UseRow(use: DeviceUse, tint: Color) {
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            Format.compactRange(use.interval.start, use.interval.end, ZoneId.systemDefault()),
            Modifier.widthIn(min = 84.dp),
            style = Mono.Small,
            color = Ink.Text2,
        )
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        Text(
            buildAnnotatedString {
                val app = DeviceActivity.appName(use.app)
                if (use.title != null) {
                    append(use.title)
                    withStyle(SpanStyle(color = Ink.Text3)) { append("  $app") }
                } else {
                    append(app)
                }
            },
            Modifier.weight(1f).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(durationText(use.activeMs), style = Mono.Small, color = Ink.Text2)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.bodySmall, color = Ink.Text3)
}
