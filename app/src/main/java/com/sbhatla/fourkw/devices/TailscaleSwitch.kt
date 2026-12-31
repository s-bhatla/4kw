package com.sbhatla.fourkw.devices

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import com.sbhatla.fourkw.domain.SyncProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Puts this phone on the tailnet only while 4kw reads the owner's computers. When Tailscale is off, it is
 * switched on through the commands Tailscale's app accepts from other apps, and switched off again once the
 * read is done. When it was already on, it is left alone, and another VPN is never pushed aside: Android
 * runs one VPN at a time.
 *
 * Tailscale runs each command as its own background job, in no promised order, so a stop sent while it is
 * still starting can be lost. Switching off therefore waits until the tunnel is gone, sending the stop again
 * while it isn't, and 4kw remembers on disk (Android may end 4kw mid-read) that the tunnel is its own: once
 * seen up after 4kw asked, or for a short while after a start that didn't come up in time. A tunnel the owner
 * brings up later is his and is left alone. Callers keep sessions from overlapping.
 */
object TailscaleSwitch {
    private const val CONNECT = "com.tailscale.ipn.CONNECT_VPN"
    private const val DISCONNECT = "com.tailscale.ipn.DISCONNECT_VPN"
    private const val RECEIVER = "com.tailscale.ipn.IPNReceiver"

    /** Tailscale's no-UI activity for the same commands; it wakes a stopped app more reliably, but only from the foreground. */
    private const val AUTOMATION = "com.tailscale.ipn.AutomationActivity"

    /** How long Tailscale may take to come up after being asked. */
    private const val CONNECT_TIMEOUT_MS = 20_000L

    /** How long switching off may take, and how often the stop is sent again meanwhile. */
    private const val DISCONNECT_TIMEOUT_MS = 15_000L
    private const val RESEND_MS = 3_000L
    private const val POLL_MS = 500L

    /**
     * How long Tailscale stays up, once on, before 4kw asks it to stop. Its start carries on for a moment
     * after the tunnel appears, and a stop landing then was seen lost, leaving Tailscale on.
     */
    private const val SETTLE_MS = 5_000L

    /** How long after 4kw asked a tunnel that came up late is still taken for the one it asked for. */
    private const val LATE_UP_MS = CONNECT_TIMEOUT_MS + 60_000L

    private const val PREFS = "tailscale_switch"
    private const val ASKED_AT = "askedAt"
    private const val SEEN_UP = "seenUp"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The tunnel, if up, is 4kw's: seen up after 4kw asked, or asked for moments ago and late to come up. */
    private fun ours(context: Context): Boolean {
        val prefs = prefs(context)
        return prefs.getBoolean(SEEN_UP, false) || System.currentTimeMillis() - prefs.getLong(ASKED_AT, 0) < LATE_UP_MS
    }

    private fun setAsked(context: Context, at: Long) =
        prefs(context).edit(commit = true) { putLong(ASKED_AT, at).putBoolean(SEEN_UP, false) }

    private fun setSeenUp(context: Context) = prefs(context).edit(commit = true) { putBoolean(SEEN_UP, true) }

    sealed interface Session {
        /** On the tailnet; [close] switches Tailscale off again when 4kw switched it on, [upAt] (0 when it was on already). */
        class Open internal constructor(private val context: Context, val switchedOn: Boolean, private val upAt: Long = 0) : Session {
            suspend fun close() {
                if (!switchedOn) return
                withContext(NonCancellable) { delay(upAt + SETTLE_MS - System.currentTimeMillis()) }
                switchOff(context)
            }
        }

        class Failed(val message: String, val problem: SyncProblem) : Session
    }

    /** Puts this phone on the tailnet; [foreground] while 4kw is on screen, which lets it ask Tailscale the more reliable way. */
    suspend fun open(context: Context, foreground: Boolean): Session = withContext(Dispatchers.IO) {
        if (DeviceSetup.phoneTailnetAddress(context) != null) return@withContext Session.Open(context, switchedOn = ours(context))
        if (context.packageManager.getLaunchIntentForPackage(DeviceSetup.TAILSCALE_PACKAGE) == null) {
            return@withContext Session.Failed("Tailscale isn't installed on this phone", SyncProblem.TAILSCALE_OFF)
        }
        if (DeviceSetup.otherVpnOn(context)) {
            return@withContext Session.Failed("Another VPN is on, so 4kw left Tailscale off", SyncProblem.OTHER_VPN)
        }
        setAsked(context, System.currentTimeMillis())
        send(context, CONNECT, foreground)
        try {
            var waited = 0L
            while (waited < CONNECT_TIMEOUT_MS) {
                delay(POLL_MS)
                waited += POLL_MS
                if (DeviceSetup.phoneTailnetAddress(context) != null) {
                    setSeenUp(context)
                    return@withContext Session.Open(context, switchedOn = true, upAt = System.currentTimeMillis())
                }
            }
        } catch (e: CancellationException) {
            send(context, DISCONNECT, foreground = false)
            throw e
        }
        // It may still come up later; for LATE_UP_MS it counts as 4kw's, so a read finding it on then switches it off.
        send(context, DISCONNECT, foreground = false)
        Session.Failed("Tailscale didn't connect", SyncProblem.TAILSCALE_OFF)
    }

    /** Tailscale still on from a read 4kw started and never finished (Android ended it), as a session to close; else null. */
    suspend fun leftOn(context: Context): Session.Open? = withContext(Dispatchers.IO) {
        if (ours(context) && DeviceSetup.phoneTailnetAddress(context) != null) Session.Open(context, switchedOn = true) else null
    }

    /** Sends the stop until the tunnel is gone; runs to the end even when the read was cancelled. */
    private suspend fun switchOff(context: Context) = withContext(NonCancellable + Dispatchers.IO) {
        var waited = 0L
        while (waited < DISCONNECT_TIMEOUT_MS) {
            if (waited % RESEND_MS == 0L) send(context, DISCONNECT, foreground = false)
            delay(POLL_MS)
            waited += POLL_MS
            if (DeviceSetup.phoneTailnetAddress(context) == null) {
                setAsked(context, 0)
                return@withContext
            }
        }
    }

    private fun send(context: Context, action: String, foreground: Boolean) {
        if (foreground) {
            try {
                context.startActivity(Intent(action).setClassName(DeviceSetup.TAILSCALE_PACKAGE, AUTOMATION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // An older Tailscale without it: the broadcast below does the same.
            } catch (e: SecurityException) {
                // Not allowed to start it from here: the broadcast below does the same.
            }
        }
        context.sendBroadcast(
            Intent(action).setClassName(DeviceSetup.TAILSCALE_PACKAGE, RECEIVER).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES),
        )
    }
}
