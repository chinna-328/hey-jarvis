package com.screentalk.actions

import org.json.JSONException
import org.json.JSONObject

/** Something Jarvis can do on the phone, requested by the model with an <action>{json}</action> tag. */
sealed interface PhoneAction {
    data class OpenApp(val name: String) : PhoneAction
    data class SetAlarm(val hour: Int, val minute: Int, val label: String?) : PhoneAction
    data class SetTimer(val seconds: Int, val label: String?) : PhoneAction

    /** Either [inMinutes] from now, or at [hour]:[minute] today/tomorrow. */
    data class Remind(val text: String, val inMinutes: Int?, val hour: Int?, val minute: Int?) : PhoneAction
    data class Call(val contact: String) : PhoneAction
    data class Message(val contact: String, val text: String, val app: String) : PhoneAction {
        companion object {
            const val SMS = "sms"
            const val WHATSAPP = "whatsapp"
        }
    }
    data class Flashlight(val on: Boolean) : PhoneAction
    data class Navigate(val place: String) : PhoneAction
    data class Play(val query: String, val app: String) : PhoneAction {
        companion object {
            const val YOUTUBE = "youtube"
            const val SPOTIFY = "spotify"
        }
    }
    data class OpenSettings(val page: String) : PhoneAction
    data class Remember(val fact: String) : PhoneAction
    data class Forget(val fact: String) : PhoneAction

    /** Media playback in whatever app is playing. */
    data class Media(val command: Command) : PhoneAction {
        enum class Command { PLAY, PAUSE, NEXT, PREVIOUS }
    }

    /** [direction] up/down/mute/unmute, or [percent] to set a level. */
    data class Volume(val direction: Direction?, val percent: Int?) : PhoneAction {
        enum class Direction { UP, DOWN, MUTE, UNMUTE }
    }

    data class DoNotDisturb(val on: Boolean) : PhoneAction

    /** Back, home, lock screen, screenshot… done through the accessibility service. */
    data class SystemControl(val control: Control) : PhoneAction {
        enum class Control { BACK, HOME, RECENTS, LOCK, SCREENSHOT, NOTIFICATIONS, QUICK_SETTINGS }
    }

    /** Read unread messages aloud, optionally only from one [app] or [contact]. */
    data class ReadMessages(val app: String?, val contact: String?) : PhoneAction

    /** Reply in the chat a notification came from; [contact] null = the newest message. */
    data class Reply(val contact: String?, val text: String) : PhoneAction

    /** Busy / Driving / Meeting / Sleep (auto-replies), or OFF. */
    data class SetMode(val mode: com.screentalk.automation.Mode) : PhoneAction

    /** Answer or reject a ringing call, or hang up. */
    data class CallControl(val command: Command) : PhoneAction {
        enum class Command { ANSWER, REJECT, END }
    }

    /** A multi-step task done by tapping and typing in other apps (see [com.screentalk.agent.ScreenAgent]). */
    data class DoTask(val goal: String) : PhoneAction

    /** "What time is it?", answered offline. */
    data object TellTime : PhoneAction

    /** The rest of today's calendar events. */
    data object ReadCalendar : PhoneAction

    /** Send an SMS later: in [inMinutes], or at [hour]:[minute] (today, or tomorrow if past). */
    data class ScheduleMessage(val contact: String, val text: String, val inMinutes: Int?, val hour: Int?, val minute: Int?) : PhoneAction
}

/** Calls and texts go through a confirm step first (see [ConfirmGate]). */
val PhoneAction.needsConfirm: Boolean
    get() = this is PhoneAction.Call ||
        this is PhoneAction.Message ||
        this is PhoneAction.Reply ||
        this is PhoneAction.ScheduleMessage

/** Reads the `<action>{json}</action>` tags the AI adds to a reply (see [com.screentalk.llm.Prompts]). */
object ActionParser {
    private val TAG = Regex("""<action>\s*(\{.*?\})\s*</action>""", RegexOption.DOT_MATCHES_ALL)
    private val HOURS = 0..23
    private val MINUTES = 0..59
    private const val MAX_TIMER_S = 24 * 60 * 60
    private const val MAX_REMINDER_MIN = 7 * 24 * 60
    private const val PERCENT_MAX = 100

