package com.screentalk.conversation

import com.screentalk.data.chat.StoredMessage
import com.screentalk.llm.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTurnsTest {
    private fun user(t: String, image: String? = null) = StoredMessage(true, t, false, false, 0, image)

    private fun jarvis(t: String) = StoredMessage(false, t, false, false, 0)

    private fun error(t: String) = StoredMessage(false, t, false, true, 0)

    @Test
    fun answeredQuestionsBecomeAlternatingTurns() {
        val turns = ChatTurns.from(listOf(user("hi"), jarvis("hello"), user("how?"), jarvis("fine")), { null })
        assertEquals(listOf(Role.USER, Role.ASSISTANT, Role.USER, Role.ASSISTANT), turns.map { it.role })
    }

    @Test
    fun failedAndUnansweredQuestionsAreLeftOut() {
        val turns = ChatTurns.from(listOf(user("a"), error("offline"), user("b"), jarvis("B"), user("pending")), { null })
        assertEquals(listOf("b", "B"), turns.map { it.text })
    }

    @Test
    fun leadingAndBackToBackRepliesAreJoined() {
        val turns = ChatTurns.from(listOf(jarvis("orphan"), user("q"), jarvis("one"), jarvis("two")), { null })
        assertEquals(listOf("q", "one\n\ntwo"), turns.map { it.text })
    }

    @Test
    fun photosAreLoadedAndActionTagsHidden() {
        val turns = ChatTurns.from(
            listOf(user("what is this", image = "p.jpg"), jarvis("""A cat. <action>{"type":"remember","fact":"x"}</action>""")),
            { name -> if (name == "p.jpg") byteArrayOf(1) else null }
        )
        assertEquals(1, turns[0].images.size)
        assertEquals("A cat.", turns[1].text)
    }
}
