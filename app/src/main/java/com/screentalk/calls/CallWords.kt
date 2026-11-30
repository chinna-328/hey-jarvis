package com.screentalk.calls

/** What the user said when Jarvis announced a call. */
enum class CallAnswer { ANSWER, REJECT, BUSY }

/** Understands "answer" / "reject" / "I'm busy" in English, Hindi and Telugu (romanized). */
object CallWords {
    private val BUSY =
        Regex("""\b(busy|text (?:them|him|her)|later|baad mein|baadme|tarvata|taruvatha|meeting)\b""", RegexOption.IGNORE_CASE)
    private val REJECT =
        Regex("""\b(reject|decline|cut|kaato|kato|kaat do|no|nahi|nahin|vaddu|ignore|don't|dont|silence)\b""", RegexOption.IGNORE_CASE)
    private val ANSWER =
        Regex(
            """\b(answer|pick(?: it)? up|accept|receive|take it|uthao|utha lo|ettu|lift|yes|haan|ha|avunu|ok|okay)\b""",
            RegexOption.IGNORE_CASE
        )

    fun parse(heard: String): CallAnswer? = when {
        BUSY.containsMatchIn(heard) -> CallAnswer.BUSY
        REJECT.containsMatchIn(heard) -> CallAnswer.REJECT
        ANSWER.containsMatchIn(heard) -> CallAnswer.ANSWER
        else -> null
    }
}
