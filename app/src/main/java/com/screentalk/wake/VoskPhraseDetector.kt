package com.screentalk.wake

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Custom wake phrase ("hey friday", "computer"…) using offline Vosk speech recognition limited to
 * a grammar of just that phrase. Fires when a finished utterance contains the phrase.
 */
class VoskPhraseDetector(modelDir: File, phrase: String) : WakeDetector {
    private val words = phrase.trim().lowercase()
    private val model = Model(modelDir.absolutePath)
    private val grammar = JSONArray(listOf(words, "[unk]")).toString()
    private val rec = Recognizer(model, WakeWordDetector.SAMPLE_RATE.toFloat(), grammar)
    private var muted = 0

    override fun hears(chunk: ShortArray): Boolean {
        val done = rec.acceptWaveForm(chunk, chunk.size)
        if (!done) return false
        val text = JSONObject(rec.result).optString("text")
        if (muted > 0) {
            muted--
            return false
        }
        return " $text ".contains(" $words ")
    }

    override fun reset() = rec.reset()

    override fun suppress() {
        rec.reset()
        muted = 1
    }

    override fun close() {
        rec.close()
        model.close()
    }
}
