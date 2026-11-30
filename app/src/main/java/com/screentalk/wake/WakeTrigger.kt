package com.screentalk.wake

/**
 * Decides when wake-word scores count as a detection: a single frame at [threshold], or a short
 * run of [nearFrames] frames in a row at [nearRatio] × threshold. The second rule catches a real
 * "Hey Jarvis" whose score hovers just under the line, which otherwise needed saying twice.
 */
class WakeTrigger(
    private val threshold: Float,
    private val nearRatio: Float = NEAR_RATIO,
    private val nearFrames: Int = NEAR_FRAMES
) {
    private var run = 0

    fun update(score: Float): Boolean {
        if (score >= threshold) return fire()
        run = if (score >= threshold * nearRatio) run + 1 else 0
        return run >= nearFrames && fire()
    }

    fun reset() {
        run = 0
    }

    private fun fire(): Boolean {
        run = 0
        return true
    }

    companion object {
        const val NEAR_RATIO = 0.75f
        const val NEAR_FRAMES = 3
    }
}
