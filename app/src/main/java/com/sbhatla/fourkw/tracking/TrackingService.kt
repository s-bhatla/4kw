package com.sbhatla.fourkw.tracking

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.sbhatla.fourkw.app
import com.sbhatla.fourkw.devices.DeviceSync
import com.sbhatla.fourkw.domain.PhoneEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Screen off/on and unlock broadcasts are only delivered to runtime-registered receivers,
 * so a foreground service keeps one alive. On every unlock it checks the idle period that
 * just ended and, if nothing explains it, interrupts with a notification.
 *
 * Some phones (this vivo among them) stop delivering the unlock broadcast, so while the screen is
 * on and locked the service also checks the lock screen itself; whichever notices first records the
 * unlock. Android's usage record later fills in exact unlock times and the apps used.
 *
 * Calls are noticed from the audio mode, which stays in a call mode for as long as a phone or internet call
 * is on, whatever app is in front and whether the screen is on or off. Android 12 and later report its changes.
 */
class TrackingService : Service() {
    /** Serialized so events are written and evaluated in arrival order. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** Reading devices over the network; kept apart so a slow computer never holds up recording phone events. */
    private val network = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Broadcasts arrive on the main thread; the lock-screen check runs there too, so this state needs no locking. */
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var unlockWatch: Job? = null
    private var unlockedThisScreenOn = false
    private var inCall = false
    private var audioModes: AudioManager.OnModeChangedListener? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = System.currentTimeMillis()
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    record(PhoneEventType.SCREEN_ON, now)
                    unlockedThisScreenOn = false
                    watchForUnlock()
                }
                Intent.ACTION_USER_PRESENT -> onUnlocked(now)
                Intent.ACTION_SCREEN_OFF -> {
                    unlockWatch?.cancel()
                    record(PhoneEventType.SCREEN_OFF, now)
                    syncUsage()
                }
                Intent.ACTION_SHUTDOWN -> record(PhoneEventType.SHUTDOWN, now)
            }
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
        if (interactive && !locked) onUnlocked(now) else if (interactive) watchForUnlock()
        // Started during a call: the restart above ended any call recorded before it, so this one starts now.
        val audio = getSystemService(AudioManager::class.java)
        onAudioMode(audio.mode)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = AudioManager.OnModeChangedListener(::onAudioMode)
            audio.addOnModeChangedListener(ContextCompat.getMainExecutor(this), listener)
            audioModes = listener
        }
        syncUsage()
        network.launch {
            while (true) {
                DeviceSync.syncAll(this@TrackingService)
                delay(DeviceSync.PERIOD_MS)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        unregisterReceiver(receiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioModes?.let { getSystemService(AudioManager::class.java).removeOnModeChangedListener(it) }
        }
        main.cancel()
        scope.cancel()
        network.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Polls the lock screen until it is gone; screen off cancels the wait. */
    private fun watchForUnlock() {
        unlockWatch?.cancel()
        val keyguard = getSystemService(KeyguardManager::class.java)
        unlockWatch = main.launch {
            while (keyguard.isKeyguardLocked) delay(UNLOCK_POLL_MS)
            onUnlocked(System.currentTimeMillis())
        }
    }

    /** One unlock per screen-on, however many ways it was noticed. */
    private fun onUnlocked(at: Long) {
        if (unlockedThisScreenOn) return
        unlockedThisScreenOn = true
        record(PhoneEventType.UNLOCK, at)
        unlockWatch?.cancel()
    }

    /** Phone calls use [AudioManager.MODE_IN_CALL]; WhatsApp, Meet and other internet calls [AudioManager.MODE_IN_COMMUNICATION]. */
    private fun onAudioMode(mode: Int) {
        val calling = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
        if (calling == inCall) return
        inCall = calling
        record(if (calling) PhoneEventType.CALL_START else PhoneEventType.CALL_END, System.currentTimeMillis())
    }

    private fun syncUsage() {
        scope.launch { UsageSync.sync(this@TrackingService) }
    }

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

    private companion object {
        const val UNLOCK_POLL_MS = 1_000L
    }
}
