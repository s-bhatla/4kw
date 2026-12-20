package com.sbhatla.fourkw.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.MainActivity

@Composable
fun FourKwTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

private data class TabSpec(val id: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabSpec(MainActivity.TAB_TIMELINE, "Timeline", Icons.Filled.DateRange),
    TabSpec(MainActivity.TAB_GAPS, "Unaccounted", Icons.Filled.Notifications),
    TabSpec(MainActivity.TAB_PLACES, "Places", Icons.Filled.Place),
    TabSpec(MainActivity.TAB_SETTINGS, "Settings", Icons.Filled.Settings),
)

@Composable
fun AppScaffold(viewModel: MainViewModel, tab: String, onTabSelected: (String) -> Unit) {
    val pending by viewModel.pendingGaps.collectAsStateWithLifecycle()
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { spec ->
                    NavigationBarItem(
                        selected = tab == spec.id,
                        onClick = { onTabSelected(spec.id) },
                        label = { Text(spec.label) },
                        icon = {
                            if (spec.id == MainActivity.TAB_GAPS && pending.isNotEmpty()) {
                                BadgedBox(badge = { Badge { Text("${pending.size}") } }) { Icon(spec.icon, null) }
                            } else {
                                Icon(spec.icon, null)
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            MainActivity.TAB_GAPS -> GapsScreen(viewModel, modifier)
            MainActivity.TAB_PLACES -> PlacesScreen(viewModel, modifier)
            MainActivity.TAB_SETTINGS -> SettingsScreen(viewModel, modifier)
            else -> TimelineScreen(viewModel, modifier)
        }
    }
}
