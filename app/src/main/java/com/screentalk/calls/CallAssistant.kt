package com.screentalk.calls

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import com.screentalk.R
import com.screentalk.ScreenReaderService
import com.screentalk.actions.SmsSender
import com.screentalk.automation.AutoReplier
import com.screentalk.automation.BusyPolicy
import com.screentalk.automation.CallDecision
import com.screentalk.automation.Contact
import com.screentalk.automation.Mode
import com.screentalk.automation.ModeRepository
import com.screentalk.core.AppLog
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.settings.SettingsRepository

/**
 * Everything about incoming calls: screening while a mode is on (reject + "I'm busy" text, unless
 * they call again within 3 minutes), announcing who's calling, and answering / rejecting /
 * hanging up by voice.
 */
class CallAssistant(
    private val context: Context,
    private val settings: SettingsRepository,
    private val modes: ModeRepository,
    private val policy: BusyPolicy,
    private val replier: AutoReplier,
    private val log: ActivityLog
) {
    private val telecom get() = context.getSystemService(TelecomManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var ringing: RingingCall? = null
    private var announcedKey: String? = null

    /** The incoming call's notification buttons: a fallback where TelecomManager isn't allowed. */
    private class RingingCall(val key: String, val caller: String, val answer: PendingIntent?, val decline: PendingIntent?)

    /** Called by [JarvisCallScreeningService] for each incoming call. */
    fun screen(number: String): CallDecision {
        val mode = modes.mode.value
        if (!settings.autoReplyCalls || mode == Mode.OFF || number.isBlank()) return CallDecision.RING
        val who = lookup(number)
        val decision = policy.decideCall(
            Contact(number, who != null, who?.starred == true),
            mode,
            settings.autoReplyAudience,
            System.currentTimeMillis()
        )
        val name = who?.name ?: number
        when (decision) {
            // Texting while the call is still ringing fails on some phones; send it once it's declined.
            CallDecision.REJECT_AND_TEXT -> main.postDelayed({ textBack(number, name, mode) }, TEXT_DELAY_MS)

            CallDecision.REJECT -> log.add(ActivityEntry.Kind.CALL_SCREENED, context.getString(R.string.log_call_declined, name))

            CallDecision.RING -> Unit
        }
        return decision
    }

    private fun textBack(number: String, name: String, mode: Mode) {
        val sms = SmsSender(context)
        if (!sms.allowed) {
            log.add(ActivityEntry.Kind.CALL_SCREENED, context.getString(R.string.log_call_declined, name))
            return
        }
        try {
            sms.send(number, replier.callReply(mode))
            log.add(ActivityEntry.Kind.CALL_SCREENED, context.getString(R.string.log_call_declined_texted, name))
        } catch (e: IllegalArgumentException) {
            AppLog.w("Busy text not sent", e)
        } catch (e: SecurityException) {
            AppLog.w("Busy text not sent", e)
        }
    }

    /** The phone app's incoming-call notification: remember its buttons and announce the caller. */
    fun onCallNotification(sbn: StatusBarNotification) {
        val n = sbn.notification
        val actions = n.actions.orEmpty()
        if (actions.size < 2) return // an ongoing call, not a ringing one
        val caller = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val answer = actions.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_CALL } ?: actions.last()
        val decline = actions.firstOrNull { it != answer }
        ringing = RingingCall(sbn.key, caller, answer.actionIntent, decline?.actionIntent)
        if (settings.announceCalls && announcedKey != sbn.key) {
            announcedKey = sbn.key
            ScreenReaderService.instance?.announceCall(caller)
        }
    }

    /** What the user said after the announcement. */
    fun onAnswer(answer: CallAnswer) {
        when (answer) {
            CallAnswer.ANSWER -> answer()

            CallAnswer.REJECT -> reject()

            CallAnswer.BUSY -> {
                val caller = ringing?.caller
                reject()
                caller?.let { name ->
                    lookupNumber(name)?.let {
                        textBack(
                            it,
                            name,
                            modes.mode.value.takeIf { m -> m != Mode.OFF } ?: Mode.BUSY
                        )
                    }
                }
            }
        }
    }

    /** Pick up the ringing call: TelecomManager when allowed, else the notification's Answer button. */
    fun answer(): Boolean {
        if (context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
            try {
                @Suppress("DEPRECATION") // still the only way for a non-dialer app to pick up
                telecom.acceptRingingCall()
                return true
            } catch (e: SecurityException) {
                AppLog.w("Can't answer the call", e)
            }
        }
        return fire(ringing?.answer)
    }

    /** Reject the ringing call or hang up the current one. */
    fun reject(): Boolean {
        if (context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
            try {
                @Suppress("DEPRECATION") // still the only way for a non-dialer app to hang up
                if (telecom.endCall()) return true
            } catch (e: SecurityException) {
                AppLog.w("Can't end the call", e)
            }
        }
        return fire(ringing?.decline)
    }

    /** Hang up the current call. */
    fun endCall(): Boolean = reject()

    private fun fire(p: PendingIntent?): Boolean = try {
        p?.send()
        p != null
    } catch (e: PendingIntent.CanceledException) {
        AppLog.w("Call button no longer available", e)
        false
    }

    private class Who(val name: String, val starred: Boolean)

    private fun lookup(number: String): Who? {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.STARRED),
            null,
            null,
            null
        )
            ?.use { c -> if (c.moveToFirst()) Who(c.getString(0).orEmpty(), c.getInt(1) == 1) else null }
    }

    private fun lookupNumber(name: String): String? {
        if (name.count { it.isDigit() } >= MIN_DIGITS) return name
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        return context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} = ?",
            arrayOf(name),
            null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    private companion object {
        const val MIN_DIGITS = 6
        const val TEXT_DELAY_MS = 2_000L
    }
}
