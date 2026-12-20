package com.sbhatla.fourkw.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.sbhatla.fourkw.app

object Tracking {
    /** Idempotent: re-starting a running service or re-requesting the same location PendingIntent is a no-op. */
    fun start(context: Context) {
        ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java))
        LocationTracker.start(context)
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, TrackingService::class.java))
        LocationTracker.stop(context)
    }

    fun resumeIfEnabled(context: Context) {
        if (context.app.repository.settings.config.value.trackingEnabled) {
            try {
                start(context)
            } catch (_: IllegalStateException) {
                // Background start disallowed (e.g. process revived by a broadcast); boot or next app open restarts it.
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Tracking.resumeIfEnabled(context)
        }
    }
}