    /** One parser per action type; each returns null when required fields are missing or out of range. */
    private val parsers: Map<String, (Fields) -> PhoneAction?> = mapOf(
        "open_app" to { f -> f.str("name")?.let(PhoneAction::OpenApp) },
        "set_alarm" to ::alarm,
        "set_timer" to { f -> f.int("seconds")?.takeIf { it in 1..MAX_TIMER_S }?.let { PhoneAction.SetTimer(it, f.str("label")) } },
        "remind" to ::reminder,
        "call" to { f -> f.str("contact")?.let(PhoneAction::Call) },
        "message" to ::message,
        "flashlight" to { f -> PhoneAction.Flashlight(f.bool("on", default = true)) },
        "navigate" to { f -> f.str("place")?.let(PhoneAction::Navigate) },
        "play" to ::play,
        "open_settings" to { f -> PhoneAction.OpenSettings(f.str("page")?.lowercase() ?: "main") },
        "remember" to { f -> f.str("fact")?.let(PhoneAction::Remember) },
        "forget" to { f -> f.str("fact")?.let(PhoneAction::Forget) },
        "media" to { f -> enumOf<PhoneAction.Media.Command>(f.str("command"))?.let(PhoneAction::Media) },
        "volume" to ::volume,
        "dnd" to { f -> PhoneAction.DoNotDisturb(f.bool("on", default = true)) },
        "system" to { f -> enumOf<PhoneAction.SystemControl.Control>(f.str("control"))?.let(PhoneAction::SystemControl) },
        "schedule_message" to ::scheduleMessage,
        "read_messages" to { f -> PhoneAction.ReadMessages(f.str("app"), f.str("contact")) },
        "reply" to { f -> f.str("text")?.let { PhoneAction.Reply(f.str("contact"), it) } },
        "mode" to { f -> enumOf<com.screentalk.automation.Mode>(f.str("mode"))?.let(PhoneAction::SetMode) },
        "read_calendar" to { _ -> PhoneAction.ReadCalendar },
        "do_task" to { f -> f.str("goal")?.let(PhoneAction::DoTask) },
        "call_control" to { f -> enumOf<PhoneAction.CallControl.Command>(f.str("command"))?.let(PhoneAction::CallControl) }
    )

    /** All valid actions in [text]; malformed ones are ignored. */
    fun parse(text: String): List<PhoneAction> = TAG.findAll(text).mapNotNull { m ->
        try {
            val o = JSONObject(m.groupValues[1])
            parsers[o.optString("type")]?.invoke(Fields(o))
        } catch (_: JSONException) {
            null
        }
    }.toList()

    private fun alarm(f: Fields): PhoneAction? {
        val h = f.int("hour") ?: return null
        val m = f.int("minute") ?: 0
        return if (h in HOURS && m in MINUTES) PhoneAction.SetAlarm(h, m, f.str("label")) else null
    }

    private fun reminder(f: Fields): PhoneAction? {
        val text = f.str("text") ?: return null
        val inMin = f.int("in_minutes")?.takeIf { it in 1..MAX_REMINDER_MIN }
        val h = f.int("hour")?.takeIf { it in HOURS }
        val m = (f.int("minute") ?: 0).takeIf { it in MINUTES }
        return if (inMin == null && h == null) null else PhoneAction.Remind(text, inMin, h, if (h != null) m else null)
    }

    private fun message(f: Fields): PhoneAction? {
        val contact = f.str("contact") ?: return null
        val app = f.str("app")?.lowercase().takeIf { it == PhoneAction.Message.WHATSAPP } ?: PhoneAction.Message.SMS
        return PhoneAction.Message(contact, f.str("text").orEmpty(), app)
    }

    private fun play(f: Fields): PhoneAction? {
        val query = f.str("query") ?: return null
        val app = f.str("app")?.lowercase().takeIf { it == PhoneAction.Play.SPOTIFY } ?: PhoneAction.Play.YOUTUBE
        return PhoneAction.Play(query, app)
    }

    private fun volume(f: Fields): PhoneAction? {
        val percent = f.int("percent")?.takeIf { it in 0..PERCENT_MAX }
        val dir = enumOf<PhoneAction.Volume.Direction>(f.str("direction"))
        return if (percent == null && dir == null) null else PhoneAction.Volume(dir, percent)
    }

    private fun scheduleMessage(f: Fields): PhoneAction? {
        val contact = f.str("contact") ?: return null
        val text = f.str("text") ?: return null
        val inMin = f.int("in_minutes")?.takeIf { it in 1..MAX_REMINDER_MIN }
        val h = f.int("hour")?.takeIf { it in HOURS }
        val m = (f.int("minute") ?: 0).takeIf { it in MINUTES }
        return if (inMin == null && h == null) null else PhoneAction.ScheduleMessage(contact, text, inMin, h, if (h != null) m else null)
    }

    private inline fun <reified E : Enum<E>> enumOf(name: String?): E? =
        name?.let { n -> enumValues<E>().firstOrNull { it.name.equals(n.replace(' ', '_'), ignoreCase = true) } }

    /** Lenient field access: blank or "null" strings and non-numbers count as missing. */
    private class Fields(private val o: JSONObject) {
        fun str(k: String) = o.optString(k, "").trim().takeIf { it.isNotEmpty() && it != "null" }

        fun int(k: String): Int? = if (o.has(k) && !o.isNull(k)) o.optInt(k, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE } else null

        fun bool(k: String, default: Boolean) = o.optBoolean(k, default)
    }
}
