package com.sbhatla.fourkw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.util.Format

@Composable
fun GapsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val gaps by viewModel.pendingGaps.collectAsStateWithLifecycle()
    if (gaps.isEmpty()) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Nothing to account for.\nUnknown time you skip stays unknown, and that's fine.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(gaps, key = { it.id }) { gap ->
            Card(Modifier.fillMaxWidth()) {
                GapEditor(
                    gap = gap,
                    modifier = Modifier.padding(16.dp),
                    onSave = { category, subcategory, note -> viewModel.fillGap(gap.id, category, subcategory, note) },
                    onLeaveUnknown = { viewModel.dismissGap(gap.id) },
                )
            }
        }
    }
}

@Composable
fun GapEditor(
    gap: GapInfo,
    onSave: (Category, Subcategory?, String?) -> Unit,
    onLeaveUnknown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var category by rememberSaveable(gap.id) { mutableStateOf<Category?>(null) }
    var subcategory by rememberSaveable(gap.id) { mutableStateOf<Subcategory?>(null) }
    var note by rememberSaveable(gap.id) { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(Format.date(gap.interval), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "${Format.range(gap.interval)}  ·  ${Format.duration(gap.interval.durationMs)}",
            style = MaterialTheme.typography.titleMedium,
        )
        CategoryPicker(category, subcategory, onSelect = { c, s ->
            category = c
            subcategory = s
        })
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onLeaveUnknown) { Text("Leave unknown") }
            Button(
                onClick = { category?.let { onSave(it, subcategory, note.trim().ifEmpty { null }) } },
                enabled = category != null,
            ) { Text("Save") }
        }
    }
}
