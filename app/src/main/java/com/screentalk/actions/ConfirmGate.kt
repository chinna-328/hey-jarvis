package com.screentalk.actions

import com.screentalk.R
import com.screentalk.core.StringResolver
import com.screentalk.data.settings.ConfirmMode

/**
 * The last check before Jarvis calls or texts someone. [ConfirmMode.COUNTDOWN]: it goes ahead
 * unless the user says a cancel word in time. [ConfirmMode.ASK]: only after a clear yes.
 */
object ConfirmGate {
    /** How long to listen for "cancel" (countdown) or "yes" (ask). */
    const val COUNTDOWN_MS = 3_000L
    const val ASK_MS = 6_000L

    private val CANCEL = setOf(
        "cancel", "stop", "wait", "no", "nope", "don't", "dont", "hold", "abort",
        "nahi", "nahin", "mat", "ruko", "ruk", "rukko", "band", // Hindi
        "vaddu", "aagu", "aapu", "vadhu", "venda", "beda" // Telugu, Tamil, Kannada
    )
    private val YES = setOf(
        "yes", "yeah", "yep", "yup", "ok", "okay", "sure", "go", "do it", "send it", "call",
        "haan", "han", "ha", "haa", "theek", "kar do", // Hindi
        "avunu", "sare", "sari", "cheyyi", "pampu", "aamaa", "houdu" // Telugu, Tamil, Kannada
    )

    fun isCancel(heard: String): Boolean = words(heard).any { it in CANCEL } || CANCEL.any { ' ' in it && heard.lowercase().contains(it) }

    private fun isYes(heard: String): Boolean {
        val h = heard.lowercase()
        return words(h).any { it in YES } || YES.any { ' ' in it && h.contains(it) }
    }

    /** True to go ahead, given what the user said during the window ("" if nothing). */
    fun proceed(mode: ConfirmMode, heard: String): Boolean = when (mode) {
        ConfirmMode.SCREEN -> true
        ConfirmMode.COUNTDOWN -> !isCancel(heard)
        ConfirmMode.ASK -> isYes(heard) && !isCancel(heard)
    }

    fun windowMs(mode: ConfirmMode) = if (mode == ConfirmMode.ASK) ASK_MS else COUNTDOWN_MS

    /** What Jarvis says before acting, e.g. "Calling Mom. Say cancel to stop." */
    fun prompt(action: PhoneAction, mode: ConfirmMode, strings: StringResolver): String {
        val ask = mode == ConfirmMode.ASK
        return when (action) {
            is PhoneAction.Call -> strings.get(if (ask) R.string.ask_call else R.string.confirm_call, action.contact)

            is PhoneAction.Message -> strings.get(
                when {
                    action.app == PhoneAction.Message.WHATSAPP -> if (ask) R.string.ask_whatsapp else R.string.confirm_whatsapp
                    ask -> R.string.ask_text
                    else -> R.string.confirm_text
                },
                action.contact,
                action.text
            )

            is PhoneAction.Reply -> strings.get(
                if (ask) R.string.ask_reply else R.string.confirm_reply,
                action.contact ?: strings.get(R.string.reply_latest),
                action.text
            )

            is PhoneAction.ScheduleMessage ->
                strings.get(if (ask) R.string.ask_schedule else R.string.confirm_schedule, action.contact, action.text)

            else -> ""
        }
    }

    private fun words(s: String) = s.lowercase().split(Regex("""[^\p{L}']+""")).filter { it.isNotEmpty() }
}
