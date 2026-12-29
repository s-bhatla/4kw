package com.sbhatla.fourkw.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.sbhatla.fourkw.app
import com.sbhatla.fourkw.domain.Fix
import com.sbhatla.fourkw.domain.MINUTE
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Low-power, background location: balanced-power fixes every ~10 minutes delivered to
 * [LocationReceiver]. No continuous GPS; Android may throttle further in the background.
 */
object LocationTracker {
    private val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 10 * MINUTE)
        .setMinUpdateIntervalMillis(5 * MINUTE)
        .build()

    fun hasForegroundPermission(context: Context): Boolean =
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION) || granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasBackgroundPermission(context: Context): Boolean = granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    @SuppressLint("MissingPermission")
    fun start(context: Context) {
        if (!hasForegroundPermission(context) || !hasBackgroundPermission(context)) return
        LocationServices.getFusedLocationProviderClient(context).requestLocationUpdates(request, pendingIntent(context))
    }

    fun stop(context: Context) {
        LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(pendingIntent(context))
    }

    /** One accurate fix for registering a place; null when unavailable. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Fix? {
        if (!hasForegroundPermission(context)) return null
        val task = LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
        val location = suspendCancellableCoroutine<Location?> { cont ->
            task.addOnSuccessListener { cont.resume(it) }
            task.addOnFailureListener { cont.resume(null) }
        } ?: return null
        return Fix(location.time, location.latitude, location.longitude, location.accuracy)
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, LocationReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

class LocationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = LocationResult.extractResult(intent) ?: return
        val fixes = result.locations.map { Fix(it.time, it.latitude, it.longitude, it.accuracy) }
        if (fixes.isEmpty()) return
        val pending = goAsync()
        val app = context.app
        app.appScope.launch {
            try {
                app.repository.recordFixes(fixes)
                app.repository.backHomeToAsk()?.let { Notifications.notifyBackHome(context, it) }
            } finally {
                pending.finish()
            }
        }
    }
}

/** "End vacation" on the back-home notification. */
class VacationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_END) return
        val pending = goAsync()
        val app = context.app
        app.appScope.launch {
            try {
                app.repository.endVacation()
                Notifications.cancelBackHome(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_END = "com.sbhatla.fourkw.END_VACATION"
    }
}
