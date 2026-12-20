package com.sbhatla.fourkw

import android.app.Application
import android.content.Context
import android.text.format.DateFormat
import com.sbhatla.fourkw.util.Format
import com.sbhatla.fourkw.data.AppDatabase
import com.sbhatla.fourkw.data.Repository
import com.sbhatla.fourkw.data.Settings
import com.sbhatla.fourkw.tracking.Notifications
import com.sbhatla.fourkw.tracking.Tracking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class FourKwApp : Application() {
    lateinit var repository: Repository
        private set

    /** Outlives any component; used by receivers that hand work off with goAsync(). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        Format.hour24 = DateFormat.is24HourFormat(this)
        repository = Repository(AppDatabase.create(this), Settings(this))
        Notifications.createChannels(this)
        Tracking.resumeIfEnabled(this)
    }
}

val Context.app: FourKwApp get() = applicationContext as FourKwApp
