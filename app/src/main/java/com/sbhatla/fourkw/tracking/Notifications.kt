package com.sbhatla.fourkw.tracking

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sbhatla.fourkw.MainActivity
import com.sbhatla.fourkw.R
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.util.Format

object Notifications {
    const val CHANNEL_TRACKING = "tracking"
    const val CHANNEL_GAPS = "gaps"
    const val CHANNEL_VACATION = "vacation"
    const val ID_TRACKING = 1
    const val ID_GAPS = 2
    const val ID_VACATION = 3

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_TRACKING, "Observing", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Required while 4kw watches screen and unlock events"
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_GAPS, "Questions", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Asks what you were doing when nothing explains a period"
                },
                NotificationChannel(CHANNEL_VACATION, "Vacation mode", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Asks whether vacation is over when you're back home"
                },
            ),
        )
    }

    fun tracking(context: Context) =
        NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Observing your day")
            .setContentIntent(openApp(context, MainActivity.TAB_TIMELINE))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

    /** Heads-up prompt for the periods that just became unaccounted. */
    @SuppressLint("MissingPermission") // guarded by canPost()
    fun notifyGaps(context: Context, gaps: List<Interval>) {
        if (!canPost(context)) return
        val total = Format.duration(gaps.sumOf { it.durationMs })
        val text = if (gaps.size == 1) {
            "${Format.range(gaps.single())} ($total) is unaccounted for."
        } else {
            "${gaps.size} periods ($total) are unaccounted for: " + gaps.joinToString("; ") { Format.range(it) }
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_GAPS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("What were you doing?")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, MainActivity.TAB_GAPS, answer = true))
            .build()
        NotificationManagerCompat.from(context).notify(ID_GAPS, notification)
    }

    fun cancelGaps(context: Context) = NotificationManagerCompat.from(context).cancel(ID_GAPS)

    /** Vacation mode is on and the owner has been home since [arrivedAt]: is the vacation over? */
    @SuppressLint("MissingPermission") // guarded by canPost()
    fun notifyBackHome(context: Context, arrivedAt: Long) {
        if (!canPost(context)) return
        val text = "You've been home since ${Format.time(arrivedAt)}. End vacation mode so time away counts as usual again."
        val end = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, VacationReceiver::class.java).setAction(VacationReceiver.ACTION_END),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_VACATION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Back from vacation?")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, MainActivity.TAB_TIMELINE))
            .addAction(0, "End vacation", end)
            .build()
        NotificationManagerCompat.from(context).notify(ID_VACATION, notification)
    }

    fun cancelBackHome(context: Context) = NotificationManagerCompat.from(context).cancel(ID_VACATION)

    fun canPost(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun openApp(context: Context, tab: String, answer: Boolean = false): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TAB, tab)
            .putExtra(MainActivity.EXTRA_ANSWER, answer)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, tab.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
