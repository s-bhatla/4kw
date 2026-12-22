package com.sbhatla.fourkw.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.Palette
import com.sbhatla.fourkw.domain.Shades
import com.sbhatla.fourkw.domain.Subcategory

/** What the editor sheet is working on. */
private sealed interface Editing {
    data object NewCategory : Editing
    data class EditCategory(val category: Category) : Editing
    data class NewSubcategory(val category: Category) : Editing
    data class EditSubcategory(val subcategory: Subcategory) : Editing
}

/** Every category with its subcategories; add either, rename them, recolour them. */
@Composable
fun CategoriesScreen(viewModel: MainViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    BackHandler(onBack = onBack)

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to settings", tint = Ink.Text) }
            Text("Categories", style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp)) {
            item {
                Text(
                    "Tap a name to rename it or change its colour. A subcategory takes a shade of its category until you give it a colour of its own.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Text2,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            catalog.categories.forEach { category ->
                item(key = category.id) {
                    HorizontalDivider(color = Ink.Hairline)
                    CatalogRow(category.label, category.color, indent = false) { editing = Editing.EditCategory(category) }
                    catalog.subcategoriesOf(category).forEach { sub ->
                        CatalogRow(sub.label, sub.color, indent = true) { editing = Editing.EditSubcategory(sub) }
                    }
                    TextButton(onClick = { editing = Editing.NewSubcategory(category) }, modifier = Modifier.padding(start = 18.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Add to ${category.label}", Modifier.padding(start = 6.dp))
                    }
                }
            }
            item {
                HorizontalDivider(color = Ink.Hairline)
                Button(onClick = { editing = Editing.NewCategory }, modifier = Modifier.padding(top = 16.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Add category", Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    editing?.let { target ->
        EditorSheet(target, catalog, viewModel, onDone = { editing = null })
    }
}

@Composable
private fun CatalogRow(label: String, colour: Color, indent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = "Edit $label", onClick = onClick)
            .padding(start = if (indent) 26.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDot(colour, if (indent) 10 else 14)
        Text(
            label,
            Modifier.padding(start = 12.dp),
            style = if (indent) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
            color = if (indent) Ink.Text2 else Ink.Text,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorSheet(editing: Editing, catalog: Catalog, viewModel: MainViewModel, onDone: () -> Unit) {
    val parent: Category? = when (editing) {
        is Editing.NewSubcategory -> editing.category
        is Editing.EditSubcategory -> editing.subcategory.category
        else -> null
    }
    val selfId = when (editing) {
        is Editing.EditCategory -> editing.category.id
        is Editing.EditSubcategory -> editing.subcategory.id
        else -> null
    }
    val taken = remember(catalog, selfId) {
        catalog.categories.filter { it.id != selfId }.map { TakenColour(it.label, it.argb) } +
            catalog.categories.flatMap { c ->
                catalog.subcategoriesOf(c).filter { it.id != selfId }.map { TakenColour("${c.label} · ${it.label}", it.argb) }
            } +
            listOf(TakenColour("unknown time", Ink.Unknown.argb), TakenColour("questions waiting", Ink.Red.argb))
    }
    // The shade a subcategory gets when it has no colour of its own.
    val shade: Long? = parent?.let { p ->
        val siblings = catalog.subcategoriesOf(p)
        val index = (editing as? Editing.EditSubcategory)?.let { siblings.indexOf(it.subcategory) } ?: siblings.size
        Shades.of(p.argb, index)
    }

    var name by rememberSaveable(editing) {
        mutableStateOf(
            when (editing) {
                is Editing.EditCategory -> editing.category.label
                is Editing.EditSubcategory -> editing.subcategory.label
                else -> ""
            },
        )
    }
    var useShade by rememberSaveable(editing) {
        mutableStateOf(editing is Editing.NewSubcategory || (editing as? Editing.EditSubcategory)?.subcategory?.customArgb == null && parent != null)
    }
    var colour by rememberSaveable(editing) {
        mutableLongStateOf(
            when (editing) {
                is Editing.EditCategory -> editing.category.argb
                is Editing.EditSubcategory -> editing.subcategory.argb
                else -> Palette.freest(taken.map { it.argb })
            },
        )
    }
    val shown = if (parent != null && useShade) shade!! else colour
    val nearest = nearestTaken(shown, taken)
    val clear = (parent != null && useShade) || nearest == null || nearest.second >= Palette.MIN_DISTANCE

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // Dragging on the colour field must not pull the sheet down.
        sheetGesturesEnabled = false,
        containerColor = Ink.Surface2,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                when (editing) {
                    Editing.NewCategory -> "New category"
                    is Editing.NewSubcategory -> "New in ${editing.category.label}"
                    is Editing.EditCategory -> editing.category.label
                    is Editing.EditSubcategory -> "${editing.subcategory.category.label} · ${editing.subcategory.label}"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (parent != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A shade of ${parent.label}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = useShade, onCheckedChange = { useShade = it })
                }
            }
            if (parent == null || !useShade) {
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                ColourField(colour, taken, onPick = { colour = it })
            }
            ColourReadout(shown, nearest)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDone) { Text("Cancel") }
                Button(
                    enabled = name.isNotBlank() && clear,
                    onClick = {
                        val label = name.trim()
                        val own = colour.takeUnless { parent != null && useShade }
                        when (editing) {
                            Editing.NewCategory -> viewModel.addCategory(label, colour)
                            is Editing.EditCategory -> viewModel.updateCategory(editing.category, label, colour)
                            is Editing.NewSubcategory -> viewModel.addSubcategory(editing.category, label, own)
                            is Editing.EditSubcategory -> viewModel.updateSubcategory(editing.subcategory, label, own)
                        }
                        onDone()
                    },
                ) { Text("Save") }
            }
        }
    }
}

private val Color.argb: Long get() = toArgb().toLong() and 0xFFFFFFFFL
