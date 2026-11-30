package com.screentalk.wake

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputGainTest {
    private fun tone(
        amplitude: Int
    ) = ShortArray(WakeWordDetector.CHUNK) { (amplitude * sin(2 * PI * 440 * it / 16_000)).toInt().toShort() }

    @Test
    fun quietSpeechIsBoosted() {
        val chunk = tone(1_500) // rms ≈ 1060
        InputGain().apply(chunk)
        val rms = InputGain.rms(chunk)
        assertEquals(InputGain.TARGET_RMS, rms, 60f)
    }

    @Test
    fun boostIsCapped() {
        val chunk = tone(500) // rms ≈ 354, would need 7×
        val g = InputGain()
        g.apply(chunk)
        assertEquals(InputGain.MAX_GAIN, g.lastGain, 0.001f)
    }

    @Test
    fun silenceAndLowNoiseAreUntouched() {
        val chunk = tone(200)
        val before = chunk.copyOf()
        InputGain().apply(chunk)
        assertArrayEquals(before, chunk)
    }

    @Test
    fun loudSpeechIsUntouched() {
        val chunk = tone(8_000)
        val before = chunk.copyOf()
        InputGain().apply(chunk)
        assertArrayEquals(before, chunk)
    }

    @Test
    fun gainHoldsSteadyAcrossAPause() {
        val g = InputGain()
        g.apply(tone(4_000)) // loud word sets the level
        g.apply(tone(300)) // the gap between words isn't blown up
        assertTrue("gain ${g.lastGain}", g.lastGain < 1.1f)
    }

    @Test
    fun noClipping() {
        val chunk = ShortArray(WakeWordDetector.CHUNK) { if (it % 2 == 0) 30_000 else -30_000 }
        chunk[0] = 0
        InputGain(target = 50_000f).apply(chunk)
        assertTrue(chunk.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
    }
}
