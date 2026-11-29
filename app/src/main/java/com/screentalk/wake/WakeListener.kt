package com.screentalk.wake

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.screentalk.core.AppLog

/**
 * The microphone loop behind wake-word listening: reads 80 ms chunks into [detector] and calls
 * [onHeard] (on this background thread) when it fires. Releases the mic while [WakeHolds] is paused.
 */
internal class WakeListener(
    private val detector: WakeDetector,
    private val micAllowed: () -> Boolean,
    private val onHeard: () -> Unit
) {
    @Volatile var running = true
    private val chunk = ShortArray(WakeWordDetector.CHUNK)
    private var lastFire = 0L

    /** Runs until [running] is false or the microphone permission is gone. */
    fun loop() {
        while (running && micAllowed()) {
            if (WakeHolds.paused) WakeHolds.awaitChange(PAUSE_POLL_MS) else listenOnce()
        }
    }

    /** One recording session, until paused or stopped; waits a moment if the mic is unavailable. */
    private fun listenOnce() {
        val rec = openRecorder()
        if (rec == null) {
            SystemClock.sleep(RETRY_MS)
            return
        }
        detector.reset()
        try {
            listenUntilPaused(rec)
        } catch (e: IllegalStateException) {
            AppLog.w("Wake-word recording failed", e)
            SystemClock.sleep(RETRY_MS)
        } finally {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
            rec.release()
        }
    }

    private fun listenUntilPaused(rec: AudioRecord) {
        rec.startRecording()
        while (running && !WakeHolds.paused) {
            if (!readChunk(rec)) return
            val now = SystemClock.elapsedRealtime()
            if (detector.hears(chunk) && now - lastFire > DEBOUNCE_MS) {
                lastFire = now
                AppLog.i("Wake word detected")
                WakeHolds.set(WakeWordService.HOLD_CONVERSATION, true) // releases the mic
                detector.suppress()
                onHeard()
            }
        }
    }

    private fun readChunk(rec: AudioRecord): Boolean {
        var read = 0
        while (read < chunk.size && running) {
            val n = rec.read(chunk, read, chunk.size - read)
            if (n <= 0) return false
            read += n
        }
        return read == chunk.size
    }

    @SuppressLint("MissingPermission") // checked by micAllowed() before each call
    private fun openRecorder(): AudioRecord? {
        val min = AudioRecord.getMinBufferSize(WakeWordDetector.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            WakeWordDetector.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(min, WakeWordDetector.CHUNK * BYTES_PER_SAMPLE * BUFFER_CHUNKS)
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }
        return rec
    }

    private companion object {
        const val PAUSE_POLL_MS = 500L
        const val RETRY_MS = 1_000L
        const val DEBOUNCE_MS = 2_000L
        const val BYTES_PER_SAMPLE = 2
        const val BUFFER_CHUNKS = 4
    }
}
