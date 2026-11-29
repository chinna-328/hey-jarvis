package com.screentalk.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.SystemClock
import com.screentalk.core.AppLog

/**
 * Listens while Jarvis is speaking and calls [onSpeech] when the user starts talking.
 * Uses the voice-call microphone path with echo cancellation so Jarvis's own voice is ignored.
 */
class BargeIn(private val onSpeech: () -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread(::listen, "barge-in").apply { start() }
    }

    fun stop() {
        running = false
        thread = null
    }

    private fun listen() {
        val rec = openRecorder() ?: return
        val effects = listOfNotNull(
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId) else null,
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId) else null
        ).onEach { it.enabled = true }
        try {
            rec.startRecording()
            if (heardSpeech(rec) && running) {
                running = false
                onSpeech()
            }
        } catch (e: IllegalStateException) {
            AppLog.w("Interrupt listening failed", e)
        } finally {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
            effects.forEach { it.release() }
            rec.release()
        }
    }

    /** Reads 20 ms frames until speech is heard (true) or listening stops (false). */
    private fun heardSpeech(rec: AudioRecord): Boolean {
        val frame = ShortArray(FRAME_SAMPLES)
        val detector = SpeechDetector()
        val warmUpUntil = SystemClock.elapsedRealtime() + WARM_UP_MS // let the echo canceller settle
        var heard = false
        var reading = true
        while (running && reading && !heard) {
            val n = rec.read(frame, 0, frame.size)
            reading = n > 0
            heard = reading && detector.feed(frame, n) && SystemClock.elapsedRealtime() > warmUpUntil
        }
        return heard
    }

    @SuppressLint("MissingPermission") // VoiceIO checks RECORD_AUDIO before starting
    private fun openRecorder(): AudioRecord? {
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, FRAME_SAMPLES * BYTES_PER_SAMPLE * BUFFER_FRAMES)
            )
        } catch (e: IllegalArgumentException) {
            AppLog.w("No microphone for interrupt listening", e)
            return null
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }
        return rec
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val FRAME_SAMPLES = 320 // 20 ms
        const val BYTES_PER_SAMPLE = 2
        const val BUFFER_FRAMES = 8
        const val WARM_UP_MS = 400L
    }
}
