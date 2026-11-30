package com.screentalk.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationTurnsTest {
    private val jpeg = byteArrayOf(1, 2, 3)
    private val screen = ScreenSnapshot("Chrome", "Some article text", jpeg, "com.android.chrome")

    @Test
    fun screenshotGoesOnlyWithTheFirstQuestion() {
        val first = conversation(screen, emptyList(), "What is this?", null)
        assertEquals(1, first[0].images.size)
        assertTrue(first[0].text.contains("Some article text"))

        val history = listOf(Turn(Role.USER, "What is this?"), Turn(Role.ASSISTANT, "An article about tea."))
        val followUp = conversation(screen, history, "Summarise it", null)
        assertTrue(followUp[0].images.isEmpty()) // not re-uploaded
        assertTrue(followUp[0].text.contains("Some article text")) // the text is still there
    }
}
