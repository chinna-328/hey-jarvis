package com.screentalk.conversation

import com.screentalk.data.chat.StoredMessage
import com.screentalk.llm.AnswerText
import com.screentalk.llm.Role
import com.screentalk.llm.Turn

/** Rebuilds the AI's view of a chat from its saved messages. */
internal object ChatTurns {
    /**
     * Turns for [messages]: errors are left out, and so is a question that never got an answer
     * (it failed, or it's still being answered). Back-to-back turns of the same side are joined so
     * the history always alternates and starts with the user. [image] loads a saved photo.
     */
    fun from(messages: List<StoredMessage>, image: (String) -> ByteArray?): List<Turn> {
        val out = mutableListOf<Turn>()
        messages.forEachIndexed { i, m ->
            if (m.isError) return@forEachIndexed
            if (m.fromUser) {
                val next = messages.getOrNull(i + 1)
                if (next == null || next.fromUser || next.isError) return@forEachIndexed
            }
            val role = if (m.fromUser) Role.USER else Role.ASSISTANT
            if (out.isEmpty() && role == Role.ASSISTANT) return@forEachIndexed
            val text = if (m.fromUser) m.text else AnswerText.clean(m.text).ifBlank { m.text }
            val images = listOfNotNull(m.image?.let(image))
            val last = out.lastOrNull()
            if (last != null && last.role == role) {
                out[out.lastIndex] = Turn(role, last.text + "\n\n" + text, last.images + images)
            } else {
                out += Turn(role, text, images)
            }
        }
        return out
    }
}
