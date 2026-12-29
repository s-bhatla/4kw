package com.sbhatla.fourkw.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.MainActivity

private data class TabSpec(val id: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabSpec(MainActivity.TAB_TIMELINE, "Timeline", Icons.Filled.DateRange),
    TabSpec(MainActivity.TAB_GAPS, "Questions", Icons.Filled.Notifications),
    TabSpec(MainActivity.TAB_SETTINGS, "Settings", Icons.Filled.Settings),
)

/** [answerNewest]: opened from the question notification, so the newest question opens straight away. */
@Composable
fun AppScaffold(viewModel: MainViewModel, tab: String, answerNewest: Boolean, onAnswerOpened: () -> Unit, onTabSelected: (String) -> Unit) {
    val pending by viewModel.pendingGaps.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undo = remember(snackbars, scope) { UndoHost(snackbars, scope) }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        bottomBar = {
            NavigationBar {
                tabs.forEach { spec ->
                    NavigationBarItem(
                        selected = tab == spec.id,
                        onClick = { onTabSelected(spec.id) },
                        label = { Text(spec.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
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
        CompositionLocalProvider(LocalUndo provides undo) {
            when (tab) {
                MainActivity.TAB_GAPS -> GapsScreen(viewModel, answerNewest, onAnswerOpened, modifier)
                MainActivity.TAB_SETTINGS -> SettingsScreen(viewModel, modifier)
                else -> TimelineScreen(viewModel, modifier)
            }
        }
    }
}
