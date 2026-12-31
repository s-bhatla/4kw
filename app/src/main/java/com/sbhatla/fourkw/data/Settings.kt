package com.sbhatla.fourkw.data

import android.content.Context
import androidx.core.content.edit
import com.sbhatla.fourkw.domain.Config
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Settings(context: Context, fileName: String = "settings") {
    private val prefs = context.getSharedPreferences(fileName, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val config: StateFlow<Config> = state.asStateFlow()

    @Synchronized
    fun update(transform: (Config) -> Config) {
        val next = transform(state.value)
        prefs.edit {
            putInt(DAY_START_HOUR, next.dayStartHour)
            putInt(SLEEP_START, next.sleepStartMinute)
            putInt(SLEEP_END, next.sleepEndMinute)
            putInt(SLEEP_MIN_OVERLAP, next.sleepMinOverlapMinutes)
            putInt(GAP_THRESHOLD, next.gapThresholdMinutes)
            putInt(FAR_AWAY_KM, next.farAwayKm)
            putInt(PLACE_MIN_DWELL, next.placeMinDwellMinutes)
            putBoolean(TRACKING, next.trackingEnabled)
            putBoolean(WHOLE_DAY, next.showWholeDay)
            putInt(PHONE_LANE_INDEX, next.phoneLaneIndex)
        }
        state.value = next
    }

    private fun read(): Config {
        val d = Config()
        return Config(
            dayStartHour = prefs.getInt(DAY_START_HOUR, d.dayStartHour),
            sleepStartMinute = prefs.getInt(SLEEP_START, d.sleepStartMinute),
            sleepEndMinute = prefs.getInt(SLEEP_END, d.sleepEndMinute),
            sleepMinOverlapMinutes = prefs.getInt(SLEEP_MIN_OVERLAP, d.sleepMinOverlapMinutes),
            gapThresholdMinutes = prefs.getInt(GAP_THRESHOLD, d.gapThresholdMinutes),
            farAwayKm = prefs.getInt(FAR_AWAY_KM, d.farAwayKm),
            placeMinDwellMinutes = prefs.getInt(PLACE_MIN_DWELL, d.placeMinDwellMinutes),
            trackingEnabled = prefs.getBoolean(TRACKING, d.trackingEnabled),
            showWholeDay = prefs.getBoolean(WHOLE_DAY, d.showWholeDay),
            phoneLaneIndex = prefs.getInt(PHONE_LANE_INDEX, d.phoneLaneIndex),
        )
    }

    private companion object {
        const val DAY_START_HOUR = "day_start_hour"
        const val SLEEP_START = "sleep_start_minute"
        const val SLEEP_END = "sleep_end_minute"
        const val SLEEP_MIN_OVERLAP = "sleep_min_overlap_minutes"
        const val GAP_THRESHOLD = "gap_threshold_minutes"
        const val FAR_AWAY_KM = "far_away_km"
        const val PLACE_MIN_DWELL = "place_min_dwell_minutes"
        const val TRACKING = "tracking_enabled"
        const val WHOLE_DAY = "show_whole_day"
        const val PHONE_LANE_INDEX = "phone_lane_index"
    }
}
