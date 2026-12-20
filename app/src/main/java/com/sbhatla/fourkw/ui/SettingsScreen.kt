package com.sbhatla.fourkw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val DAY_MINUTES = 24 * 60

@Composable
fun SettingsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()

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
