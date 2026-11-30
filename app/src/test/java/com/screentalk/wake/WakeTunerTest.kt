package com.screentalk.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeTunerTest {
    private val quiet = FloatArray(WakeTuner.GAP_FRAMES) { 0.01f }

    private fun WakeTuner.say(vararg scores: Float) {
        scores.forEach { update(it) }
        quiet.forEach { update(it) }
    }

    @Test
    fun threeTriesSuggestAThresholdUnderTheWeakest() {
        val t = WakeTuner()
        t.say(0.2f, 0.6f, 0.3f)
        t.say(0.5f)
        assertNull(t.threshold(0.3f, 0.8f))
        t.say(0.4f, 0.9f)
        assertTrue(t.done)
        assertEquals(listOf(0.6f, 0.5f, 0.9f), t.heard)
        assertEquals(0.35f, t.threshold(0.3f, 0.8f)!!, 0.001f)
    }

    @Test
    fun resultStaysInBounds() {
        val t = WakeTuner()
        repeat(3) { t.say(0.2f) }
        assertEquals(0.3f, t.threshold(0.3f, 0.8f)!!, 0.001f)
    }

    @Test
    fun noiseIsNotATry() {
        val t = WakeTuner()
        repeat(100) { assertFalse(t.update(0.05f)) }
        assertTrue(t.heard.isEmpty())
    }
}
