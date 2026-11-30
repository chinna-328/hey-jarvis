package com.screentalk.actions

import java.util.Calendar

/** An answer worked out exactly on the phone, without any AI. */
sealed interface OfflineAnswer {
    /** "15% of 2400" = 360; [expression] is the cleaned-up question. */
    data class Number(val expression: String, val value: String) : OfflineAnswer

    /** 5 km = 3.1069 miles. */
    data class Conversion(val amount: String, val from: String, val result: String, val to: String) : OfflineAnswer

    /** 15 August 2027 is a Sunday. */
    data class Weekday(val date: Calendar) : OfflineAnswer

    /** 25 days until 25 December. */
    data class DaysUntil(val days: Int, val date: Calendar) : OfflineAnswer
}

/**
 * Questions the phone answers exactly and instantly: arithmetic and percentages
 * ([NumberAnswers]), unit conversions ([UnitAnswers]) and calendar dates ([DateAnswers]).
 * Anything it doesn't fully understand returns null and goes to the AI, so it never guesses.
 */
object OfflineAnswers {
    private val PREFIX = Regex(
        """^(?:(?:hey\s+)?jarvis,?\s+)?(?:what(?:'s| is)|whats|how much is|calculate|compute|solve|tell me)\s+""",
        RegexOption.IGNORE_CASE
    )

    fun answer(said: String, today: Calendar = Calendar.getInstance()): OfflineAnswer? {
        val full = said.trim().trimEnd('?', '.', '!').trim()
        val t = full.replace(PREFIX, "").trim()
        if (t.isEmpty()) return null
        return NumberAnswers.special(t) ?: UnitAnswers.convert(t) ?: DateAnswers.answer(full, today) ?: NumberAnswers.arithmetic(t)
    }
}
