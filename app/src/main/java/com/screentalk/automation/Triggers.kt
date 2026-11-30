package com.screentalk.automation

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import com.screentalk.appContainer
import com.screentalk.core.AppLog
import com.screentalk.data.settings.SettingsRepository

/**
 * Turns Meeting mode on while a "busy" calendar event is going on, and off when it ends. Checks
 * again at the next start or end time. A mode the user chose is never changed.
 */
class CalendarTrigger(private val context: Context, private val settings: SettingsRepository, private val modes: ModeRepository) {
    fun check() {
        if (!settings.calendarMeetings || !allowed()) return
        val now = System.currentTimeMillis()
        val events = events(now - MINUTE_MS, now + DAY_MS)
        val current = events.firstOrNull { it.start <= now && it.end > now }
        val userChose = modes.mode.value != Mode.OFF && modes.source == ModeSource.USER
        when {
            userChose -> Unit
            current != null -> if (modes.mode.value != Mode.MEETING) modes.set(Mode.MEETING, ModeSource.CALENDAR)
            else -> modes.endIfFrom(ModeSource.CALENDAR)
        }
        val next = current?.end ?: events.firstOrNull { it.start > now }?.start ?: (now + HOUR_MS)
        schedule(next + SLACK_MS)
    }

    private class Event(val start: Long, val end: Long)

    private fun events(from: Long, to: Long): List<Event> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val list = mutableListOf<Event>()
        try {
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END),
                "${CalendarContract.Instances.AVAILABILITY} = ? AND ${CalendarContract.Instances.ALL_DAY} = 0 AND " +
                    "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ?",
                arrayOf(
                    CalendarContract.Instances.AVAILABILITY_BUSY.toString(),
                    CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED.toString()
                ),
                CalendarContract.Instances.BEGIN
            )?.use { c -> while (c.moveToNext()) list += Event(c.getLong(0), c.getLong(1)) }
        } catch (e: SecurityException) {
            AppLog.w("Calendar not readable", e)
        }
        return list
    }

    private fun schedule(at: Long) {
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, CalendarCheckReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    private fun allowed() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MINUTE_MS = 60_000L
        const val HOUR_MS = 60 * MINUTE_MS
        const val DAY_MS = 24 * HOUR_MS
        const val SLACK_MS = 30_000L
    }
}

/** Re-checks the calendar at the times [CalendarTrigger] scheduled. */
class CalendarCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.appContainer.calendarTrigger.check()
}

/** Driving mode while the chosen car Bluetooth device is connected. */
class CarBluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.appContainer
        val car = c.settings.carDevice ?: return
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } ?: return
        val address = try {
            device.address
        } catch (e: SecurityException) {
            AppLog.w("No Bluetooth permission", e)
            return
        }
        if (address != car) return
        val userChose = c.modes.mode.value != Mode.OFF && c.modes.source == ModeSource.USER
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> if (!userChose) c.modes.set(Mode.DRIVING, ModeSource.CAR)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> c.modes.endIfFrom(ModeSource.CAR)
        }
    }
}
