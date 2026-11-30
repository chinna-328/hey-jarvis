package com.screentalk.wake

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hands microphone chunks from the capture thread to the detector thread. When the detector falls
 * behind (a slow CPU with the screen off), up to [capacity] chunks wait here instead of being lost
 * in the small `AudioRecord` buffer; only if even that fills up is the oldest chunk dropped.
 */
internal class ChunkQueue(capacity: Int) {
    private val queue = ArrayBlockingQueue<ShortArray>(capacity)
    private val droppedCount = AtomicInteger()

    /** Chunks dropped because the queue was full. */
    val dropped: Int get() = droppedCount.get()

    fun offer(chunk: ShortArray) {
        while (!queue.offer(chunk)) {
            if (queue.poll() != null) droppedCount.incrementAndGet()
        }
    }

    /** The next chunk, or null if none arrives within [timeoutMs]. */
    fun poll(timeoutMs: Long): ShortArray? = queue.poll(timeoutMs, TimeUnit.MILLISECONDS)

    val size: Int get() = queue.size
}
