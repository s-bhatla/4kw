package com.sbhatla.fourkw

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.sbhatla.fourkw.ui.AppScaffold
import com.sbhatla.fourkw.ui.FourKwTheme
import com.sbhatla.fourkw.ui.MainViewModel
import com.sbhatla.fourkw.util.Format

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val tab = mutableStateOf(TAB_TIMELINE)
    private val answerNewest = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The ground is always black-grey, so system bar icons are always light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        open(intent, fresh = savedInstanceState == null)
        setContent {
            FourKwTheme {
                AppScaffold(
                    viewModel,
                    tab.value,
                    answerNewest = answerNewest.value,
                    onAnswerOpened = { answerNewest.value = false },
                    onTabSelected = { tab.value = it },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent, fresh = true)
    }

    /** [fresh]: a new launch, not a recreation, so a question it asks to open is opened. */
    private fun open(intent: Intent, fresh: Boolean) {
        intent.getStringExtra(EXTRA_TAB)?.let { tab.value = it }
        if (fresh && intent.getBooleanExtra(EXTRA_ANSWER, false)) answerNewest.value = true
    }

    override fun onResume() {
        super.onResume()
        Format.hour24 = DateFormat.is24HourFormat(this)
        viewModel.onResume()
    }

    companion object {
        const val EXTRA_TAB = "tab"
        /** Open the newest question as soon as the app shows. */
        const val EXTRA_ANSWER = "answer"
        const val TAB_TIMELINE = "timeline"
        const val TAB_GLANCE = "glance"
        const val TAB_GAPS = "gaps"
        const val TAB_SETTINGS = "settings"
    }
}
