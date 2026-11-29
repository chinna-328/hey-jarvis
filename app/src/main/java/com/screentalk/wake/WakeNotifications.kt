package com.screentalk.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.screentalk.MainActivity
import com.screentalk.R

/** Notifications for wake-word listening (Android requires one while the microphone is in use). */
internal object WakeNotifications {
    const val LISTENING_ID = 1
    private const val RESUME_ID = 2
    private const val CHANNEL_LISTENING = "wake_listening"
    private const val CHANNEL_ALERTS = "wake_alerts"
    private const val REQ_OPEN = 0
    private const val REQ_STOP = 1
    private const val REQ_RESUME = 2

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LISTENING, context.getString(R.string.wake_channel_listening), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.wake_channel_alerts), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    /** The ongoing "Listening for …" notification, with a Turn off action. */
    fun listening(context: Context, wakeLabel: String?): Notification {
        val open = PendingIntent.getActivity(context, REQ_OPEN, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            context,
            REQ_STOP,
            Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(context, CHANNEL_LISTENING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(context.getString(R.string.wake_notif_title, wakeLabel ?: context.getString(R.string.wake_label_fallback)))
            .setContentText(context.getString(R.string.wake_notif_text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.wake_notif_off), stop).build())
            .build()
    }

    /** Ask the user to open the app so listening can restart (e.g. after a reboot). */
    fun postResume(context: Context) {
        createChannels(context)
        val open = PendingIntent.getActivity(context, REQ_RESUME, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(context.getString(R.string.wake_paused_title))
            .setContentText(context.getString(R.string.wake_paused_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(RESUME_ID, n)
    }

    fun cancelResume(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(RESUME_ID)
    }
}
