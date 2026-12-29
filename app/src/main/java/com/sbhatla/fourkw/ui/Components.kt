package com.sbhatla.fourkw.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val Category.color: Color get() = Color(argb)

val Subcategory.color: Color get() = Color(argb)

val Block.color: Color get() = Color(argb)

@Composable
fun ColorDot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).background(color, CircleShape))
}

/** A screen's name, with the way back when it is a level down. */
@Composable
fun ScreenTitle(title: String, onBack: (() -> Unit)? = null, backLabel: String = "Back") {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = if (onBack != null) 4.dp else Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel, tint = Ink.Text) }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
    }
}

/** A filter chip whose selection reads on every surface: a Surface 3 fill and a Bright Ink edge. */
@Composable
fun InkChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, leadingIcon: (@Composable () -> Unit)? = null) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        leadingIcon = leadingIcon,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = Ink.Text2,
            selectedContainerColor = Ink.Surface3,
            selectedLabelColor = Ink.Text,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Ink.Outline,
            selectedBorderColor = Ink.Text,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
    )
}

/** A switch whose off state stays visible on the black-grey ground. */
@Composable
fun InkSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            uncheckedThumbColor = Ink.Text3,
            uncheckedTrackColor = Ink.Surface2,
            uncheckedBorderColor = Ink.Text3,
        ),
    )
}

/**
 * A category, then optionally one of its subcategories. One tap is a complete answer; the second
 * row only narrows it, and tapping the chosen subcategory again goes back to the category alone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryPicker(
    catalog: Catalog,
    category: Category?,
    subcategory: Subcategory?,
    onSelect: (Category, Subcategory?) -> Unit,
    options: List<Category> = catalog.categories,
) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                InkChip(
                    selected = category == option,
                    onClick = { if (option != category) onSelect(option, null) },
                    label = { Text(option.label) },
                    leadingIcon = { ColorDot(option.color) },
                )
            }
        }
        val subcategories = category?.let(catalog::subcategoriesOf).orEmpty()
        if (category != null && subcategories.isNotEmpty()) {
            Text(
                "${category.label}, more precisely (optional)",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                subcategories.forEach { option ->
                    InkChip(
                        selected = subcategory == option,
                        onClick = { onSelect(category, option.takeIf { it != subcategory }) },
                        label = { Text(option.label) },
                        leadingIcon = { ColorDot(option.color) },
                    )
                }
            }
        }
    }
}

/**
 * Says what a stretch of time was: the one sheet for answering a question and for correcting the day.
 * [initial] preselects what the stretch is now; [secondary] is the other way out (leave unknown, remove).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickSheet(
    title: String,
    interval: Interval,
    catalog: Catalog,
    onDismiss: () -> Unit,
    onSave: (Category, Subcategory?, String?) -> Unit,
    initial: Block? = null,
    secondary: Pair<String, () -> Unit>? = null,
) {
    // Ids survive recreation; the objects are looked up in the current catalog.
    var categoryId by rememberSaveable(interval, initial?.activityId) { mutableStateOf(initial?.category?.id) }
    var subcategoryId by rememberSaveable(interval, initial?.activityId) { mutableStateOf(initial?.subcategory?.id) }
    var note by rememberSaveable(interval, initial?.activityId) { mutableStateOf(initial?.note.orEmpty()) }
    val category = categoryId?.let(catalog::category)
    val subcategory = catalog.subcategory(subcategoryId)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Surface2) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                Text(
                    "${Format.day(interval.start).uppercase()} · ${Format.range(interval)} · ${Format.duration(interval.durationMs)}",
                    Modifier.padding(top = 4.dp),
                    style = Mono.Small,
                    color = Ink.Text2,
                )
            }
            CategoryPicker(catalog, category, subcategory, onSelect = { c, s ->
                categoryId = c.id
                subcategoryId = s?.id
            })
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                secondary?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
                Button(
                    onClick = { category?.let { onSave(it, subcategory, note.trim().ifEmpty { null }) } },
                    enabled = category != null,
                ) { Text("Save") }
            }
        }
    }
}

/** Offers to undo what was just done, in the screen's snackbar. */
class UndoHost(private val snackbars: SnackbarHostState, private val scope: CoroutineScope) {
    fun offer(message: String, undo: Undo) {
        scope.launch {
            snackbars.currentSnackbarData?.dismiss()
            val result = snackbars.showSnackbar(message, actionLabel = "Undo", withDismissAction = true, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }
}

val LocalUndo = staticCompositionLocalOf<UndoHost> { error("No UndoHost provided") }

/** Minus, drawn to match Material's Add icon. */
private val Minus: ImageVector = ImageVector.Builder("Minus", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(19f, 13f)
        horizontalLineTo(5f)
        verticalLineToRelative(-2f)
        horizontalLineToRelative(14f)
        close()
    }
}.build()

/** A setting changed a step at a time; [value] is a measurement, so it is set in mono. */
@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = onMinus) { Icon(Minus, contentDescription = "Less", tint = Ink.Text) }
        Text(value, Modifier.widthIn(min = 72.dp), style = Mono.Label, color = Ink.Text, textAlign = TextAlign.Center)
        IconButton(onClick = onPlus) { Icon(Icons.Filled.Add, contentDescription = "More", tint = Ink.Text) }
    }
}

/** A clock time setting ([minute] after midnight): tap the time to type another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeSetting(label: String, minute: Int, onSet: (Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Change $label") { picking = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            Format.timeOfDay(minute),
            Modifier.border(1.dp, Ink.Outline, RoundedCornerShape(2.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
            style = Mono.Label,
            color = Ink.Text,
        )
    }
    if (picking) {
        val state = rememberTimePickerState(minute / 60, minute % 60, is24Hour = Format.hour24)
        AlertDialog(
            onDismissRequest = { picking = false },
            containerColor = Ink.Surface2,
            title = { Text(label) },
            text = { TimeInput(state) },
            confirmButton = {
                TextButton(onClick = {
                    onSet(state.hour * 60 + state.minute)
                    picking = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

/** The grants the observer needs, each with a direct way to fix it; [onlyMissing] hides the ones already given. */
@Composable
fun PermissionsPanel(permissions: PermissionState, onChanged: () -> Unit, onlyMissing: Boolean = false) {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        @Composable
        fun row(label: String, granted: Boolean, enabled: Boolean = true, onGrant: () -> Unit) {
            if (!granted || !onlyMissing) PermissionRow(label, granted, enabled, onGrant)
        }
        row("Notifications (to ask about unaccounted time)", permissions.notifications) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        row("Location (gym, going out, vacations)", permissions.location) {
            locationLauncher.launch(
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
        row("Location “Allow all the time”", permissions.backgroundLocation, enabled = permissions.location) {
            backgroundLauncher.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        row("Unrestricted battery (keeps the observer alive)", permissions.batteryUnrestricted) {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
            )
        }
        row("Usage access (unlocks, YouTube and Instagram time)", permissions.usageAccess) {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, enabled: Boolean = true, onGrant: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (granted) Icons.Filled.Check else Icons.Filled.Info,
            contentDescription = if (granted) "Allowed" else "Needed",
            modifier = Modifier.padding(end = 10.dp).size(18.dp),
            tint = if (granted) Ink.Text3 else Ink.Text,
        )
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (granted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        if (!granted) {
            OutlinedButton(onClick = onGrant, enabled = enabled) { Text("Allow") }
        }
    }
}
