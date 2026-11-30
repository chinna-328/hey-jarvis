package com.screentalk.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartEndpointTest {
    private val user = 3_000L

    @Test
    fun commandsAndSumsFinishQuickly() {
        assertEquals(SmartEndpoint.COMMAND_MS, SmartEndpoint.waitFor("call Mom", user))
        assertEquals(SmartEndpoint.COMMAND_MS, SmartEndpoint.waitFor("torch on", user))
        assertEquals(SmartEndpoint.COMMAND_MS, SmartEndpoint.waitFor("15% of 2400", user))
    }

    @Test
    fun dictatedMessagesAndQuestionsWaitABitLonger() {
        assertEquals(SmartEndpoint.QUESTION_MS, SmartEndpoint.waitFor("text Ravi saying I will be", user))
        assertEquals(SmartEndpoint.QUESTION_MS, SmartEndpoint.waitFor("what is the capital of France", user))
        assertEquals(SmartEndpoint.QUESTION_MS, SmartEndpoint.waitFor("is it going to rain?", user))
    }

    @Test
    fun longTalkUsesTheUsersSetting() {
        assertEquals(user, SmartEndpoint.waitFor("so I was thinking about the trip next month and", user))
        assertEquals(user, SmartEndpoint.waitFor("", user))
        assertEquals(500L, SmartEndpoint.waitFor("what is the capital of France", 500L)) // never longer than the setting
    }
}
