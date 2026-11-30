package com.screentalk.automation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.screentalk.MainActivity
import com.screentalk.R
import com.screentalk.appContainer
import com.screentalk.core.AppLog

/**
 * Shows the active mode as a notification with an End button, turns Do Not Disturb on for Sleep
 * and Meeting (and back off afterwards, only if Jarvis turned it on), and posts urgent-message alerts.
 */
class ModeNotifier(private val context: Context, private val settings: com.screentalk.data.settings.SettingsRepository) : UrgentAlert {
    private val nm get() = context.getSystemService(NotificationManager::class.java)

    fun createChannels() {
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MODE, context.getString(R.string.mode_channel), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_URGENT, context.getString(R.string.urgent_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setBypassDnd(true) // honoured when Jarvis has Do Not Disturb access
            }
        )
    }

    fun onModeChanged(mode: Mode) {
        syncDnd(mode)
        if (mode == Mode.OFF) {
            nm.cancel(MODE_ID)
            return
        }
        val end = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, EndModeReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(
            MODE_ID,
            Notification.Builder(context, CHANNEL_MODE)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(context.getString(R.string.mode_on_title, context.getString(modeName(mode))))
                .setContentText(context.getString(R.string.mode_on_text))
                .setOngoing(true)
                .setContentIntent(open)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.mode_end), end).build())
                .build()
        )
    }

    override fun show(from: String, text: String) {
        nm.notify(
            URGENT_ID + from.hashCode() % URGENT_RANGE,
            Notification.Builder(context, CHANNEL_URGENT)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(context.getString(R.string.urgent_title, from))
                .setContentText(text)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun syncDnd(mode: Mode) {
        if (!nm.isNotificationPolicyAccessGranted) return
        val wantsDnd = mode == Mode.SLEEP || mode == Mode.MEETING
        try {
            when {
                wantsDnd && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL -> {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    settings.dndByJarvis = true
                }

                !wantsDnd && settings.dndByJarvis -> {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    settings.dndByJarvis = false
                }
            }
        } catch (e: SecurityException) {
            AppLog.w("Do Not Disturb not changed", e)
        }
    }

    companion object {
        private const val CHANNEL_MODE = "mode"
        private const val CHANNEL_URGENT = "urgent"
        private const val MODE_ID = 40
        private const val URGENT_ID = 500
        private const val URGENT_RANGE = 100

        fun modeName(mode: Mode) = when (mode) {
            Mode.OFF -> R.string.mode_off
            Mode.BUSY -> R.string.mode_busy
            Mode.DRIVING -> R.string.mode_driving
            Mode.MEETING -> R.string.mode_meeting
            Mode.SLEEP -> R.string.mode_sleep
        }
    }
}

/** The notification's End button. */
class EndModeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.appContainer.modes.set(Mode.OFF)
}
