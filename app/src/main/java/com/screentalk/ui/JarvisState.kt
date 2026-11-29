package com.screentalk.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap

enum class Phase { IDLE, LISTENING, THINKING, SPEAKING }

data class UiMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val usedWeb: Boolean = false,
    val isError: Boolean = false,
    val at: Long = System.currentTimeMillis(),
    /** Attached photo (user) — thumbnail and its saved file name. */
    val image: ImageBitmap? = null,
    val imageFile: String? = null,
    /** Results of phone actions ("Alarm set for 7:00 AM"), shown as chips. */
    val notes: List<String> = emptyList(),
    /** Still being written (streaming). */
    val streaming: Boolean = false,
)

/** Everything the overlays show. Mutate on the main thread only; Compose observes it. */
class JarvisState {
    val messages = mutableStateListOf<UiMessage>()
    var phase by mutableStateOf(Phase.IDLE)
    /** Mic loudness 0..1 while listening. */
    var level by mutableFloatStateOf(0f)
    /** Live transcript while listening. */
    var transcript by mutableStateOf("")
    /** The answer being spoken and how much of it has been spoken. */
    var speaking by mutableStateOf("")
    var spokenUntil by mutableStateOf(0)
    var spokenWord by mutableStateOf(IntRange.EMPTY)
    /** Screen context shown in the chat header. */
    var appName by mutableStateOf<String?>(null)
    var thumbnail by mutableStateOf<ImageBitmap?>(null)
    /** One-line hint or error under the input. */
    var hint by mutableStateOf("")
    /** True while the compact voice card should be visible. */
    var hudVisible by mutableStateOf(false)
    /** Photo attached to the next message (not sent yet). */
    var pendingPhoto by mutableStateOf<ImageBitmap?>(null)

    /** Reply ids whose word-by-word reveal already played. */
    val revealed = mutableSetOf<Long>()

    private var nextId = 0L

    fun add(
        fromUser: Boolean, text: String, usedWeb: Boolean = false, isError: Boolean = false,
        at: Long = System.currentTimeMillis(), image: ImageBitmap? = null, imageFile: String? = null,
        notes: List<String> = emptyList(), streaming: Boolean = false,
    ): Long {
        val id = nextId++
        messages += UiMessage(id, fromUser, text, usedWeb, isError, at, image, imageFile, notes, streaming)
        return id
    }

    fun update(id: Long, change: (UiMessage) -> UiMessage) {
        val i = messages.indexOfFirst { it.id == id }
        if (i >= 0) messages[i] = change(messages[i])
    }
}
