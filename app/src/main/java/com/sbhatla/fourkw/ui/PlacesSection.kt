package com.sbhatla.fourkw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.domain.Subcategory

private val radiusOptions = listOf(75, 150, 300, 500)

/** Settings › Places: Home and the saved places, as rows, and saving where the phone is now. */
@Composable
fun PlacesSection(viewModel: MainViewModel) {
    val places by viewModel.places.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val undo = LocalUndo.current
    var adding by remember { mutableStateOf(false) }
    val hasHome = places.any { it.kind == PlaceKind.HOME }

    Text(
        if (hasHome) {
            "Time at a saved place, out of the house, or more than ${config.farAwayKm} km from Home is its own stretch and is never asked about."
        } else {
            "Save Home first, while you're there: going out, far away and vacation are all measured from it."
        },
        style = MaterialTheme.typography.bodySmall,
        color = Ink.Text2,
    )
    if (places.isNotEmpty()) {
        Column(Modifier.padding(top = 4.dp)) {
            places.forEach { place ->
                HorizontalDivider(color = Ink.Hairline)
                PlaceRow(place, onDelete = { viewModel.deletePlace(place) { undo.offer("Removed ${place.name}", it) } })
            }
            HorizontalDivider(color = Ink.Hairline)
        }
    }
    OutlinedButton(onClick = { adding = true }, modifier = Modifier.padding(top = 4.dp)) {
        Text(if (hasHome) "Save my current location" else "Save Home here")
    }

    if (adding) {
        AddPlaceSheet(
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
private fun PlaceRow(place: KnownPlace, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            if (place.kind == PlaceKind.HOME) {
                Icon(Icons.Filled.Home, contentDescription = null, tint = Ink.Text2, modifier = Modifier.size(16.dp))
            } else {
                ColorDot(place.subcategory?.color ?: place.category.color, 10)
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(place.name, style = MaterialTheme.typography.bodyLarge, color = Ink.Text)
            val counts = if (place.kind == PlaceKind.HOME) {
                "Home"
            } else {
                listOfNotNull(place.subcategory?.label, place.category.label).distinct().joinToString(" · ")
            }
            Text(
                buildAnnotatedString {
                    append("$counts · ")
                    withStyle(Mono.Small.toSpanStyle()) { append("${place.radiusM} M") }
                },
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Text2,
            )
        }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Remove ${place.name}", tint = Ink.Text2) }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun AddPlaceSheet(
    catalog: Catalog,
    suggestHome: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, PlaceKind, Category, Subcategory?, Int, (String?) -> Unit) -> Unit,
) {
    var kind by remember { mutableStateOf(if (suggestHome) PlaceKind.HOME else PlaceKind.GYM) }
    var name by remember { mutableStateOf(if (suggestHome) "Home" else "Gym") }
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Surface2) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Save where you are now", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlaceKind.entries.forEach { k ->
                    InkChip(selected = kind == k, onClick = {
                        if (name.isBlank() || name == kind.label) name = k.label
                        kind = k
                    }, label = { Text(k.label) })
                }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (kind == PlaceKind.OTHER) {
                Text("Time here counts as", style = MaterialTheme.typography.labelLarge, color = Ink.Text2)
                CategoryPicker(catalog, category, subcategory, onSelect = { c, s ->
                    categoryId = c.id
                    subcategoryId = s?.id
                }, options = catalog.categories.filter { it.id != Builtin.SLEEP })
            }
            Text("Radius", style = MaterialTheme.typography.labelLarge, color = Ink.Text2)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                radiusOptions.forEach { r ->
                    InkChip(selected = radius == r, onClick = { radius = r }, label = { Text("$r M", style = Mono.Small.copy(fontSize = 12.sp)) })
                }
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    enabled = !saving && name.isNotBlank() && resolvedCategory != null,
                    onClick = {
                        saving = true
                        onSave(name.trim(), kind, resolvedCategory!!, resolvedSubcategory, radius) { message ->
                            saving = false
                            if (message == null) onDismiss() else error = message
                        }
                    },
                ) { Text(if (saving) "Locating…" else "Save") }
            }
        }
    }
}
