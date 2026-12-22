package com.sbhatla.fourkw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.domain.Subcategory

private val radiusOptions = listOf(75, 150, 300, 500)

@Composable
fun PlacesScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val places by viewModel.places.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    val hasHome = places.any { it.kind == PlaceKind.HOME }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Time at a saved place, out of the house, or more than ${config.farAwayKm} km from Home " +
                        "is recorded as its own slot and never triggers a question.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!hasHome) {
                    Text(
                        "Add Home first: “going out” and “vacation” are measured from it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(onClick = { adding = true }) { Text("Save my current location") }
            }
        }
        items(places, key = { it.id }) { place -> PlaceCard(place, onDelete = { viewModel.deletePlace(place.id) }) }
    }

    if (adding) {
        AddPlaceDialog(
            catalog = catalog,
            suggestHome = !hasHome,
            onDismiss = { adding = false },
            onSave = { name, kind, category, subcategory, radius, report ->
                viewModel.addPlaceHere(name, kind, category, subcategory, radius, report)
            },
        )
    }
}

@Composable
private fun PlaceCard(place: KnownPlace, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(place.name, style = MaterialTheme.typography.titleMedium)
                val counts = if (place.kind == PlaceKind.HOME) {
                    "Home base"
                } else {
                    "Counts as " + listOfNotNull(place.subcategory?.label, place.category.label).joinToString(" · ")
                }
                Text("${place.kind.label} · ${place.radiusM} m · $counts", style = MaterialTheme.typography.bodySmall)
            }
            if (place.kind != PlaceKind.HOME) ColorDot(place.subcategory?.color ?: place.category.color, 14)
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Remove ${place.name}") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddPlaceDialog(
    catalog: Catalog,
    suggestHome: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, PlaceKind, Category, Subcategory?, Int, (String?) -> Unit) -> Unit,
) {
    var kind by remember { mutableStateOf(if (suggestHome) PlaceKind.HOME else PlaceKind.GYM) }
    var name by remember { mutableStateOf(if (suggestHome) "Home" else "") }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var subcategoryId by remember { mutableStateOf<String?>(null) }
    val category = categoryId?.let(catalog::category)
    val subcategory = catalog.subcategory(subcategoryId)
    var radius by remember { mutableStateOf(150) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val resolvedSubcategory = catalog.subcategory(kind.defaultSubcategoryId) ?: subcategory.takeIf { kind == PlaceKind.OTHER }
    val resolvedCategory = resolvedSubcategory?.category
        ?: if (kind == PlaceKind.HOME) catalog.category(Builtin.OTHER) else category.takeIf { kind == PlaceKind.OTHER }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save this location") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlaceKind.entries.forEach { k ->
                        FilterChip(selected = kind == k, onClick = {
                            if (name.isBlank() || name == kind.label) name = k.label
                            kind = k
                        }, label = { Text(k.label) })
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (kind == PlaceKind.OTHER) {
                    Text("Time here counts as", style = MaterialTheme.typography.labelLarge)
                    CategoryPicker(catalog, category, subcategory, onSelect = { c, s ->
                        categoryId = c.id
                        subcategoryId = s?.id
                    }, options = catalog.categories.filter { it.id != Builtin.SLEEP })
                }
                Text("Radius", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    radiusOptions.forEach { r ->
                        FilterChip(selected = radius == r, onClick = { radius = r }, label = { Text("$r m") })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && name.isNotBlank() && resolvedCategory != null,
                onClick = {
                    saving = true
                    onSave(name.trim(), kind, resolvedCategory!!, resolvedSubcategory, radius) { message ->
                        saving = false
                        if (message == null) onDismiss() else error = message
                    }
                },
            ) { Text(if (saving) "Locating…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
