package com.sbhatla.fourkw.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The selection mark: four L-shaped corner ticks drawn [outset] outside the element.
 * [top]/[bottom] let a selection that spans several rows draw only its outer corners.
 */
fun Modifier.cornerBrackets(
    color: Color = Ink.Text,
    length: Dp = 7.dp,
    stroke: Dp = 1.5.dp,
    outsetX: Dp = 4.dp,
    outsetY: Dp = 4.dp,
    top: Boolean = true,
    bottom: Boolean = true,
): Modifier = drawWithContent {
    drawContent()
    val len = length.toPx()
    val w = stroke.toPx()
    val left = -outsetX.toPx() + w / 2
    val right = size.width + outsetX.toPx() - w / 2
    val upper = -outsetY.toPx() + w / 2
    val lower = size.height + outsetY.toPx() - w / 2
    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(color, Offset(x, y), Offset(x + dx * len, y), w, StrokeCap.Square)
        drawLine(color, Offset(x, y), Offset(x, y + dy * len), w, StrokeCap.Square)
    }
    if (top) {
        corner(left, upper, 1f, 1f)
        corner(right, upper, -1f, 1f)
    }
    if (bottom) {
        corner(left, lower, 1f, -1f)
        corner(right, lower, -1f, -1f)
    }
}
