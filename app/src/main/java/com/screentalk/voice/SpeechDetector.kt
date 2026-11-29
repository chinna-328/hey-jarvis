package com.screentalk.voice

import kotlin.math.sqrt

/**
 * Simple voice-activity detector used to let the user interrupt Jarvis: fires after
 * [minSpeechMs] of audio clearly louder than the adaptive background level.
 * Feed it consecutive 16 kHz frames of [frameMs] milliseconds.
 */
class SpeechDetector(
    private val frameMs: Int = 20,
    private val minSpeechMs: Int = 300,
    private val ratio: Float = 3.5f,
    private val minRms: Float = 700f
) {
    private var floor = -1f
    private var speechMs = 0

    fun reset() {
        floor = -1f
        speechMs = 0
    }

    /** True once enough speech has been heard. */
    fun feed(frame: ShortArray, size: Int = frame.size): Boolean {
        var sum = 0.0
        for (i in 0 until size) {
            val v = frame[i].toDouble()
            sum += v * v
        }
        val rms = sqrt(sum / size.coerceAtLeast(1)).toFloat()
        if (floor < 0) floor = rms
        val loud = rms > maxOf(minRms, floor * ratio)
        if (loud) {
            speechMs += frameMs
        } else {
            speechMs = (speechMs - frameMs).coerceAtLeast(0)
            floor = floor * (1 - FLOOR_ADAPT) + rms * FLOOR_ADAPT // only adapt to background, not to speech
        }
        return speechMs >= minSpeechMs
    }

    private companion object {
        /** How quickly the noise floor follows the background (per quiet frame). */
        const val FLOOR_ADAPT = 0.05f
    }
}
