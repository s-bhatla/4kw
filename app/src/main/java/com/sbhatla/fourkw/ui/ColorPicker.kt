package com.sbhatla.fourkw.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.Oklch
import com.sbhatla.fourkw.domain.Palette
import com.sbhatla.fourkw.domain.Shades

/** A colour already in use, marked on the line so a new one can keep clear of it. */
data class TakenColour(val name: String, val argb: Long)

private val BarThickness = 32.dp
private val MarkerRow = 18.dp
private val MarkerRadius = 5.dp

/**
 * Every hue in one horizontal line, for a category. The other categories sit above it as dots at
 * their own hue; the pick is bracketed on the line. Tap or drag along it.
 */
@Composable
fun HueLine(selected: Long, taken: List<TakenColour>, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    val strip = remember { stripBitmap(360, horizontal = true) { Palette.hue(it * 360.0) } }
    val marks = remember(taken) { taken.map { Oklch.fromArgb(it.argb).h to Color(it.argb) } }
    val pickHue = Oklch.fromArgb(selected).h

    fun pickAt(x: Float, width: Int) = onPick(Palette.hue(360.0 * (x / width).coerceIn(0f, 1f)))

    Canvas(
        modifier
            .fillMaxWidth()
            .height(MarkerRow + BarThickness)
            .semantics { contentDescription = "Hue line. Dots above it are the other categories' colours." }
            .pointerInput(Unit) { detectTapGestures { pickAt(it.x, size.width) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> pickAt(change.position.x, size.width) } },
    ) {
        val barTop = MarkerRow.toPx()
        val bar = Size(size.width, BarThickness.toPx())
        drawStrip(strip, Offset(0f, barTop), bar)
        marks.forEach { (hue, colour) -> marker(Offset((size.width * hue / 360).toFloat(), barTop / 2), colour) }
        brackets(Offset((size.width * pickHue / 360).toFloat(), barTop + bar.height / 2), bar.height / 2 - 3.dp.toPx())
    }
}

/**
 * The category's colour from light (top) to dark (bottom), for a subcategory. The category and
 * its other subcategories are marked beside the line at their own lightness, with their names.
 */
@Composable
fun ShadeLine(base: Long, selected: Long, taken: List<TakenColour>, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    val strip = remember(base) { stripBitmap(120, horizontal = false) { Palette.shade(base, lightnessAt(it)) } }
    val measurer = rememberTextMeasurer()
    val nameStyle = MaterialTheme.typography.labelSmall.copy(color = Ink.Text2)
    val marks = remember(taken) { taken.map { Triple(fractionOf(Oklch.fromArgb(it.argb).l), Color(it.argb), it.name) } }
    val pick = fractionOf(Oklch.fromArgb(selected).l)

    fun pickAt(y: Float, height: Int) = onPick(Palette.shade(base, lightnessAt((y / height).coerceIn(0f, 1f).toDouble())))

    Canvas(
        modifier
            .fillMaxWidth()
            .height(220.dp)
            .semantics { contentDescription = "Shade line, light at the top. Marks beside it are the category and its other subcategories." }
            .pointerInput(base) { detectTapGestures { pickAt(it.y, size.height) } }
            .pointerInput(base) { detectVerticalDragGestures { change, _ -> pickAt(change.position.y, size.height) } },
    ) {
        val bar = Size(BarThickness.toPx() + 12.dp.toPx(), size.height)
        drawStrip(strip, Offset.Zero, bar)
        val markX = bar.width + 12.dp.toPx()
        val textLeft = markX + MarkerRadius.toPx() + 8.dp.toPx()
        val textWidth = (size.width - textLeft).toInt().coerceAtLeast(0)
        marks.forEach { (fraction, colour, name) ->
            val y = (size.height * fraction).toFloat()
            drawLine(Ink.Outline, Offset(bar.width, y), Offset(markX, y), 1.dp.toPx())
            marker(Offset(markX, y), colour)
            val label = measurer.measure(name, nameStyle, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = textWidth))
            drawText(label, topLeft = Offset(textLeft, y - label.size.height / 2f))
        }
        brackets(Offset(bar.width / 2, (size.height * pick).toFloat()), bar.width / 2 - 4.dp.toPx())
    }
}

/** The pick, its value, and the colour already in use it can't be told apart from, if any. */
@Composable
fun ColourReadout(selected: Long, clash: TakenColour?) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).background(Color(selected), RoundedCornerShape(2.dp)))
        Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("#%06X".format(selected and 0xFFFFFF), style = Mono.Small, color = Ink.Text2)
            if (clash != null) {
                Text("Too close to ${clash.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else {
                Text("Clear of the colours in use", style = MaterialTheme.typography.bodySmall, color = Ink.Text3)
            }
        }
    }
}

/** The nearest colour in [taken] that [argb] clashes with; [byHue] for picks from the hue line. */
fun clashWith(argb: Long, taken: List<TakenColour>, byHue: Boolean): TakenColour? =
    taken.filter { Palette.clashes(argb, it.argb, byHue) }.minByOrNull { Oklch.distance(argb, it.argb) }

/** Shade line position (0 = top, lightest) to lightness. */
private fun lightnessAt(fraction: Double): Double = Shades.MAX_L - (Shades.MAX_L - Shades.MIN_L) * fraction

private fun fractionOf(l: Double): Double = ((Shades.MAX_L - l) / (Shades.MAX_L - Shades.MIN_L)).coerceIn(0.0, 1.0)

/** A one-pixel-thick gradient, [steps] long, coloured by [colourAt] over 0..1; scaled up when drawn. */
private fun stripBitmap(steps: Int, horizontal: Boolean, colourAt: (Double) -> Long): ImageBitmap {
    val pixels = IntArray(steps) { colourAt((it + 0.5) / steps).toInt() }
    val bitmap = if (horizontal) Bitmap.createBitmap(pixels, steps, 1, Bitmap.Config.ARGB_8888) else Bitmap.createBitmap(pixels, 1, steps, Bitmap.Config.ARGB_8888)
    return bitmap.asImageBitmap()
}

private fun DrawScope.drawStrip(strip: ImageBitmap, topLeft: Offset, size: Size) {
    val corner = 2.dp.toPx()
    val clip = Path().apply { addRoundRect(RoundRect(topLeft.x, topLeft.y, topLeft.x + size.width, topLeft.y + size.height, CornerRadius(corner))) }
    clipPath(clip) {
        drawImage(
            strip,
            dstOffset = IntOffset(topLeft.x.toInt(), topLeft.y.toInt()),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

/** A colour in use: a dot in that colour, ringed in ground so it reads on any background. */
private fun DrawScope.marker(centre: Offset, colour: Color) {
    drawCircle(Ink.Ground, MarkerRadius.toPx() + 1.5.dp.toPx(), centre)
    drawCircle(colour, MarkerRadius.toPx(), centre)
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
}
