package com.screentalk.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class SpeechDetectorTest {
    private val rnd = Random(1)
    private fun noise(amp: Int) = ShortArray(320) { rnd.nextInt(-amp, amp + 1).toShort() }
    private fun voice(amp: Int, phase: Int) = ShortArray(320) { i ->
        (amp * sin(2 * PI * 220 * (phase * 320 + i) / 16_000.0)).toInt().toShort()
    }

    @Test
    fun steadyBackgroundNeverTriggers() {
        val d = SpeechDetector()
        repeat(500) { assertFalse(d.feed(noise(400))) }
    }

    @Test
    fun quietEchoDoesNotTrigger() {
        val d = SpeechDetector()
        repeat(50) { d.feed(noise(300)) }
        repeat(100) { assertFalse(d.feed(voice(600, it))) } // weak leftover echo
    }

    @Test
    fun shortClickDoesNotTriggerButSpeechDoes() {
        val d = SpeechDetector()
        repeat(50) { d.feed(noise(300)) }
        var fired = false
        repeat(5) { fired = fired || d.feed(voice(8000, it)) } // 100 ms
        assertFalse(fired)
        repeat(30) { d.feed(noise(300)) }
        repeat(20) { fired = fired || d.feed(voice(6000, it)) } // 400 ms of speech
        assertTrue(fired)
    }
}
