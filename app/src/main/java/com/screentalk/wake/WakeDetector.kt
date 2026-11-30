package com.screentalk.wake

import android.content.Context
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.data.settings.WakeWord

/** Something that hears the wake word in 16 kHz audio, fed in [WakeWordDetector.CHUNK]-sample chunks. */
interface WakeDetector : AutoCloseable {
    /** True when the wake word was just heard. */
    fun hears(chunk: ShortArray): Boolean

    /** Forget audio from before a pause (e.g. after a conversation). */
    fun reset()

    /** Ignore what's still in the buffer right after a detection. */
    fun suppress()

    /** Score of the last chunk (0..1), or null for detectors without one. */
    val lastScore: Float? get() = null

    companion object {
        /** The detector for the user's chosen wake word. */
        fun create(context: Context, settings: SettingsRepository): WakeDetector {
            val w = settings.wakeWord
            if (w == WakeWord.CUSTOM) {
                val phrase = settings.customPhrase
                require(phrase.isNotBlank()) { "No custom wake phrase set" }
                require(VoskModel.isReady(context)) { "Speech model not downloaded" }
                return VoskPhraseDetector(VoskModel.dir(context), phrase)
            }
            return PresetDetector(WakeWordDetector(context, w.model!!), settings.wakeThreshold)
        }
    }
}

/**
 * A ready-made openWakeWord model: quiet input is boosted ([InputGain]) and scores go through
 * [WakeTrigger], so a normal "Hey Jarvis" fires the first time.
 */
class PresetDetector(
    private val d: WakeWordDetector,
    threshold: Float,
    private val gain: InputGain = InputGain(),
    private val trigger: WakeTrigger = WakeTrigger(threshold)
) : WakeDetector {
    override var lastScore: Float? = 0f
        private set

    override fun hears(chunk: ShortArray): Boolean {
        gain.apply(chunk)
        val score = d.process(chunk)
        lastScore = score
        return trigger.update(score)
    }

    override fun reset() {
        d.reset()
        gain.reset()
        trigger.reset()
    }

    override fun suppress() {
        d.suppress()
        trigger.reset()
    }

    override fun close() = d.close()
}
