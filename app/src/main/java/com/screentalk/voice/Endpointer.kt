package com.screentalk.voice

/**
 * Decides when the user has finished talking. Before any speech, it waits up to [startTimeoutMs]
 * for them to begin; after that, it ends once there's been [silenceMs] with no new speech.
 * Joins the text of several recognizer sessions into one transcript. Pure logic; times are passed in.
 */
class Endpointer(
    private val silenceMs: Long,
    startedAt: Long,
    private val startTimeoutMs: Long = maxOf(silenceMs, MIN_START_TIMEOUT_MS),
    /** How long to wait for the transcript so far (see [SmartEndpoint]); the fixed [silenceMs] by default. */
    private val waitFor: (String) -> Long = { silenceMs }
) {
    private var waitCacheText: String? = null
    private var waitCacheMs = silenceMs
    private val finals = mutableListOf<String>()
    private var partial = ""

    /** Time of the last sign of speech (or the start, if nothing has been said yet). */
    var lastSpeechAt = startedAt
        private set

    val heardSpeech get() = finals.isNotEmpty() || partial.isNotBlank()

    /** The recognizer detected the start of speech. */
    fun onSpeech(now: Long) {
        lastSpeechAt = now
    }

    /** A live, not-yet-final result for the current session. */
    fun onPartial(text: String, now: Long) {
        val t = text.trim()
        if (t.isNotEmpty() && t != partial) {
            partial = t
            lastSpeechAt = now
        }
    }

    /** A session (or segment) finished with [text]. */
    fun onFinal(text: String?, now: Long) {
        val t = text?.trim().orEmpty()
        if (t.isNotEmpty()) {
            finals += t
            lastSpeechAt = maxOf(lastSpeechAt, now)
        }
        partial = ""
    }

    /** Everything said so far, including the live partial. */
    fun transcript(): String =
        (finals + listOfNotNull(partial.takeIf { it.isNotBlank() })).joinToString(" ")

    fun shouldFinish(now: Long): Boolean = now - lastSpeechAt >= if (heardSpeech) currentWait() else startTimeoutMs

    /** [waitFor] for the current transcript, recomputed only when the words change. */
    private fun currentWait(): Long {
        val t = transcript()
        if (t != waitCacheText) {
            waitCacheText = t
            waitCacheMs = waitFor(t)
        }
        return waitCacheMs
    }

    private companion object {
        /** However short the silence window, give the user this long to start talking. */
        const val MIN_START_TIMEOUT_MS = 5_000L
    }
}
