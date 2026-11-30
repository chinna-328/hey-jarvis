package com.screentalk.wake

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.os.SystemClock
import com.screentalk.core.AppLog
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The microphone loop behind wake-word listening. A capture thread reads 80 ms chunks into a
 * [ChunkQueue] and this thread feeds them to [detector], so no audio is lost while inference is
 * slow (screen off, CPU throttled), which used to make the first "Hey Jarvis" go unheard.
 * Calls [onHeard] (on this background thread) when it fires. Releases the mic while [WakeHolds] is paused.
 */
internal class WakeListener(
    private val detector: WakeDetector,
    private val micAllowed: () -> Boolean,
    private val onHeard: () -> Unit
) {
    @Volatile var running = true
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
            rec.startRecording()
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
        val queue = ChunkQueue(QUEUE_CHUNKS)
        val active = AtomicBoolean(true)
        val capture = Thread({ capture(rec, queue, active) }, "wake-capture").apply { start() }
        try {
            while (listening() && (capture.isAlive || queue.size > 0)) {
                val chunk = queue.poll(POLL_MS) ?: continue
                if (detect(chunk)) return
            }
        } finally {
            active.set(false)
            capture.join(JOIN_MS)
            if (queue.dropped > 0) AppLog.w("Wake word fell behind: ${queue.dropped} chunks dropped")
        }
    }

    private fun listening() = running && !WakeHolds.paused

    /** True when the wake word fired (listening is then paused for the conversation). */
    private fun detect(chunk: ShortArray): Boolean {
        val heard = detector.hears(chunk)
        detector.lastScore?.let(WakeMeter::report)
        if (!heard || WakeMeter.tuning) return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastFire <= DEBOUNCE_MS) return false
        lastFire = now
        AppLog.i("Wake word detected")
        WakeHolds.set(WakeWordService.HOLD_CONVERSATION, true) // releases the mic
        detector.suppress()
        onHeard()
        return true
    }

    /** Runs on the capture thread: reads the mic as fast as it delivers, never waiting on the detector. */
    private fun capture(rec: AudioRecord, queue: ChunkQueue, active: AtomicBoolean) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        while (active.get() && listening()) {
            val chunk = ShortArray(WakeWordDetector.CHUNK)
            if (!readChunk(rec, chunk, active)) return
            queue.offer(chunk)
        }
    }

    private fun readChunk(rec: AudioRecord, chunk: ShortArray, active: AtomicBoolean): Boolean {
        var read = 0
        while (read < chunk.size && active.get()) {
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
        const val POLL_MS = 200L
        const val JOIN_MS = 500L
        const val BYTES_PER_SAMPLE = 2
        const val BUFFER_CHUNKS = 10 // 800 ms inside AudioRecord
        const val QUEUE_CHUNKS = 40 // 3.2 s waiting for the detector
    }
}
