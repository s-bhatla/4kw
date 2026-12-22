package com.sbhatla.fourkw.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.Oklch
import com.sbhatla.fourkw.domain.Palette

/** A colour already in use, shown on the field so a new one can keep clear of it. */
data class TakenColour(val name: String, val argb: Long)

private const val FIELD_W = 180
private const val FIELD_H = 60

/**
 * Hue across, lightness down. Every colour in [taken] sits on the field as a dot at its own hue and
 * lightness; the pick is marked with corner brackets. Tap or drag to choose.
 */
@Composable
fun ColourField(selected: Long, taken: List<TakenColour>, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    val field = remember {
        val pixels = IntArray(FIELD_W * FIELD_H) { i ->
            val x = i % FIELD_W
            val y = i / FIELD_W
            Palette.at(360.0 * (x + 0.5) / FIELD_W, lightnessAt((y + 0.5f) / FIELD_H)).toInt()
        }
        Bitmap.createBitmap(pixels, FIELD_W, FIELD_H, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val takenPoints = remember(taken) { taken.map { Oklch.fromArgb(it.argb) to Color(it.argb) } }
    val pick = Oklch.fromArgb(selected)

    fun pickAt(offset: Offset, size: IntSize) {
        val hue = 360.0 * (offset.x / size.width).coerceIn(0f, 1f)
        onPick(Palette.at(hue, lightnessAt((offset.y / size.height).coerceIn(0f, 1f))))
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(160.dp)
            .semantics { contentDescription = "Colour field: hue across, lightness down. Dots are colours already in use." }
            .pointerInput(Unit) { detectTapGestures { pickAt(it, size) } }
            .pointerInput(Unit) { detectDragGestures { change, _ -> pickAt(change.position, size) } },
    ) {
        drawImage(field, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
        val dot = 5.dp.toPx()
        takenPoints.forEach { (lch, colour) ->
            val centre = pointOf(lch)
            drawCircle(Ink.Ground, dot + 1.5.dp.toPx(), centre)
            drawCircle(colour, dot, centre)
        }
        brackets(pointOf(pick), 11.dp.toPx())
    }
}

/** The pick, its value, and the nearest colour already in use when it's too close to tell apart. */
@Composable
fun ColourReadout(selected: Long, nearest: Pair<TakenColour, Double>?) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).background(Color(selected), RoundedCornerShape(2.dp)))
        Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("#%06X".format(selected and 0xFFFFFF), style = Mono.Small, color = Ink.Text2)
            if (nearest != null && nearest.second < Palette.MIN_DISTANCE) {
                Text("Too close to ${nearest.first.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else {
                Text("Clear of the colours in use", style = MaterialTheme.typography.bodySmall, color = Ink.Text3)
            }
        }
    }
}

fun nearestTaken(argb: Long, taken: List<TakenColour>): Pair<TakenColour, Double>? =
    taken.map { it to Oklch.distance(argb, it.argb) }.minByOrNull { it.second }

private fun lightnessAt(fraction: Float): Double = Palette.LIGHTEST - (Palette.LIGHTEST - Palette.DARKEST) * fraction

private fun DrawScope.pointOf(lch: Oklch): Offset {
    val fy = ((Palette.LIGHTEST - lch.l) / (Palette.LIGHTEST - Palette.DARKEST)).coerceIn(0.0, 1.0)
    return Offset((size.width * lch.h / 360).toFloat(), (size.height * fy).toFloat())
}

/** The selection mark used across the app: four square-capped L-ticks around a point, edged in ground so they read on light colours too. */
private fun DrawScope.brackets(centre: Offset, half: Float) {
    val len = 6.dp.toPx()
    val l = centre.x - half
    val r = centre.x + half
    val t = centre.y - half
    val b = centre.y + half
    for ((colour, w) in listOf(Ink.Ground to 3.5.dp.toPx(), Ink.Text to 1.5.dp.toPx())) {
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(colour, Offset(x, y), Offset(x + dx * len, y), w, StrokeCap.Square)
            drawLine(colour, Offset(x, y), Offset(x, y + dy * len), w, StrokeCap.Square)
        }
        corner(l, t, 1f, 1f)
        corner(r, t, -1f, 1f)
        corner(l, b, 1f, -1f)
        corner(r, b, -1f, -1f)
    }
    drawCircle(Ink.Ground, 4.dp.toPx(), centre, style = Stroke(1.5.dp.toPx()))
}
