package com.screentalk.actions

import com.screentalk.R
import com.screentalk.core.StringResolver
import java.text.SimpleDateFormat
import java.util.Locale

/** How an [OfflineAnswer] is said: "15% of 2400 is 360." */
object OfflineAnswerText {
    fun format(a: OfflineAnswer, strings: StringResolver, locale: Locale = Locale.getDefault()): String = when (a) {
        is OfflineAnswer.Number -> strings.get(R.string.offline_number, a.expression, a.value)

        is OfflineAnswer.Conversion -> strings.get(R.string.offline_conversion, a.amount, a.from, a.result, a.to)

        is OfflineAnswer.Weekday -> strings.get(
            R.string.offline_weekday,
            SimpleDateFormat("d MMMM yyyy", locale).format(a.date.time),
            SimpleDateFormat("EEEE", locale).format(a.date.time)
        )

        is OfflineAnswer.DaysUntil -> strings.plural(
            R.plurals.offline_days_until,
            a.days,
            a.days,
            SimpleDateFormat("d MMMM", locale).format(a.date.time)
        )
    }
}
