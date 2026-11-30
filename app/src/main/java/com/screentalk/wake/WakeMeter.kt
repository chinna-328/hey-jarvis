package com.screentalk.wake

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Progress of a "Test & tune" session: [heard] tries so far, [threshold] once finished. */
data class TuneProgress(val active: Boolean = false, val heard: Int = 0, val threshold: Float? = null)

/**
 * Live wake-word scores for the Settings meter, and the "Test & tune" session. Scores are written
 * by the wake-word thread; while tuning, detections don't start a conversation.
 */
object WakeMeter {
    private val _score = MutableStateFlow(0f)
    val score: StateFlow<Float> = _score.asStateFlow()

    private val _tune = MutableStateFlow(TuneProgress())
    val tune: StateFlow<TuneProgress> = _tune.asStateFlow()

    @Volatile private var tuner: WakeTuner? = null
    private var min = 0f
    private var max = 1f

    val tuning: Boolean get() = tuner != null

    fun startTune(minThreshold: Float, maxThreshold: Float) {
        min = minThreshold
        max = maxThreshold
        tuner = WakeTuner()
        _tune.value = TuneProgress(active = true)
    }

    fun cancelTune() {
        tuner = null
        _tune.value = TuneProgress()
    }

    /** Called from the wake-word thread for every scored chunk. */
    fun report(score: Float) {
        _score.value = score
        val t = tuner ?: return
        if (!t.update(score)) return
        val result = t.threshold(min, max)
        if (result != null) tuner = null
        _tune.value = TuneProgress(active = result == null, heard = t.heard.size, threshold = result)
    }
}
