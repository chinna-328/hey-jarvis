package com.screentalk.automation

import com.screentalk.R
import com.screentalk.core.StringResolver
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.notify.InboxMessage

/** Posts an "urgent message" alert that gets through Do Not Disturb. */
fun interface UrgentAlert {
    fun show(from: String, text: String)
}

/** While a mode is on, answers messages with the user's "I'm busy" text (see [BusyPolicy]). */
class AutoReplier(
    private val settings: SettingsRepository,
    private val modes: ModeRepository,
    private val policy: BusyPolicy,
    private val log: ActivityLog,
    private val strings: StringResolver,
    private val urgent: UrgentAlert,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun onMessage(m: InboxMessage) {
        val mode = modes.mode.value
        // Apps re-post older notifications; only messages that arrived during the mode count.
        if (mode == Mode.OFF || m.time < modes.since) return
        if (BusyPolicy.isUrgent(m.text)) urgent.show(m.sender, m.text)
        if (!settings.autoReplyMessages) return
        val sender = Contact(id = m.packageName + "/" + m.conversation, known = !looksLikeNumber(m.sender))
        if (!policy.shouldReplyToMessage(sender, m.isGroup, mode, settings.autoReplyAudience, now())) return
        val text = messageReply(mode)
        if (m.replyHandle?.reply(text) == true) {
            log.add(ActivityEntry.Kind.AUTO_REPLY, strings.get(R.string.log_auto_replied, m.conversation, m.app))
        }
    }

    /** The user's own text ("{mode}" filled in), or the default for the phone's language. */
    fun messageReply(mode: Mode) =
        settings.messageReply?.let { BusyPolicy.fill(it, modeWords(mode)) } ?: strings.get(R.string.reply_message_default, modeWords(mode))

    fun callReply(mode: Mode) =
        settings.callReply?.let { BusyPolicy.fill(it, modeWords(mode)) } ?: strings.get(R.string.reply_call_default, modeWords(mode))

    fun modeWords(mode: Mode): String = strings.get(
        when (mode) {
            Mode.DRIVING -> R.string.mode_words_driving
            Mode.MEETING -> R.string.mode_words_meeting
            Mode.SLEEP -> R.string.mode_words_sleep
            else -> R.string.mode_words_busy
        }
    )

    private fun looksLikeNumber(s: String) = s.count { it.isDigit() } >= MIN_DIGITS && s.none { it.isLetter() }

    private companion object {
        const val MIN_DIGITS = 6
    }
}
