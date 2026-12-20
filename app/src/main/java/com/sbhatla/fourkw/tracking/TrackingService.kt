package com.sbhatla.fourkw.tracking

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.sbhatla.fourkw.app
import com.sbhatla.fourkw.domain.PhoneEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Screen off/on and unlock broadcasts are only delivered to runtime-registered receivers,
 * so a foreground service keeps one alive. On every unlock it checks the idle period that
 * just ended and, if nothing explains it, interrupts with a notification.
 */
class TrackingService : Service() {
    /** Serialized so events are written and evaluated in arrival order. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val type = when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> PhoneEventType.SCREEN_OFF
                Intent.ACTION_SCREEN_ON -> PhoneEventType.SCREEN_ON
                Intent.ACTION_USER_PRESENT -> PhoneEventType.UNLOCK
                Intent.ACTION_SHUTDOWN -> PhoneEventType.SHUTDOWN
                else -> return
            }
            record(type, System.currentTimeMillis())
        }
    }

    override fun onCreate() {
        super.onCreate()
        val notification = Notifications.tracking(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Notifications.ID_TRACKING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifications.ID_TRACKING, notification)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val now = System.currentTimeMillis()
        record(PhoneEventType.TRACKING_STARTED, now)
        // Started while the phone is unlocked and in hand: that is the start of a usage session.
        val interactive = getSystemService(PowerManager::class.java).isInteractive
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (interactive && !locked) record(PhoneEventType.UNLOCK, now)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        unregisterReceiver(receiver)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun record(type: PhoneEventType, at: Long) {
        val repository = app.repository
        scope.launch {
            repository.recordPhoneEvent(type, at)
            if (type == PhoneEventType.UNLOCK) {
                val gaps = repository.detectGapsOnUnlock(at)
                if (gaps.isNotEmpty()) Notifications.notifyGaps(this@TrackingService, gaps)
            }
        }
    }
}
