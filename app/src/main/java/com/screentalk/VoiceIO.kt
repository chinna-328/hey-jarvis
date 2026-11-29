package com.screentalk

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.screentalk.voice.BargeIn
import com.screentalk.voice.Endpointer
import java.util.Locale

/** Finds a real speech recognizer that isn't Jarvis's own proxy. */
object RecognizerPicker {
    private val PREFERRED = listOf(
        "com.google.android.googlequicksearchbox",
        "com.google.android.tts",
        "com.google.android.as",
    )

    fun pick(context: Context): ComponentName? {
        val services = context.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), PackageManager.ResolveInfoFlags.of(0))
            .map { it.serviceInfo }
            .filter { it.packageName != context.packageName }
        val best = services.minByOrNull { PREFERRED.indexOf(it.packageName).let { i -> if (i < 0) 99 else i } }
        return best?.let { ComponentName(it.packageName, it.name) }
    }

    fun create(context: Context): SpeechRecognizer? {
        pick(context)?.let { return SpeechRecognizer.createSpeechRecognizer(context, it) }
        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        }
        return null
    }
}

/** What a listening session reports back (all on the main thread). */
class ListenCallbacks(
    /** Mic loudness, 0..1. */
    val onLevel: (Float) -> Unit = {},
    /** Everything heard so far (live). */
    val onTranscript: (String) -> Unit = {},
    /** Final text when the user stopped talking; empty if nothing was said. */
    val onDone: (String) -> Unit,
    /** A real failure (permission, no recognizer, network). */
    val onError: (String) -> Unit,
)

