package com.screentalk.actions

import java.util.Calendar
import java.util.Locale

/** "What day is 15 August?", "how many days until 25 December?" */
internal object DateAnswers {
    private const val MIN_MONTH_ABBREV = 3
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val MONTHS = listOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"
    )
    private val RELATIVE = mapOf("today" to 0, "tomorrow" to 1, "day after tomorrow" to 2)
    private val WEEKDAY = Regex(
        """^(?:what\s+)?day\s+(?:is|was|will be|falls on)\s+(?:it\s+on\s+|on\s+)?(.+?)(?:\s+(?:fall on|be))?$""",
        RegexOption.IGNORE_CASE
    )
    private val DAYS_UNTIL = Regex("""^(?:how many\s+)?days\s+(?:until|till|to|left (?:until|for|till))\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val DAY_MONTH = Regex("""^(\d{1,2})\s+([a-z]+)(?:\s+(\d{4}))?$""")
    private val MONTH_DAY = Regex("""^([a-z]+)\s+(\d{1,2})(?:\s+(\d{4}))?$""")

    fun answer(t: String, today: Calendar): OfflineAnswer? {
        DAYS_UNTIL.matchEntire(t)?.let { m ->
            return parse(m.groupValues[1], today)?.let { d -> OfflineAnswer.DaysUntil(daysBetween(today, d), d) }
        }
        return WEEKDAY.matchEntire(t)?.let { m -> parse(m.groupValues[1], today)?.let(OfflineAnswer::Weekday) }
    }

    /** "15 August", "August 15", "15 Aug 2027", "tomorrow"; without a year, the next such date. */
    fun parse(raw: String, today: Calendar): Calendar? {
        val s = raw.trim().lowercase(Locale.ROOT).replace(Regex("""(\d)(st|nd|rd|th)\b"""), "$1").replace(",", "")
        val base = startOfDay(today)
        RELATIVE[s]?.let { days -> return base.apply { add(Calendar.DAY_OF_YEAR, days) } }
        val (day, monthName, year) = dayMonthYear(s) ?: return null
        val month = MONTHS.indexOfFirst { it == monthName || (monthName.length >= MIN_MONTH_ABBREV && it.startsWith(monthName)) }
        return if (month < 0) null else build(base, day, month, year)
    }

    private fun dayMonthYear(s: String): Triple<Int, String, Int?>? {
        DAY_MONTH.matchEntire(s)?.destructured?.let { (d, m, y) -> return Triple(d.toInt(), m, y.toIntOrNull()) }
        return MONTH_DAY.matchEntire(s)?.destructured?.let { (m, d, y) -> Triple(d.toInt(), m, y.toIntOrNull()) }
    }

    /** The date, or null if it doesn't exist (31 February). Without a year: this year, or next if already past. */
    private fun build(base: Calendar, day: Int, month: Int, year: Int?): Calendar? {
        val c = (base.clone() as Calendar).apply {
            isLenient = false
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            if (year != null) set(Calendar.YEAR, year)
        }
        return try {
            c.timeInMillis // validates
            if (year == null && c.before(base)) c.add(Calendar.YEAR, 1)
            c
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun startOfDay(c: Calendar) = (c.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun daysBetween(today: Calendar, d: Calendar) = Math.round(
        (d.timeInMillis - startOfDay(today).timeInMillis).toDouble() / DAY_MS
    ).toInt()
}
