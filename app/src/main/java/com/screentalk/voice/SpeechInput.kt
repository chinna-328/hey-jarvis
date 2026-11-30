package com.screentalk.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.screentalk.R
import com.screentalk.core.StringResolver
import com.screentalk.data.settings.SettingsRepository

/**
 * Listens until the user has been quiet for a while, across Android's own short pauses: recognizer
 * sessions are chained and their text joined by an [Endpointer]. Call on the main thread.
 */
internal class SpeechInput(
    private val context: Context,
    private val settings: SettingsRepository,
    private val strings: StringResolver
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var session: Session? = null

    val isListening get() = session != null

    fun listen(silenceMs: Long, cb: ListenCallbacks, smart: Boolean = false) {
        cancel()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            cb.onError(strings.get(R.string.err_mic_permission))
            return
        }
        val wait: (String) -> Long = if (smart) ({ t -> SmartEndpoint.waitFor(t, silenceMs) }) else ({ silenceMs })
        val s = Session(Endpointer(silenceMs, SystemClock.elapsedRealtime(), waitFor = wait), silenceMs, cb)
        session = s
        if (startSegment(s)) main.post(s.ticker)
    }

    fun finishNow() {
        session?.let { finish(it, error = null) }
    }

    fun cancel() {
        session?.let { main.removeCallbacks(it.ticker) }
        session = null
        destroyRecognizer()
    }

    private inner class Session(val ep: Endpointer, val silenceMs: Long, val cb: ListenCallbacks) {
        val ticker: Runnable = object : Runnable {
            override fun run() {
                if (session !== this@Session) return
                if (ep.shouldFinish(SystemClock.elapsedRealtime())) finish(this@Session, error = null) else main.postDelayed(this, TICK_MS)
            }
        }
    }

    private fun finish(s: Session, error: String?) {
        if (session !== s) return
        main.removeCallbacks(s.ticker)
        session = null
        destroyRecognizer()
        if (error != null) s.cb.onError(error) else s.cb.onDone(s.ep.transcript())
    }

    private fun destroyRecognizer() {
        val r = recognizer ?: return
        recognizer = null
        r.cancel()
        r.destroy()
    }

    /** Start one recognizer session; returns false if no recognizer exists. */
    private fun startSegment(s: Session): Boolean {
        val r = recognizer ?: RecognizerPicker.create(context)?.also { recognizer = it }
        if (r == null) {
            finish(s, strings.get(R.string.err_no_recognizer))
            return false
        }
        r.setRecognitionListener(SegmentListener(s))
        r.startListening(recognizerIntent(s.silenceMs))
        return true
    }

    private fun recognizerIntent(silenceMs: Long) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, settings.localeTag())
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // Ask recognizers that honour it to wait for the same silence before ending.
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
        .apply {
            // Android 13+: one session across pauses, reported through onSegmentResults.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
            }
        }

    /** Start the next recognizer session right away (after the current callback returns). */
    private fun restart(s: Session) {
        main.post { if (session === s) startSegment(s) }
    }

    private inner class SegmentListener(private val s: Session) : RecognitionListener {
        private fun live() = session === s

        private fun now() = SystemClock.elapsedRealtime()

        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onBeginningOfSpeech() {
            if (live()) s.ep.onSpeech(now())
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (live()) s.cb.onLevel(((rmsdB + RMS_OFFSET) / RMS_RANGE).coerceIn(0f, 1f))
        }

        override fun onEndOfSpeech() {
            if (live()) s.cb.onLevel(0f)
        }

        override fun onPartialResults(partial: Bundle?) {
            val text = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!live() || text == null) return
            s.ep.onPartial(text, now())
            s.cb.onTranscript(s.ep.transcript())
        }

        // Segmented sessions (Android 13+ recognizers that support them) report each segment here.
        override fun onSegmentResults(segmentResults: Bundle) {
            if (!live()) return
            s.ep.onFinal(segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(), now())
            s.cb.onTranscript(s.ep.transcript())
        }

        override fun onEndOfSegmentedSession() {
            if (live()) restart(s)
        }

        override fun onResults(results: Bundle?) {
            if (!live()) return
            s.ep.onFinal(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(), now())
            s.cb.onTranscript(s.ep.transcript())
            restart(s)
        }

        override fun onError(error: Int) {
            if (live()) handleError(s, error)
        }
    }

    private fun handleError(s: Session, error: Int) {
        when (error) {
            // Android's own short-pause cut-off: keep listening until our silence window ends.
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(s)

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                destroyRecognizer()
                main.postDelayed({ if (session === s) startSegment(s) }, RETRY_MS)
            }

            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> finish(s, strings.get(R.string.err_mic_permission))

            else -> when {
                s.ep.heardSpeech -> finish(s, null)

                // send what we have
                error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    finish(s, strings.get(R.string.err_speech_network))

                else -> finish(s, strings.get(R.string.err_speech_generic, error))
            }
        }
    }

    private companion object {
        const val TICK_MS = 100L
        const val RETRY_MS = 250L
        const val RMS_OFFSET = 2f
        const val RMS_RANGE = 12f
    }
}