/** Speech-to-text and text-to-speech. Call everything on the main thread. */
class VoiceIO(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val settings = SettingsStore(context)
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pending: (() -> Unit)? = null
    private var utteranceId = 0

    // One "speech run": either a single speak() or a stream of queued sentences.
    private var runDone: (() -> Unit)? = null
    private var queued = 0
    private var streamOpen = false

    private var recognizer: SpeechRecognizer? = null
    private var session: Session? = null
    private var bargeIn: BargeIn? = null

    val isListening get() = session != null

    init {
        tts = TextToSpeech(context) { status ->
            main.post {
                ttsReady = status == TextToSpeech.SUCCESS
                val p = pending
                pending = null
                if (ttsReady) tts?.setOnUtteranceProgressListener(progress)
                p?.invoke()
            }
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(id: String?) {}
        override fun onDone(id: String?) = utteranceFinished()
        @Deprecated("Deprecated in Java")
        override fun onError(id: String?) = utteranceFinished()
        override fun onError(id: String?, errorCode: Int) = utteranceFinished()
        override fun onStop(id: String?, interrupted: Boolean) {}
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
            stopBargeIn()
            cb?.invoke()
        }
    }

    /** Apply the chosen language, voice, speed and pitch. */
    private fun applyVoice(engine: TextToSpeech) {
        val locale = Locale.forLanguageTag(settings.localeTag())
        runCatching { engine.language = locale }
        settings.ttsVoice?.let { name -> engine.voices?.firstOrNull { it.name == name }?.let { v -> runCatching { engine.voice = v } } }
        engine.setSpeechRate(settings.speechRate)
        engine.setPitch(settings.speechPitch)
    }

    /** Voices available for [tag] (e.g. "hi-IN"), offline ones first. */
    fun voicesFor(tag: String): List<android.speech.tts.Voice> {
        val want = Locale.forLanguageTag(tag)
        return tts?.voices.orEmpty()
            .filter { it.locale.language == want.language && (want.country.isEmpty() || it.locale.country == want.country) }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
    }

    /** Speak [text] in one go. [onDone] runs when it finishes (not if interrupted). */
    fun speak(text: String, onDone: () -> Unit) {
        beginSpeech(onDone)
        speakQueued(text)
        endSpeech()
    }

    /** Start a run of queued sentences; [onDone] runs after [endSpeech] once all are spoken. */
    fun beginSpeech(onDone: () -> Unit, onInterrupt: (() -> Unit)? = null) {
        stopSpeaking()
        runDone = onDone
        queued = 0
        streamOpen = true
        if (onInterrupt != null && settings.bargeIn) startBargeIn(onInterrupt)
    }

    /** Queue one sentence to be spoken after the previous ones. */
    fun speakQueued(sentence: String) {
        val engine = tts ?: return
        if (!ttsReady) {
            val prev = pending
            pending = { prev?.invoke(); if (ttsReady) speakQueued(sentence) }
            return
        }
        if (queued == 0) applyVoice(engine)
        queued++
        val max = TextToSpeech.getMaxSpeechInputLength() - 1
        engine.speak(sentence.take(max), TextToSpeech.QUEUE_ADD, null, "st-${utteranceId++}")
    }

    /** No more sentences are coming for this run. */
    fun endSpeech() {
        if (!ttsReady && pending != null) {
            val prev = pending
            pending = { prev?.invoke(); main.post { streamOpen = false; maybeFinishRun() } }
            return
        }
        streamOpen = false
        maybeFinishRun()
    }

    fun stopSpeaking() {
        pending = null
        runDone = null
        queued = 0
        streamOpen = false
        stopBargeIn()
        tts?.stop()
    }

    /** Preview a voice in Settings. */
    fun preview(text: String) {
        stopSpeaking()
        speak(text) {}
    }

    // ---- interrupt by talking

    private fun startBargeIn(onSpeech: () -> Unit) {
        stopBargeIn()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        bargeIn = BargeIn { main.post { if (bargeIn != null) { stopBargeIn(); onSpeech() } } }.also { it.start() }
    }

    private fun stopBargeIn() {
        bargeIn?.stop()
        bargeIn = null
    }

    /**
     * Listen until the user has been quiet for [silenceMs], across Android's own short pauses:
     * recognizer sessions are chained and their text joined. [ListenCallbacks.onDone] gets everything said.
     */
    fun listenUntilSilence(silenceMs: Long, cb: ListenCallbacks) {
        stopSpeaking()
        cancelListening()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            cb.onError("Microphone permission is off. Open the Jarvis app to allow it, or type your question.")
            return
        }
        val s = Session(Endpointer(silenceMs, SystemClock.elapsedRealtime()), silenceMs, cb)
        session = s
        if (!startSegment(s)) return
        main.post(s.ticker)
    }

    /** Stop listening now and send what was heard so far. */
    fun finishListening() {
        session?.let { finish(it, error = null) }
    }

    /** Stop listening and drop what was heard. */
    fun cancelListening() {
        session?.let { main.removeCallbacks(it.ticker) }
        session = null
        destroyRecognizer()
    }

    fun release() {
        stopBargeIn()
        cancelListening()
        stopSpeaking()
        tts?.shutdown()
        tts = null
    }

    private inner class Session(val ep: Endpointer, val silenceMs: Long, val cb: ListenCallbacks) {
        val ticker: Runnable = object : Runnable {
            override fun run() {
                if (session !== this@Session) return
                val now = SystemClock.elapsedRealtime()
                if (ep.shouldFinish(now)) finish(this@Session, error = null)
                else main.postDelayed(this, 100)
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
        val r = recognizer
        recognizer = null
        r?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
    }

    /** Start one recognizer session; returns false if no recognizer exists. */
    private fun startSegment(s: Session): Boolean {
        val r = recognizer ?: RecognizerPicker.create(context)?.also { recognizer = it }
        if (r == null) {
            finish(s, "No speech recognizer on this phone. Install or enable the Google app, or type your question.")
            return false
        }
        r.setRecognitionListener(object : RecognitionListener {
            fun live() = session === s
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() { if (live()) s.ep.onSpeech(SystemClock.elapsedRealtime()) }
            override fun onRmsChanged(rmsdB: Float) {
                if (live()) s.cb.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { if (live()) s.cb.onLevel(0f) }
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partial: Bundle?) {
                if (!live()) return
                val t = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                s.ep.onPartial(t, SystemClock.elapsedRealtime())
                s.cb.onTranscript(s.ep.transcript())
            }

            // Segmented sessions (Android 13+ recognizers that support them) report each segment here.
            override fun onSegmentResults(segmentResults: Bundle) {
                if (!live()) return
                s.ep.onFinal(segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(),
                    SystemClock.elapsedRealtime())
                s.cb.onTranscript(s.ep.transcript())
            }

            override fun onEndOfSegmentedSession() { if (live()) restart(s) }

            override fun onResults(results: Bundle?) {
                if (!live()) return
                s.ep.onFinal(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(),
                    SystemClock.elapsedRealtime())
                s.cb.onTranscript(s.ep.transcript())
                restart(s)
            }

            override fun onError(error: Int) {
                if (!live()) return
                when (error) {
                    // Android's own short-pause cut-off: keep listening until our silence window ends.
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(s)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                        destroyRecognizer()
                        main.postDelayed({ if (live()) startSegment(s) }, 250)
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        finish(s, "Microphone permission is off. Open the Jarvis app to allow it.")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        if (s.ep.heardSpeech) finish(s, null)
                        else finish(s, "Speech recognition needs internet. Check your connection.")
                    else -> if (s.ep.heardSpeech) finish(s, null)
                    else finish(s, "Speech error ($error). Tap the mic to retry, or type your question.")
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, settings.localeTag())
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // Ask recognizers that honour it to wait for the same silence before ending.
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, s.silenceMs)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, s.silenceMs)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
        r.startListening(intent)
        return true
    }

    /** Start the next recognizer session right away (after the current callback returns). */
    private fun restart(s: Session) {
        main.post { if (session === s) startSegment(s) }
    }
}
