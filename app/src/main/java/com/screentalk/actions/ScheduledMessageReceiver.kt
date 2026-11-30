package com.screentalk.actions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.screentalk.R
import com.screentalk.appContainer
import com.screentalk.core.AppLog
import com.screentalk.data.activity.ActivityEntry

/** Sends a text the user scheduled ("text Mom at 9 pm happy birthday"), and logs it. */
class ScheduledMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
        val name = intent.getStringExtra(EXTRA_NAME) ?: number
        val text = intent.getStringExtra(EXTRA_TEXT) ?: return
        val c = context.appContainer
        try {
            SmsSender(context).send(number, text)
            c.activity.add(ActivityEntry.Kind.MESSAGE, context.getString(R.string.log_scheduled_sent, name, text))
        } catch (e: SecurityException) {
            AppLog.w("Scheduled text not sent", e)
            c.activity.add(ActivityEntry.Kind.MESSAGE, context.getString(R.string.log_scheduled_failed, name))
        } catch (e: IllegalArgumentException) {
            AppLog.w("Scheduled text not sent", e)
            c.activity.add(ActivityEntry.Kind.MESSAGE, context.getString(R.string.log_scheduled_failed, name))
        }
    }

    companion object {
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NAME = "name"
        const val EXTRA_TEXT = "text"
    }
}
