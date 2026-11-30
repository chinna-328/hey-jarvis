package com.screentalk.actions

import com.screentalk.R
import com.screentalk.automation.ModeNotifier
import com.screentalk.automation.ModeRepository
import com.screentalk.calls.CallAssistant
import com.screentalk.capture.PrivacyFilter
import com.screentalk.core.StringResolver
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.activity.ActivityLog
import com.screentalk.notify.JarvisNotificationListener
import com.screentalk.notify.MessageInbox

/** Reading and replying to messages, modes, and call control. */
internal class MessageActions(
    private val inbox: MessageInbox,
    private val modes: ModeRepository,
    private val calls: CallAssistant,
    private val strings: StringResolver,
    private val log: ActivityLog,
    /** Sends a normal message when there's no notification to reply to. */
    private val fallback: (PhoneAction.Message) -> ActionResult
) {
    fun run(a: PhoneAction): ActionResult = when (a) {
        is PhoneAction.ReadMessages -> read(a)
        is PhoneAction.Reply -> reply(a)
        is PhoneAction.SetMode -> setMode(a)
        is PhoneAction.CallControl -> callControl(a)
        else -> error("Not a message action: $a")
    }

    /**
     * "Ravi on WhatsApp: running late. Mom: call me." Codes and card numbers are masked, since this
     * text becomes part of the chat the AI sees.
     */
    private fun read(a: PhoneAction.ReadMessages): ActionResult {
        if (JarvisNotificationListener.instance == null) return ActionResult(false, strings.get(R.string.act_need_notification_access))
        val list = inbox.unread(a.app, a.contact)
        if (list.isEmpty()) return ActionResult(true, strings.get(R.string.act_no_messages))
        val text = list.take(MAX_READ).joinToString(" ") { m ->
            val who = if (m.isGroup) strings.get(R.string.msg_in_group, m.sender, m.conversation) else m.sender
            strings.get(R.string.msg_line, who, m.app, sentence(PrivacyFilter.mask(m.text)))
        }
        return ActionResult(true, text)
    }

    private fun reply(a: PhoneAction.Reply): ActionResult {
        val m = inbox.find(a.contact)
        val handle = m?.replyHandle
        if (m == null || handle == null) {
            return a.contact?.let { fallback(PhoneAction.Message(it, a.text, PhoneAction.Message.SMS)) }
                ?: ActionResult(false, strings.get(R.string.act_no_messages))
        }
        if (!handle.reply(a.text)) return ActionResult(false, strings.get(R.string.act_reply_failed, m.conversation))
        inbox.remove(m.key)
        log.add(ActivityEntry.Kind.MESSAGE, strings.get(R.string.log_replied, m.conversation, m.app, a.text))
        return ActionResult(true, strings.get(R.string.act_replied, m.conversation, m.app))
    }

    private fun setMode(a: PhoneAction.SetMode): ActionResult {
        modes.set(a.mode)
        return ActionResult(
            true,
            if (a.mode == com.screentalk.automation.Mode.OFF) {
                strings.get(R.string.act_mode_off)
            } else {
                strings.get(R.string.act_mode_on, strings.get(ModeNotifier.modeName(a.mode)))
            }
        )
    }

    private fun callControl(a: PhoneAction.CallControl): ActionResult {
        val ok = when (a.command) {
            PhoneAction.CallControl.Command.ANSWER -> calls.answer()
            PhoneAction.CallControl.Command.REJECT -> calls.reject()
            PhoneAction.CallControl.Command.END -> calls.endCall()
        }
        return if (ok) ActionResult(true, strings.get(R.string.act_done)) else ActionResult(false, strings.get(R.string.act_no_call))
    }

    private fun sentence(t: String) = t.trim().let { if (it.lastOrNull() in END_MARKS) it else "$it." }

    private companion object {
        const val MAX_READ = 5
        val END_MARKS = setOf('.', '!', '?', '…', '।')
    }
}
