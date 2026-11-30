package com.screentalk.actions

/** Turns [CommandRules] matches into [PhoneAction]s; null when a match doesn't make sense. */
internal object CommandBuilders {
    private const val MAX_NAME_WORDS = 4
    private val NOT_NAMES = setOf(
        "me", "it", "this", "that", "back", "what", "how", "why", "when", "where", "who", "is", "are", "the shots",
        "off", "option", "options", "center", "log", "history", "of duty"
    )

    fun one(a: PhoneAction?) = a?.let(::listOf)

    /** A named group's text, or null if it didn't match or this rule has no such group. */
    fun MatchResult.g(name: String): String? = try {
        groups[name]?.value?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: IllegalArgumentException) {
        null
    }

    fun youtube(q: String?) = q?.let { one(PhoneAction.Play(it, PhoneAction.Play.YOUTUBE)) }

    fun spotify(q: String?) = q?.let { one(PhoneAction.Play(it, PhoneAction.Play.SPOTIFY)) }

    private fun name(raw: String?): String? {
        val n = raw?.trim(',', ' ')?.replace(Regex("""^my\s+""", RegexOption.IGNORE_CASE), "") ?: return null
        val words = n.split(' ')
        return n.takeIf {
            it.isNotEmpty() && words.size <= MAX_NAME_WORDS && n.lowercase() !in NOT_NAMES &&
                words[0].lowercase() !in NOT_NAMES
        }
    }

    fun call(who: String?) = name(who)?.let { one(PhoneAction.Call(it)) }

    fun message(m: MatchResult): List<PhoneAction>? {
        val who = name(m.g("who")) ?: return null
        val text = m.g("msg") ?: return null
        val whatsapp = m.g("kind").equals("whatsapp", ignoreCase = true) || m.g("app").equals("whatsapp", ignoreCase = true)
        val app = if (whatsapp) PhoneAction.Message.WHATSAPP else PhoneAction.Message.SMS
        val whenText = m.g("when")
        return when {
            whenText == null -> one(PhoneAction.Message(who, text, app))

            whatsapp -> null

            // scheduled WhatsApp isn't supported; let the AI explain
            else -> scheduled(who, text, m.g("prep"), whenText)
        }
    }

    private fun scheduled(who: String, text: String, prep: String?, whenText: String): List<PhoneAction>? =
        if (prep.equals("in", ignoreCase = true)) {
            SpokenTime.durationSeconds(whenText)?.let {
                one(PhoneAction.ScheduleMessage(who, text, it / SpokenTime.SECONDS_PER_MINUTE, null, null))
            }
        } else {
            SpokenTime.parseTime(whenText, null)?.let { (h, min) -> one(PhoneAction.ScheduleMessage(who, text, null, h, min)) }
        }

    fun alarm(time: String?, part: String?, label: String?): List<PhoneAction>? =
        SpokenTime.parseTime(time ?: return null, part)?.let { (h, m) -> one(PhoneAction.SetAlarm(h, m, label)) }

    fun timer(dur: String?) = dur?.let(SpokenTime::durationSeconds)?.let { one(PhoneAction.SetTimer(it, null)) }

    fun remind(m: MatchResult): List<PhoneAction>? {
        val what = m.g("what") ?: return null
        val whenText = m.g("when") ?: return null
        return if (m.g("prep").equals("in", ignoreCase = true)) {
            SpokenTime.durationSeconds(whenText)?.let {
                one(PhoneAction.Remind(what, maxOf(1, it / SpokenTime.SECONDS_PER_MINUTE), null, null))
            }
        } else {
            SpokenTime.parseTime(whenText, null)?.let { (h, min) -> one(PhoneAction.Remind(what, null, h, min)) }
        }
    }

    fun torch(v: String?): List<PhoneAction>? {
        val on = when {
            v == null -> return null
            Regex("^(?:${CommandRules.OFF_WORDS})$", RegexOption.IGNORE_CASE).matches(v) -> false
            else -> true
        }
        return one(PhoneAction.Flashlight(on))
    }

    fun settings(page: String?): List<PhoneAction>? {
        val p = page?.lowercase()?.replace("-", "") ?: return null
        val key = when (p) {
            "mobile data" -> "data"
            else -> p
        }
        return one(PhoneAction.OpenSettings(key))
    }

    fun openApp(app: String?): List<PhoneAction>? {
        val a = app?.trim() ?: return null
        if (a.split(' ').size > MAX_NAME_WORDS || a.lowercase() in NOT_NAMES) return null
        return one(PhoneAction.OpenApp(a))
    }

    fun appName(raw: String?): String? = when (raw?.lowercase()) {
        null -> null
        "sms", "text" -> "Messages"
        else -> raw.replaceFirstChar { it.uppercase() }
    }

    fun mode(word: String?): List<PhoneAction>? {
        val w = word?.lowercase() ?: return null
        val mode = when {
            w.startsWith("driv") -> com.screentalk.automation.Mode.DRIVING
            w.contains("meeting") -> com.screentalk.automation.Mode.MEETING
            w.contains("sleep") || w.startsWith("so ") || w.startsWith("paduk") -> com.screentalk.automation.Mode.SLEEP
            else -> com.screentalk.automation.Mode.BUSY
        }
        return one(PhoneAction.SetMode(mode))
    }
}
