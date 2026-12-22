package com.sbhatla.fourkw.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.Subcategory

val Category.color: Color get() = Color(argb)

val Subcategory.color: Color get() = Color(argb)

val Block.color: Color get() = Color(argb)

@Composable
fun ColorDot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).background(color, CircleShape))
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
                FilterChip(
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
                    FilterChip(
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

@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onMinus) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Text(value, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onPlus) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

/** Every grant the observer needs, each with a direct way to fix it. */
@Composable
fun PermissionsPanel(permissions: PermissionState, onChanged: () -> Unit) {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PermissionRow("Notifications (to ask about unaccounted time)", permissions.notifications) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        PermissionRow("Location (gym, going out, vacations)", permissions.location) {
            locationLauncher.launch(
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
        PermissionRow("Location “Allow all the time”", permissions.backgroundLocation, enabled = permissions.location) {
            backgroundLauncher.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        PermissionRow("Unrestricted battery (keeps the observer alive)", permissions.batteryUnrestricted) {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
            )
        }
        PermissionRow("Usage access (unlocks, YouTube and Instagram time)", permissions.usageAccess) {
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
