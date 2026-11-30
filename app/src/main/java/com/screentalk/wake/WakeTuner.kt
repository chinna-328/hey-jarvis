package com.screentalk.wake

/**
 * "Say Hey Jarvis 3 times": groups wake-word scores into tries (a run of scores above [minPeak],
 * ended by [gapFrames] quiet frames) and suggests a threshold a little under the weakest try.
 */
class WakeTuner(
    private val tries: Int = TRIES,
    private val minPeak: Float = MIN_PEAK,
    private val gapFrames: Int = GAP_FRAMES
) {
    private val peaks = mutableListOf<Float>()
    private var current = 0f
    private var quiet = 0

    /** Peak score of each finished try. */
    val heard: List<Float> get() = peaks

    val done: Boolean get() = peaks.size >= tries

    /** Feed one score; returns true when a try just finished. */
    fun update(score: Float): Boolean {
        when {
            done -> Unit

            score >= minPeak -> {
                current = maxOf(current, score)
                quiet = 0
            }

            current > 0f && ++quiet >= gapFrames -> {
                peaks += current
                current = 0f
                quiet = 0
                return true
            }
        }
        return false
    }

    /** The suggested threshold, or null until all tries are heard. */
    fun threshold(min: Float, max: Float): Float? =
        if (!done) null else (peaks.min() * MARGIN).coerceIn(min, max)

    companion object {
        const val TRIES = 3
        const val MIN_PEAK = 0.15f
        const val GAP_FRAMES = 6 // about half a second
        const val MARGIN = 0.7f
    }
}
