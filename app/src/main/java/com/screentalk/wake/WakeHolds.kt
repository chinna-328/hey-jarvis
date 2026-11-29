package com.screentalk.wake

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Reasons wake-word listening is paused (a conversation, the chat panel, the assistant…).
 * Listening runs only when nothing holds it; the microphone is released while paused.
 */
internal object WakeHolds {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val holds = ConcurrentHashMap.newKeySet<String>()

    val paused: Boolean get() = holds.isNotEmpty()

    fun set(reason: String, on: Boolean) {
        if (on) holds.add(reason) else holds.remove(reason)
        wakeAll()
    }

    /** Blocks up to [timeoutMs] while paused (wakes early when a hold changes). */
    fun awaitChange(timeoutMs: Long) {
        lock.withLock { if (paused) changed.await(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    /** Wakes any thread waiting in [awaitChange]. */
    fun wakeAll() {
        lock.withLock { changed.signalAll() }
    }
}
