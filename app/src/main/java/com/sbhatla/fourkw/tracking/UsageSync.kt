package com.sbhatla.fourkw.tracking

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.core.content.edit
import com.sbhatla.fourkw.app
import com.sbhatla.fourkw.domain.UsageKind
import com.sbhatla.fourkw.domain.UsageSignal
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads Android's usage record ("Usage access"): the unlocks it logs even when the unlock broadcast
 * never arrives, and which app was in front. Each read continues where the last one stopped; the
 * first one goes back to when observation began.
 */
object UsageSync {
    private val mutex = Mutex()

    fun hasAccess(context: Context): Boolean =
        context.getSystemService(AppOpsManager::class.java)
            .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    suspend fun sync(context: Context) = mutex.withLock {
        if (!hasAccess(context)) return@withLock
        val repository = context.app.repository
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val from = prefs.getLong(CURSOR, -1L).takeIf { it >= 0 } ?: repository.coverageStart() ?: return@withLock
        val to = System.currentTimeMillis()
        if (to <= from) return@withLock
        val next = repository.ingestUsage(read(context, from, to), from, to)
        prefs.edit { putLong(CURSOR, next) }
    }

    private fun read(context: Context, from: Long, to: Long): List<UsageSignal> {
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, to)
        val signals = ArrayList<UsageSignal>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            val kind = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageKind.FOREGROUND
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> UsageKind.BACKGROUND
                UsageEvents.Event.KEYGUARD_HIDDEN -> UsageKind.UNLOCK
                UsageEvents.Event.KEYGUARD_SHOWN,
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN,
                -> UsageKind.LOCKED
                else -> continue
            }
            signals += UsageSignal(event.timeStamp, kind, event.packageName)
        }
        return signals
    }

    private const val PREFS = "usage-sync"
    private const val CURSOR = "read-from"
}
