package com.sbhatla.fourkw

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.sbhatla.fourkw.ui.AppScaffold
import com.sbhatla.fourkw.ui.FourKwTheme
import com.sbhatla.fourkw.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val tab = mutableStateOf(TAB_TIMELINE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intent.getStringExtra(EXTRA_TAB)?.let { tab.value = it }
        setContent {
            FourKwTheme {
                AppScaffold(viewModel, tab.value, onTabSelected = { tab.value = it })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_TAB)?.let { tab.value = it }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_TIMELINE = "timeline"
        const val TAB_GAPS = "gaps"
        const val TAB_PLACES = "places"
        const val TAB_SETTINGS = "settings"
    }
}
