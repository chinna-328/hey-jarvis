package com.screentalk.automation

import com.screentalk.R
import com.screentalk.core.StringResolver

/** The routines everyone starts with (in the phone's language); the user can edit or delete them. */
object DefaultRoutines {
    fun create(strings: StringResolver) = listOf(
        Routine(
            "morning",
            strings.get(R.string.routine_morning),
            listOf("what time is it", "read my calendar", "read my messages", strings.get(R.string.routine_morning_ai))
        ),
        Routine(
            "night",
            strings.get(R.string.routine_night),
            listOf("turn on sleep mode", "turn off the torch", "set an alarm for 7 am")
        )
    )
}
