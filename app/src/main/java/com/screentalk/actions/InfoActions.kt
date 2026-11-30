package com.screentalk.actions

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.screentalk.R
import com.screentalk.core.StringResolver
import java.util.Calendar

/** Things Jarvis can tell without the internet: the time and date, and today's calendar. */
internal class InfoActions(private val context: Context, private val strings: StringResolver) {
    fun run(a: PhoneAction): ActionResult = when (a) {
        is PhoneAction.TellTime -> time()
        is PhoneAction.ReadCalendar -> calendar()
        else -> error("Not an info action: $a")
    }

    private fun time(): ActionResult {
        val now = System.currentTimeMillis()
        val time = DateFormat.getTimeFormat(context).format(now)
        val date = DateUtils.formatDateTime(context, now, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
        return ActionResult(true, strings.get(R.string.act_time, time, date))
    }

    /** The rest of today's events: "Standup at 10:00 AM. Dentist at 4:30 PM." */
    private fun calendar(): ActionResult {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return ActionResult(false, strings.get(R.string.act_need_calendar))
        }
        val now = System.currentTimeMillis()
        val endOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, LAST_HOUR)
            set(Calendar.MINUTE, LAST_MINUTE)
        }.timeInMillis
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, endOfDay)
        }.build()
        val events = mutableListOf<String>()
        context.contentResolver.query(
            uri,
            arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
            null,
            null,
            CalendarContract.Instances.BEGIN
        )?.use { c ->
            while (c.moveToNext() && events.size < MAX_EVENTS) {
                val title = c.getString(0).orEmpty().ifBlank { strings.get(R.string.calendar_untitled) }
                events +=
                    if (c.getInt(2) ==
                        1
                    ) {
                        title
                    } else {
                        strings.get(R.string.calendar_event, title, DateFormat.getTimeFormat(context).format(c.getLong(1)))
                    }
            }
        }
        return if (events.isEmpty()) {
            ActionResult(true, strings.get(R.string.act_calendar_empty))
        } else {
            ActionResult(true, strings.get(R.string.act_calendar, events.joinToString(". ")))
        }
    }

    private companion object {
        const val LAST_HOUR = 23
        const val LAST_MINUTE = 59
        const val MAX_EVENTS = 6
    }
}
