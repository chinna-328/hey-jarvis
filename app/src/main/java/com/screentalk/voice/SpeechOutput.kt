package com.screentalk.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.screentalk.data.settings.SettingsRepository
import java.util.Locale

/**
 * Text-to-speech with a queue of sentences ("speech runs"), using the user's language, voice,
 * speed and pitch. Call on the main thread.
 */
internal class SpeechOutput(context: Context, private val settings: SettingsRepository) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private val waiting = mutableListOf<() -> Unit>()
    private var utteranceId = 0

    private var runDone: (() -> Unit)? = null
    private var queued = 0
    private var streamOpen = false

    /** Called when a speech run finishes or is stopped (to stop the interrupt listener). */
    var onRunEnded: () -> Unit = {}

    init {
        tts = TextToSpeech(context) { status ->
            main.post {
                ready = status == TextToSpeech.SUCCESS
                if (ready) tts?.setOnUtteranceProgressListener(progress)
                val pending = waiting.toList()
                waiting.clear()
                pending.forEach { it() }
            }
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(id: String?) = Unit

        override fun onDone(id: String?) = utteranceFinished()

        @Deprecated("Deprecated in Java")
        override fun onError(id: String?) = utteranceFinished()

        override fun onError(id: String?, errorCode: Int) = utteranceFinished()
    }

    private fun utteranceFinished() {
        main.post {
            if (queued > 0) queued--
            maybeFinishRun()
        }
    }

    private fun maybeFinishRun() {
        if (queued == 0 && !streamOpen) {
            val cb = runDone
            runDone = null
            onRunEnded()
            cb?.invoke()
        }
    }

    private fun whenReady(block: () -> Unit) = if (ready || tts == null) block() else waiting += block

    fun begin(onDone: () -> Unit) {
        stop()
        runDone = onDone
        streamOpen = true
    }

    fun queue(sentence: String) = whenReady {
        val engine = tts
        if (engine == null || !ready) return@whenReady
        if (queued == 0) applyVoice(engine)
        queued++
        engine.speak(sentence.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_ADD, null, "st-${utteranceId++}")
    }

    fun end() = whenReady {
        streamOpen = false
        maybeFinishRun()
    }

    fun stop() {
        waiting.clear()
        runDone = null
        queued = 0
        streamOpen = false
        onRunEnded()
        tts?.stop()
    }

    /** Voices available for [tag] (e.g. "hi-IN"), offline ones first. */
    fun voicesFor(tag: String): List<Voice> {
        val want = Locale.forLanguageTag(tag)
        return tts?.voices.orEmpty()
            .filter { it.locale.language == want.language && (want.country.isEmpty() || it.locale.country == want.country) }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }

    private fun applyVoice(engine: TextToSpeech) {
        engine.language = Locale.forLanguageTag(settings.localeTag())
        settings.ttsVoice?.let { name -> engine.voices?.firstOrNull { it.name == name }?.let { engine.voice = it } }
        engine.setSpeechRate(settings.speechRate)
        engine.setPitch(settings.speechPitch)
    }
}
