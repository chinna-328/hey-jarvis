package com.screentalk.automation

/** Who gets an automatic "I'm busy" reply. */
enum class Audience { EVERYONE, UNKNOWN_ONLY, EXCEPT_STARRED }

/** Someone calling or messaging: [id] is their number or conversation; [known]: in contacts. */
data class Contact(val id: String, val known: Boolean = false, val starred: Boolean = false)

enum class CallDecision { RING, REJECT_AND_TEXT, REJECT }

/**
 * Decides what happens to calls and messages while a mode (Busy, Driving…) is on. Pure logic with
 * in-memory history; one instance per process.
 * - Calls: rejected with a text, except a second call from the same person within [urgentWindowMs]
 *   rings through ("if it's urgent, call twice").
 * - Messages: 1:1 chats get one reply per person per [replyEveryMs]; groups never.
 */
class BusyPolicy(
    private val urgentWindowMs: Long = URGENT_WINDOW_MS,
    private val replyEveryMs: Long = REPLY_EVERY_MS
) {
    private val lastCall = mutableMapOf<String, Long>()
    private val lastReply = mutableMapOf<String, Long>()

    @Synchronized
    fun decideCall(caller: Contact, mode: Mode, audience: Audience, nowMs: Long): CallDecision {
        if (mode == Mode.OFF || !applies(caller, audience)) return CallDecision.RING
        val previous = lastCall.put(caller.id, nowMs)
        if (previous != null && nowMs - previous <= urgentWindowMs) return CallDecision.RING // called again: urgent
        return if (mayReply(caller.id, nowMs)) CallDecision.REJECT_AND_TEXT else CallDecision.REJECT
    }

    @Synchronized
    fun shouldReplyToMessage(sender: Contact, isGroup: Boolean, mode: Mode, audience: Audience, nowMs: Long): Boolean =
        mode != Mode.OFF && !isGroup && applies(sender, audience) && mayReply(sender.id, nowMs)

    private fun applies(c: Contact, audience: Audience) = when (audience) {
        Audience.EVERYONE -> true
        Audience.UNKNOWN_ONLY -> !c.known
        Audience.EXCEPT_STARRED -> !c.starred
    }

    private fun mayReply(id: String, nowMs: Long): Boolean {
        val last = lastReply[id]
        if (last != null && nowMs - last < replyEveryMs) return false
        lastReply[id] = nowMs
        return true
    }

    companion object {
        const val URGENT_WINDOW_MS = 3 * 60_000L
        const val REPLY_EVERY_MS = 30 * 60_000L
        private val URGENT = Regex(
            """\b(urgent|emergency|asap|important|call me now|jaldi|zaroori|zaruri|turant|tvaraga|twaraga|avasaram|arjent)\b""",
            RegexOption.IGNORE_CASE
        )

        /** A message that should get through even in Do Not Disturb. */
        fun isUrgent(text: String) = URGENT.containsMatchIn(text)

        /** The reply with "{mode}" filled in, e.g. "I'm driving right now…". */
        fun fill(template: String, modeWords: String) = template.replace("{mode}", modeWords)
    }
}
