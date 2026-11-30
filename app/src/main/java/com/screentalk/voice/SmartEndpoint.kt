package com.screentalk.voice

import com.screentalk.actions.CommandRules
import com.screentalk.actions.OfflineAnswers
import com.screentalk.actions.PhoneAction

/**
 * How long to wait after the user stops talking, from what they said so far: a short command
 * ("call Mom", "torch on") or a sum runs after [COMMAND_MS], a short question after [QUESTION_MS],
 * and anything else waits the user's own silence setting, so long, thoughtful requests aren't cut off.
 */
object SmartEndpoint {
    const val COMMAND_MS = 700L
    const val QUESTION_MS = 1_500L
    private const val MAX_QUESTION_WORDS = 15
    private val QUESTION_START = Regex(
        """^(what|what's|whats|how|who|whom|whose|when|where|why|which|is|are|was|were|do|does|did|can|could|will|would|should|""" +
            """tell me|define|explain|kya|kaun|kab|kahan|kaise|kyun|enti|evaru|eppudu|ekkada|ela|enduku)\b""",
        RegexOption.IGNORE_CASE
    )

    fun waitFor(transcript: String, userMs: Long): Long {
        val t = transcript.trim()
        if (t.isEmpty()) return userMs
        val words = t.split(Regex("""\s+""")).size
        val command = CommandRules.match(t)
        val wait = when {
            // Dictated message text may go on after a pause: give it the question time, not the command time.
            command != null && command.none { it is PhoneAction.Message || it is PhoneAction.Reply || it is PhoneAction.ScheduleMessage } ->
                COMMAND_MS

            command != null -> QUESTION_MS

            OfflineAnswers.answer(t) != null -> COMMAND_MS

            words <= MAX_QUESTION_WORDS && (t.endsWith("?") || QUESTION_START.containsMatchIn(t)) -> QUESTION_MS

            else -> userMs
        }
        return minOf(wait, userMs)
    }
}
