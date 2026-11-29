package com.screentalk.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointerTest {
    private val silence = 3_000L

    @Test
    fun shortPausesKeepListeningAndThreeSecondsSends() {
        val e = Endpointer(silence, 0)
        e.onSpeech(500)
        e.onPartial("what is", 900)
        e.onFinal("what is", 1_500)          // recognizer session ended after a short pause
        assertFalse(e.shouldFinish(1_500 + 2_000))
        e.onPartial("the weather", 4_000)     // user continues after 2.5 s
        e.onFinal("the weather in Delhi", 5_000)
        assertFalse(e.shouldFinish(5_000 + 2_999))
        assertTrue(e.shouldFinish(5_000 + 3_000))
        assertEquals("what is the weather in Delhi", e.transcript())
    }

    @Test
    fun joinsSessionsInOrderAndIncludesLivePartial() {
        val e = Endpointer(silence, 0)
        e.onFinal("open the", 1_000)
        e.onFinal("settings page", 3_000)
        e.onPartial("please", 3_500)
        assertEquals("open the settings page please", e.transcript())
    }

    @Test
    fun givesFiveSecondsToStartTalking() {
        val e = Endpointer(silence, 10_000)
        e.onFinal(null, 12_000)
        e.onFinal("  ", 13_000)
        assertFalse(e.shouldFinish(13_500))   // 3.5 s of nothing: still waiting for you to start
        assertFalse(e.shouldFinish(14_999))
        assertTrue(e.shouldFinish(15_000))
        assertFalse(e.heardSpeech)
        assertEquals("", e.transcript())
    }

    @Test
    fun onceSpeakingTheShorterSilenceApplies() {
        val e = Endpointer(silence, 0)
        e.onPartial("hi", 4_000)              // starts talking late, inside the 5 s grace
        assertFalse(e.shouldFinish(6_999))
        assertTrue(e.shouldFinish(7_000))
    }

    @Test
    fun repeatedIdenticalPartialDoesNotExtendSilence() {
        val e = Endpointer(silence, 0)
        e.onPartial("hello", 1_000)
        e.onPartial("hello", 3_500)  // same text re-sent; not new speech
        assertTrue(e.shouldFinish(4_000))
    }
}
