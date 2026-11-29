package com.screentalk.actions

import org.json.JSONObject

/** Something Jarvis can do on the phone, requested by the model with an <action>{json}</action> tag. */
sealed interface PhoneAction {
    data class OpenApp(val name: String) : PhoneAction
    data class SetAlarm(val hour: Int, val minute: Int, val label: String?) : PhoneAction
    data class SetTimer(val seconds: Int, val label: String?) : PhoneAction
    /** Either [inMinutes] from now, or at [hour]:[minute] today/tomorrow. */
    data class Remind(val text: String, val inMinutes: Int?, val hour: Int?, val minute: Int?) : PhoneAction
    data class Call(val contact: String) : PhoneAction
    data class Message(val contact: String, val text: String, val app: String) : PhoneAction
    data class Flashlight(val on: Boolean) : PhoneAction
    data class Navigate(val place: String) : PhoneAction
    data class Play(val query: String, val app: String) : PhoneAction
    data class OpenSettings(val page: String) : PhoneAction
    data class Remember(val fact: String) : PhoneAction
    data class Forget(val fact: String) : PhoneAction
}

object ActionParser {
    private val TAG = Regex("""<action>\s*(\{.*?\})\s*</action>""", RegexOption.DOT_MATCHES_ALL)

    /** All valid actions in [text]; malformed ones are ignored. */
    fun parse(text: String): List<PhoneAction> = TAG.findAll(text).mapNotNull { m ->
        runCatching { toAction(JSONObject(m.groupValues[1])) }.getOrNull()
    }.toList()

    private fun toAction(o: JSONObject): PhoneAction? {
        fun str(k: String) = o.optString(k, "").trim().takeIf { it.isNotEmpty() && it != "null" }
        fun int(k: String) = if (o.has(k) && !o.isNull(k)) o.optInt(k, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE } else null
        return when (o.optString("type")) {
            "open_app" -> str("name")?.let { PhoneAction.OpenApp(it) }
            "set_alarm" -> {
                val h = int("hour") ?: return null
                val m = int("minute") ?: 0
                if (h !in 0..23 || m !in 0..59) null else PhoneAction.SetAlarm(h, m, str("label"))
            }
            "set_timer" -> int("seconds")?.takeIf { it in 1..86_400 }?.let { PhoneAction.SetTimer(it, str("label")) }
            "remind" -> {
                val text = str("text") ?: return null
                val inMin = int("in_minutes")?.takeIf { it in 1..60 * 24 * 7 }
                val h = int("hour")?.takeIf { it in 0..23 }
                val m = (int("minute") ?: 0).takeIf { it in 0..59 }
                if (inMin == null && h == null) null else PhoneAction.Remind(text, inMin, h, if (h != null) m else null)
            }
            "call" -> str("contact")?.let { PhoneAction.Call(it) }
            "message" -> {
                val c = str("contact") ?: return null
                val app = str("app")?.lowercase().takeIf { it == "whatsapp" } ?: "sms"
                PhoneAction.Message(c, str("text").orEmpty(), app)
            }
            "flashlight" -> PhoneAction.Flashlight(o.optBoolean("on", true))
            "navigate" -> str("place")?.let { PhoneAction.Navigate(it) }
            "play" -> str("query")?.let {
                PhoneAction.Play(it, str("app")?.lowercase().takeIf { a -> a == "spotify" } ?: "youtube")
            }
            "open_settings" -> PhoneAction.OpenSettings(str("page")?.lowercase() ?: "main")
            "remember" -> str("fact")?.let { PhoneAction.Remember(it) }
            "forget" -> str("fact")?.let { PhoneAction.Forget(it) }
            else -> null
        }
    }
}
