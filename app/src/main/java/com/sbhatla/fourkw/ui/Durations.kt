package com.sbhatla.fourkw.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import com.sbhatla.fourkw.domain.MINUTE

/**
 * The Duration Rule: `13h 05m`. Figures take the surrounding (mono) style; the lowercase units are
 * smaller and quieter so the numbers lead. Rounded to the nearest minute; a sliver under that is `<1m`.
 */
fun durationText(ms: Long, unitScale: Float = 0.78f): AnnotatedString = buildAnnotatedString {
    val unit = SpanStyle(fontSize = unitScale.em, color = Ink.Text3, letterSpacing = 0.em)
    val minutes = (ms + MINUTE / 2) / MINUTE
    if (ms > 0 && minutes == 0L) {
        append("<1")
        withStyle(unit) { append("m") }
        return@buildAnnotatedString
    }
    val h = minutes / 60
    val m = minutes % 60
    if (h > 0) {
        append("$h")
        withStyle(unit) { append("h") }
        append(" ")
        append("%02d".format(m))
    } else {
        append("$m")
    }
    withStyle(unit) { append("m") }
}

/** Whole hours of [ms] with a quiet unit, for a ring centre whose minutes sit on the line below. */
fun hoursText(ms: Long, unitScale: Float = 0.62f): AnnotatedString = buildAnnotatedString {
    append("${((ms + MINUTE / 2) / MINUTE) / 60}")
    withStyle(SpanStyle(fontSize = unitScale.em, color = Ink.Text3, letterSpacing = 0.em)) { append("h") }
}

/** A duration as words for screen readers: "13 hours 5 minutes". */
fun durationSpoken(ms: Long): String {
    val minutes = (ms + MINUTE / 2) / MINUTE
    if (ms > 0 && minutes == 0L) return "under a minute"
    val h = minutes / 60
    val m = minutes % 60
    return buildList {
        if (h > 0) add("$h hour${if (h == 1L) "" else "s"}")
        if (m > 0 || h == 0L) add("$m minute${if (m == 1L) "" else "s"}")
    }.joinToString(" ")
}
