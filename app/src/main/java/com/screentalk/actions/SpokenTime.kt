package com.screentalk.actions

/** Spoken times and durations, as the speech recognizer writes them. */
object SpokenTime {
    const val PART_AM = """subah|poddunna|udayam|morning"""
    const val PART_PM = """sham|shaam|raat|dopahar|sayantram|raatri|madhyahnam|evening|night|afternoon"""
    const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3600
    private const val NOON = 12
    private const val LAST_HOUR = 23
    private const val LAST_MINUTE = 59

    /** "7", "7:30", "7.30 pm", "7 30 am", "9 baje" (+ "subah"/"raat"…) → 24-hour (hour, minute). */
    fun parseTime(text: String, dayPart: String?): Pair<Int, Int>? {
        val m = Regex("""(\d{1,2})(?:[:.\s](\d{2}))?\s*(.*)""").matchEntire(text.trim().lowercase()) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (h > LAST_HOUR || min > LAST_MINUTE) return null
        val rest = (m.groupValues[3] + " " + dayPart.orEmpty()).trim()
        val pm = Regex("""\b(?:pm|evening|night|tonight|$PART_PM)\b""").containsMatchIn(rest)
        val am = Regex("""\b(?:am|morning|$PART_AM)\b""").containsMatchIn(rest)
        if (pm && h < NOON) h += NOON
        if (am && h == NOON) h = 0
        return h to min
    }

    /** "10 minutes", "1 hour 30 minutes", "half an hour", "90 sec" → seconds. */
    fun durationSeconds(text: String): Int? {
        val t = text.trim().lowercase()
        when (t) {
            "half an hour" -> return SECONDS_PER_HOUR / 2
            "an hour" -> return SECONDS_PER_HOUR
            "a minute" -> return SECONDS_PER_MINUTE
        }
        var total = 0
        Regex("""(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)""").findAll(t).forEach { m ->
            val n = m.groupValues[1].toInt()
            total += when (m.groupValues[2][0]) {
                'h' -> n * SECONDS_PER_HOUR
                'm' -> n * SECONDS_PER_MINUTE
                else -> n
            }
        }
        return total.takeIf { it > 0 }
    }
}
