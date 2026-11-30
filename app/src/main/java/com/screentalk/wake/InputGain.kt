package com.screentalk.wake

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Brings quiet speech up to a level the wake-word model scores well, in place. Many phones give
 * the voice-recognition mic no automatic gain, so a normal-volume "Hey Jarvis" from across the
 * room can score just under the threshold. Silence and low noise (below [floor]) are left alone,
 * and the boost is capped at [maxGain] so background noise isn't blown up.
 */
class InputGain(
    private val target: Float = TARGET_RMS,
    private val maxGain: Float = MAX_GAIN,
    private val floor: Float = NOISE_FLOOR_RMS
) {
    private var level = 0f

    /** The gain applied to the last chunk (1 = unchanged). */
    var lastGain = 1f
        private set

    fun apply(chunk: ShortArray) {
        val rms = rms(chunk)
        // Peak-hold with a slow decay, so the gain stays steady across one utterance.
        level = if (rms > level) rms else level * DECAY
        lastGain = if (level < floor) 1f else (target / level).coerceIn(1f, maxGain)
        if (lastGain <= 1f + EPSILON) return
        for (i in chunk.indices) {
            chunk[i] = (chunk[i] * lastGain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    fun reset() {
        level = 0f
        lastGain = 1f
    }

    companion object {
        const val TARGET_RMS = 2_500f
        const val MAX_GAIN = 3f
        const val NOISE_FLOOR_RMS = 250f
        private const val DECAY = 0.985f // per 80 ms chunk: about 2 s to halve
        private const val EPSILON = 0.01f

        fun rms(chunk: ShortArray): Float {
            if (chunk.isEmpty()) return 0f
            var sum = 0.0
            for (s in chunk) sum += s.toDouble() * s
            return sqrt(sum / chunk.size).toFloat()
        }
    }
}
