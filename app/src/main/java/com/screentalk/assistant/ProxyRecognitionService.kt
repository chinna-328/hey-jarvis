package com.screentalk.assistant

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.screentalk.voice.RecognizerPicker

/**
 * Android requires an assistant app to declare a speech recognizer, and makes it the phone's
 * default when the app is chosen as assistant. So that voice typing keeps working everywhere,
 * this just forwards to the phone's real recognizer (e.g. Google's).
 */
class ProxyRecognitionService : RecognitionService() {
    private var inner: SpeechRecognizer? = null

    override fun onStartListening(intent: Intent, callback: Callback) {
        release()
        val r = RecognizerPicker.create(this)
        if (r == null) {
            callback.error(SpeechRecognizer.ERROR_CLIENT)
            return
        }
        inner = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = callback.readyForSpeech(params ?: Bundle())
            override fun onBeginningOfSpeech() = callback.beginningOfSpeech()
            override fun onRmsChanged(rmsdB: Float) = callback.rmsChanged(rmsdB)
            override fun onBufferReceived(buffer: ByteArray?) {
                buffer?.let { callback.bufferReceived(it) }
            }
            override fun onEndOfSpeech() = callback.endOfSpeech()
            override fun onError(error: Int) {
                callback.error(error)
                releaseLater(r)
            }
            override fun onResults(results: Bundle?) {
                callback.results(results ?: Bundle())
                releaseLater(r)
            }
            override fun onPartialResults(partialResults: Bundle?) = callback.partialResults(partialResults ?: Bundle())
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        r.startListening(intent)
    }

    override fun onStopListening(callback: Callback) {
        inner?.stopListening()
    }

    override fun onCancel(callback: Callback) = release()

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private val main = Handler(Looper.getMainLooper())

    /** Destroy [r] after its callback returns, unless a newer session replaced it. */
    private fun releaseLater(r: SpeechRecognizer) {
        main.post { if (inner === r) release() }
    }

    private fun release() {
        inner?.let {
            it.cancel()
            it.destroy()
        }
        inner = null
    }
}
