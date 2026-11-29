package com.screentalk.voice

import com.screentalk.llm.AnswerText

/**
 * Speaks a reply while it is still streaming in: each time a sentence is complete it is cleaned
 * (no links/markdown/action tags) and handed to [speak]. Call [update] with the full text so far,
 * then [finish] with the final text.
 */
class SentenceSpeaker(private val speak: (String) -> Unit) {
    private var done = 0
    var spokeAnything = false
        private set

    fun update(full: String) = emit(full, final = false)

    fun finish(full: String) = emit(full, final = true)

    private fun emit(full: String, final: Boolean) {
        // Never speak an action tag (complete or still arriving).
        val limit = full.indexOf("<action").let { if (it < 0) full.length else it }
        while (done < limit) {
            val end = boundary(full, done, limit) ?: if (final) limit else return
            val sentence = AnswerText.clean(full.substring(done, end))
            done = end
            if (sentence.any { it.isLetterOrDigit() }) {
                speak(sentence)
                spokeAnything = true
            }
        }
    }

    /** Index just past the next sentence end that is followed by whitespace, or null. */
    private fun boundary(s: String, from: Int, limit: Int): Int? {
        var i = from
        while (i < limit) {
            val c = s[i]
            if (c == '\n') return i + 1
            if (c in ".!?।") {
                var j = i + 1
                while (j < limit && s[j] in ".!?)\"'”’") j++
                if (j < limit && s[j].isWhitespace()) return j
            }
            i++
        }
        return null
    }
}
