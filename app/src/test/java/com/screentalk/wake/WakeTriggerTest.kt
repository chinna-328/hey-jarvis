package com.screentalk.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeTriggerTest {
    private fun fires(threshold: Float, vararg scores: Float): Int {
        val t = WakeTrigger(threshold)
        return scores.count { t.update(it) }
    }

    @Test
    fun singlePeakFires() = assertEquals(1, fires(0.5f, 0f, 0.1f, 0.7f, 0.2f, 0f))

    @Test
    fun hoveringJustUnderFiresOnce() = assertEquals(1, fires(0.5f, 0.1f, 0.4f, 0.45f, 0.42f, 0.1f))

    @Test
    fun briefNearMissDoesNotFire() = assertEquals(0, fires(0.5f, 0.1f, 0.4f, 0.45f, 0.1f, 0.4f, 0.05f))

    @Test
    fun lowScoresNeverFire() = assertEquals(0, fires(0.5f, *FloatArray(50) { 0.3f }))

    @Test
    fun resetClearsTheRun() {
        val t = WakeTrigger(0.5f)
        assertFalse(t.update(0.4f))
        assertFalse(t.update(0.4f))
        t.reset()
        assertFalse(t.update(0.4f))
        assertFalse(t.update(0.4f))
        assertTrue(t.update(0.4f))
    }
}
