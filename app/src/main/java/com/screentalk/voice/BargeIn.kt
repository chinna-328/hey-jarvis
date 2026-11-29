package com.screentalk.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.SystemClock

/**
 * Listens while Jarvis is speaking and calls [onSpeech] when the user starts talking.
 * Uses the voice-call microphone path with echo cancellation so Jarvis's own voice is ignored.
 */
class BargeIn(private val onSpeech: () -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        running = true
        thread = Thread({
            val rate = 16_000
            val frame = ShortArray(320) // 20 ms
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, frame.size * 2 * 8))
            }.getOrNull() ?: return@Thread
            if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return@Thread }
            val aec = if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } else null
            val ns = if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } else null
            val detector = SpeechDetector()
            try {
                rec.startRecording()
                val warmUpUntil = SystemClock.elapsedRealtime() + 400 // let the echo canceller settle
                while (running) {
                    val n = rec.read(frame, 0, frame.size)
                    if (n <= 0) break
                    val heard = detector.feed(frame, n)
                    if (heard && SystemClock.elapsedRealtime() > warmUpUntil) { running = false; onSpeech(); break }
                }
            } catch (_: Exception) {
            } finally {
                runCatching { rec.stop() }
                aec?.release(); ns?.release()
                rec.release()
            }
        }, "barge-in").apply { start() }
    }

    fun stop() {
        running = false
        thread = null
    }
}
