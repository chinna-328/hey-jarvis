package com.screentalk.actions

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.text.format.DateFormat
import com.screentalk.R
import com.screentalk.core.StringResolver
import java.util.Calendar

/** Alarms, timers and reminders, plus the time helpers other actions share. */
internal class ClockActions(private val context: Context, private val strings: StringResolver) {
    fun run(a: PhoneAction): ActionResult = when (a) {
        is PhoneAction.SetAlarm -> setAlarm(a)
        is PhoneAction.SetTimer -> setTimer(a)
        is PhoneAction.Remind -> remind(a)
        else -> error("Not a clock action: $a")
    }

    private fun setAlarm(a: PhoneAction.SetAlarm): ActionResult = start(
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, a.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
            .apply { a.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
        ok = strings.get(R.string.act_alarm_set, clock(a.hour, a.minute)),
        fail = strings.get(R.string.act_no_clock)
    )

    private fun setTimer(a: PhoneAction.SetTimer): ActionResult = start(
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, a.seconds)
            .apply { a.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
        ok = strings.get(R.string.act_timer_set, duration(a.seconds)),
        fail = strings.get(R.string.act_no_clock)
    )

    /** In [inMinutes], or at [hour]:[minute] today (tomorrow if that's past). */
    fun timeFor(inMinutes: Int?, hour: Int?, minute: Int?): Long {
        val now = System.currentTimeMillis()
        return if (inMinutes != null) {
            now + inMinutes * MINUTE_MS
        } else {
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour ?: 0)
                set(Calendar.MINUTE, minute ?: 0)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis
        }
    }

    private fun remind(a: PhoneAction.Remind): ActionResult {
        val now = System.currentTimeMillis()
        val at = timeFor(a.inMinutes, a.hour, a.minute)
        val id = (now % Int.MAX_VALUE).toInt()
        val pending = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, ReminderReceiver::class.java)
                .putExtra(ReminderReceiver.EXTRA_TEXT, a.text)
                .putExtra(ReminderReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        val c = Calendar.getInstance().apply { timeInMillis = at }
        return ok(R.string.act_reminder, clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)), a.text)
    }

    /** Time like "7:05 AM" or "19:05", following the phone's 12/24-hour setting. */
    fun clock(hour: Int, minute: Int): String {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }
        return DateFormat.getTimeFormat(context).format(c.time)
    }

    private fun duration(seconds: Int): String = when {
        seconds % HOUR_S == 0 -> strings.plural(R.plurals.duration_hours, seconds / HOUR_S, seconds / HOUR_S)
        seconds % MINUTE_S == 0 -> strings.plural(R.plurals.duration_minutes, seconds / MINUTE_S, seconds / MINUTE_S)
        seconds > MINUTE_S -> strings.get(R.string.duration_min_sec, seconds / MINUTE_S, seconds % MINUTE_S)
        else -> strings.plural(R.plurals.duration_seconds, seconds, seconds)
    }

    private fun start(intent: Intent, ok: String, fail: String): ActionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return ActionResult(false, fail)
        context.startActivity(intent)
        return ActionResult(true, ok)
    }

    private fun ok(id: Int, vararg args: Any) = ActionResult(true, strings.get(id, *args))

    private companion object {
        const val MINUTE_S = 60
        const val HOUR_S = 3600
        const val MINUTE_MS = 60_000L
    }
}
