package com.sbhatla.fourkw.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.util.Format

@Composable
fun SettingsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val vacation by viewModel.vacation.collectAsStateWithLifecycle()
    val places by viewModel.places.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var showCategories by rememberSaveable { mutableStateOf(false) }
    if (showCategories) {
        CategoriesScreen(viewModel, onBack = { showCategories = false }, modifier = modifier)
        return
    }

    Column(modifier.fillMaxSize()) {
        ScreenTitle("Settings")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp)) {
            SwitchRow("Observe my day", null, config.trackingEnabled, onChange = viewModel::setTracking)
            PermissionsPanel(permissions, onChanged = viewModel::refreshPermissions)

            Section("Timeline") {
                SwitchRow(
                    "Show the whole day",
                    "Off: each day starts when you woke up and ends when you went to sleep. Sleep is still recorded.",
                    config.showWholeDay,
                    onChange = { on -> viewModel.updateConfig { it.copy(showWholeDay = on) } },
                )
                Stepper(
                    "Day starts at",
                    Format.timeOfDay(config.dayStartHour * 60),
                    onMinus = { viewModel.updateConfig { it.copy(dayStartHour = (it.dayStartHour + 23) % 24) } },
                    onPlus = { viewModel.updateConfig { it.copy(dayStartHour = (it.dayStartHour + 1) % 24) } },
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = { showCategories = true }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Categories and colours", style = MaterialTheme.typography.bodyLarge)
                        Hint("Add categories and subcategories, rename them, change colours")
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Ink.Text3)
                }
            }

            Section("Sleep") {
                Hint("Phone idle for at least ${config.sleepMinOverlapMinutes} min inside this window is sleep, start to end. Never asked about.")
                TimeSetting("Usually asleep from", config.sleepStartMinute) { m -> viewModel.updateConfig { it.copy(sleepStartMinute = m) } }
                TimeSetting("Until", config.sleepEndMinute) { m -> viewModel.updateConfig { it.copy(sleepEndMinute = m) } }
            }

            Section("Questions") {
                Stepper(
                    "Ask about time over",
                    "${config.gapThresholdMinutes} min",
                    onMinus = { viewModel.updateConfig { it.copy(gapThresholdMinutes = (it.gapThresholdMinutes - 15).coerceAtLeast(15)) } },
                    onPlus = { viewModel.updateConfig { it.copy(gapThresholdMinutes = (it.gapThresholdMinutes + 15).coerceAtMost(240)) } },
                )
                Hint("Unexplained time this long is asked about once, the next time you unlock the phone. Ignored questions stay unknown.")
            }

            Section("Places") {
                PlacesSection(viewModel)
            }

            Section("Devices") {
                DevicesSection(viewModel)
            }

            Section("Vacation") {
                val hasHome = places.any { it.kind == PlaceKind.HOME }
                Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Vacation mode", style = MaterialTheme.typography.bodyLarge)
                            ColorDot(catalog.category(Builtin.VACATION).color, 8)
                        }
                        Hint(
                            when {
                                vacation != null -> "On since ${Format.dayTime(vacation!!.since)}. Waking time away from Home counts as Vacation, and nothing is asked about it."
                                !hasHome -> "Save Home under Places first: time away is measured from it."
                                else -> "While on, waking time away from Home counts as Vacation and nothing is asked about it. Once you're back home, you're asked whether it's over."
                            },
                        )
                    }
                    InkSwitch(checked = vacation != null, onCheckedChange = { viewModel.setVacation(it) }, enabled = hasHome || vacation != null)
                }
                Stepper(
                    "Far from Home counts as Vacation beyond",
                    "${config.farAwayKm} km",
                    onMinus = { viewModel.updateConfig { it.copy(farAwayKm = (it.farAwayKm - 10).coerceAtLeast(10)) } },
                    onPlus = { viewModel.updateConfig { it.copy(farAwayKm = (it.farAwayKm + 10).coerceAtMost(1000)) } },
                )
            }

            Section("Updates") {
                UpdateSection()
            }
        }
    }
}

/** A titled group: a hairline, then more space above the title than below it. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    HorizontalDivider(Modifier.padding(top = 16.dp), color = Ink.Hairline)
    Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = Ink.Text2, modifier = Modifier.padding(bottom = 2.dp))
        content()
    }
}

@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Hint(it) }
        }
        InkSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
