package com.sbhatla.fourkw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.util.Format

/** Dashes in a question's mark: the same minute dashes the day draws for a pending line. */
private const val MARK_DASHES = 11

/**
 * Every question still waiting, newest first, one line each; tapping one answers it in the same sheet
 * the day uses. [answerNewest] (set by the notification) opens the newest one straight away.
 */
@Composable
fun GapsScreen(viewModel: MainViewModel, answerNewest: Boolean, onOpened: () -> Unit, modifier: Modifier = Modifier) {
    val gaps by viewModel.pendingGaps.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var answering by remember { mutableStateOf<GapInfo?>(null) }
    LaunchedEffect(answerNewest) {
        if (answerNewest) {
            answering = viewModel.newestPendingGap()
            onOpened()
        }
    }

    Column(modifier.fillMaxSize()) {
        ScreenTitle("Questions")
        if (gaps.isEmpty()) {
            Text(
                "No questions waiting. Time you skip stays unknown, and that's fine.",
                Modifier.padding(horizontal = Gutter, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text2,
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Text(
                        "What were you doing then? Skipped ones stay unknown.",
                        Modifier.padding(start = Gutter, end = Gutter, bottom = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Text2,
                    )
                }
                items(gaps, key = { it.id }) { gap ->
                    HorizontalDivider(color = Ink.Hairline)
                    GapRow(gap, onClick = { answering = gap })
                }
                item { HorizontalDivider(color = Ink.Hairline) }
            }
        }
    }

    answering?.let { gap ->
        PickSheet(
            title = "What were you doing?",
            interval = gap.interval,
            catalog = catalog,
            onDismiss = { answering = null },
            onSave = { category, subcategory, note ->
                viewModel.fillGap(gap.id, category, subcategory, note)
                answering = null
            },
            secondary = "Leave unknown" to {
                viewModel.dismissGap(gap.id)
                answering = null
            },
        )
    }
}

@Composable
private fun GapRow(gap: GapInfo, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClickLabel = "Answer", onClick = onClick)
            .padding(start = Gutter, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.width(40.dp).height(2.dp)) {
            val pitch = size.width / MARK_DASHES
            for (m in 0 until MARK_DASHES) {
                val cx = pitch * (m + 0.5f)
                drawLine(Ink.Red, Offset(cx - pitch * 0.3f, size.height / 2), Offset(cx + pitch * 0.3f, size.height / 2), size.height, StrokeCap.Butt)
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(Format.range(gap.interval), style = Mono.Label, color = Ink.Text)
            Text(
                "${Format.day(gap.interval.start).uppercase()} · ${Format.duration(gap.interval.durationMs).uppercase()}",
                Modifier.padding(top = 2.dp),
                style = Mono.Small,
                color = Ink.Text2,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Ink.Text3)
    }
}
