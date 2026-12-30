package com.sbhatla.fourkw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.DeviceIcon

/**
 * Line icons for device lanes, drawn on a 16-unit grid in the app's thin, technical style:
 * the bundled icon set has no laptop or desktop.
 */
@Composable
fun DeviceGlyph(icon: DeviceIcon?, color: Color, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Canvas(modifier.size(size)) { drawGlyph(icon, color) }
}

/** [icon] null draws the phone. */
private fun DrawScope.drawGlyph(icon: DeviceIcon?, color: Color) {
    val u = size.minDimension / 16f
    val line = Stroke(width = 1.25f * u)
    fun box(l: Float, t: Float, r: Float, b: Float, radius: Float = 1f) =
        drawRoundRect(color, Offset(l * u, t * u), Size((r - l) * u, (b - t) * u), CornerRadius(radius * u), style = line)
    fun seg(x0: Float, y0: Float, x1: Float, y1: Float, width: Float = 1.25f) =
        drawLine(color, Offset(x0 * u, y0 * u), Offset(x1 * u, y1 * u), width * u, StrokeCap.Round)
    fun laptop() {
        box(3f, 3f, 13f, 11f)
        seg(1f, 13.5f, 15f, 13.5f, 1.5f)
    }
    when (icon) {
        DeviceIcon.WINDOWS -> {
            laptop()
            for (dx in 0..1) for (dy in 0..1) {
                drawRect(color, Offset((6.2f + dx * 2f) * u, (5.2f + dy * 2f) * u), Size(1.6f * u, 1.6f * u))
            }
        }
        DeviceIcon.MAC -> {
            laptop()
            drawRect(color, Offset(7f * u, 3f * u), Size(2f * u, 1.2f * u))
            seg(6.5f, 13.5f, 9.5f, 13.5f, 2.2f)
        }
        DeviceIcon.LINUX -> {
            laptop()
            seg(5.2f, 5.4f, 6.8f, 7f)
            seg(6.8f, 7f, 5.2f, 8.6f)
            seg(7.8f, 8.6f, 10.5f, 8.6f)
        }
        DeviceIcon.DESKTOP -> {
            box(1.5f, 2f, 14.5f, 11f)
            seg(8f, 11f, 8f, 13.8f)
            seg(5f, 14f, 11f, 14f, 1.5f)
        }
        DeviceIcon.TABLET -> {
            box(3.5f, 1.5f, 12.5f, 14.5f, 1.5f)
            drawCircle(color, 0.8f * u, Offset(8f * u, 12.5f * u))
        }
        DeviceIcon.OTHER -> {
            box(2.5f, 2.5f, 13.5f, 13.5f, 2f)
            drawCircle(color, 1.2f * u, Offset(8f * u, 8f * u))
        }
        null -> {
            box(5f, 1.5f, 11f, 14.5f, 1.2f)
            seg(7.2f, 12.6f, 8.8f, 12.6f)
        }
    }
}
