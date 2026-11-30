package com.screentalk.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.Voice
import com.screentalk.core.StringResolver
import com.screentalk.data.settings.SettingsRepository

/**
 * [SpeechPort] for Android: speech recognition in, text-to-speech out, and listening for the user
 * talking over Jarvis (interrupt). Call everything on the main thread; [release] when done.
 */
class VoiceIO(
    private val context: Context,
    private val settings: SettingsRepository,
    strings: StringResolver
) : SpeechPort {
    private val main = Handler(Looper.getMainLooper())
    private val input = SpeechInput(context, settings, strings)
    private val output = SpeechOutput(context, settings).also { it.onRunEnded = ::stopBargeIn }
    private var bargeIn: BargeIn? = null

    override val isListening get() = input.isListening

    override fun listenUntilSilence(silenceMs: Long, callbacks: ListenCallbacks, smart: Boolean) {
        output.stop()
        input.listen(silenceMs, callbacks, smart)
    }

    override fun finishListening() = input.finishNow()

    override fun cancelListening() = input.cancel()

    override fun speak(text: String, onDone: () -> Unit) {
        output.begin(onDone)
        output.queue(text)
        output.end()
    }

    override fun beginSpeech(onDone: () -> Unit, onInterrupt: (() -> Unit)?) {
        output.begin(onDone)
        if (onInterrupt != null && settings.bargeIn) startBargeIn(onInterrupt)
    }

    override fun speakQueued(sentence: String) = output.queue(sentence)

    override fun endSpeech() = output.end()

    override fun stopSpeaking() = output.stop()

    /** Voices available for a language tag, offline ones first. */
    fun voicesFor(tag: String): List<Voice> = output.voicesFor(tag)

    /** Preview the current voice settings in Settings. */
    fun preview(text: String) = speak(text) {}

    fun release() {
        stopBargeIn()
        input.cancel()
        output.shutdown()
    }

    private fun startBargeIn(onSpeech: () -> Unit) {
        stopBargeIn()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        bargeIn = BargeIn {
            main.post {
                if (bargeIn != null) {
                    stopBargeIn()
                    output.stop()
                    onSpeech()
                }
            }
        }.also { it.start() }
    }

    private fun stopBargeIn() {
        bargeIn?.stop()
        bargeIn = null
    }
}
