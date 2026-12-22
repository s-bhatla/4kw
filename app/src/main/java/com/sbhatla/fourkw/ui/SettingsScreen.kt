package com.sbhatla.fourkw.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val DAY_MINUTES = 24 * 60

@Composable
fun SettingsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    var showCategories by rememberSaveable { mutableStateOf(false) }
    if (showCategories) {
        CategoriesScreen(viewModel, onBack = { showCategories = false }, modifier = modifier)
        return
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Observe my day", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = config.trackingEnabled, onCheckedChange = viewModel::setTracking)
        }
        PermissionsPanel(permissions, onChanged = viewModel::refreshPermissions)
        HorizontalDivider()

        Section("Timeline") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Show the whole day", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Off: each day starts when you woke up and ends when you went to sleep. Sleep is still recorded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = config.showWholeDay, onCheckedChange = { on -> viewModel.updateConfig { it.copy(showWholeDay = on) } })
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = { showCategories = true }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Categories and colours", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Add categories and subcategories, rename them, change colours",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Ink.Text3)
            }
        }
        HorizontalDivider()

        Section("Sleep") {
            Text(
                "Phone idle for at least ${config.sleepMinOverlapMinutes} min inside this window is sleep, start to end. Never asked about.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Stepper(
                "Usually asleep from",
                clock(config.sleepStartMinute),
                onMinus = { viewModel.updateConfig { it.copy(sleepStartMinute = wrap(it.sleepStartMinute - 30)) } },
                onPlus = { viewModel.updateConfig { it.copy(sleepStartMinute = wrap(it.sleepStartMinute + 30)) } },
            )
            Stepper(
                "Until",
                clock(config.sleepEndMinute),
                onMinus = { viewModel.updateConfig { it.copy(sleepEndMinute = wrap(it.sleepEndMinute - 30)) } },
                onPlus = { viewModel.updateConfig { it.copy(sleepEndMinute = wrap(it.sleepEndMinute + 30)) } },
            )
        }
        HorizontalDivider()

        Section("Asking") {
            Stepper(
                "Ask about unaccounted time over",
                "${config.gapThresholdMinutes} min",
                onMinus = { viewModel.updateConfig { it.copy(gapThresholdMinutes = (it.gapThresholdMinutes - 15).coerceAtLeast(15)) } },
                onPlus = { viewModel.updateConfig { it.copy(gapThresholdMinutes = (it.gapThresholdMinutes + 15).coerceAtMost(240)) } },
            )
            Text(
                "You're asked once, the next time you unlock the phone. Ignored questions stay unknown.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()

        Section("Places") {
            Stepper(
                "Vacation / travel beyond",
                "${config.farAwayKm} km",
                onMinus = { viewModel.updateConfig { it.copy(farAwayKm = (it.farAwayKm - 10).coerceAtLeast(10)) } },
                onPlus = { viewModel.updateConfig { it.copy(farAwayKm = (it.farAwayKm + 10).coerceAtMost(1000)) } },
            )
        }
        HorizontalDivider()

        Section("Day") {
            Stepper(
                "Day starts at",
                clock(config.dayStartHour * 60),
                onMinus = { viewModel.updateConfig { it.copy(dayStartHour = (it.dayStartHour + 23) % 24) } },
                onPlus = { viewModel.updateConfig { it.copy(dayStartHour = (it.dayStartHour + 1) % 24) } },
            )
        }
        HorizontalDivider()

        Section("Updates") {
            UpdateSection()
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

private fun wrap(minute: Int) = ((minute % DAY_MINUTES) + DAY_MINUTES) % DAY_MINUTES

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)
