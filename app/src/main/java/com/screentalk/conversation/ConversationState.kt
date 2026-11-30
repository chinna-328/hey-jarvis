package com.screentalk.conversation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap

enum class Phase { IDLE, LISTENING, THINKING, SPEAKING }

data class UiMessage(
    val id: Long = 0,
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
    /** Answered on the phone, without the cloud AI. */
    val onDevice: Boolean = false
)

/** "Calling Mom. Say cancel to stop." with a Cancel button ([ask]: also a Yes button). */
data class ConfirmPrompt(val text: String, val ask: Boolean)

/** Everything the chat UIs show for one conversation. Mutate on the main thread only; Compose observes it. */
class ConversationState {
    val messages = mutableStateListOf<UiMessage>()
    var phase by mutableStateOf(Phase.IDLE)

    /** Mic loudness 0..1 while listening. */
    var level by mutableFloatStateOf(0f)

    /** Live transcript while listening. */
    var transcript by mutableStateOf("")

    /** The answer being spoken and how much of it has been spoken. */
    var speaking by mutableStateOf("")
    var spokenUntil by mutableIntStateOf(0)

    /** Screen context shown in the chat header. */
    var appName by mutableStateOf<String?>(null)
    var thumbnail by mutableStateOf<ImageBitmap?>(null)

    /** How many of the first messages are folded into a summary (the chat marks where that ends). */
    var foldedCount by mutableIntStateOf(0)

    /** One-line hint or error under the input. */
    var hint by mutableStateOf("")

    /** True while the compact voice card should be visible. */
    var hudVisible by mutableStateOf(false)

    /** What the screen agent is doing right now ("Tap “Send”"), shown on the voice card. */
    var agentStep by mutableStateOf<String?>(null)

    /** Set while Jarvis is about to call or text someone and can still be cancelled. */
    var confirm by mutableStateOf<ConfirmPrompt?>(null)

    /** Photo attached to the next message (not sent yet). */
    var pendingPhoto by mutableStateOf<ImageBitmap?>(null)

    private var nextId = 0L

    /** Appends a message (its id is assigned here) and returns the id. */
    fun add(message: UiMessage): Long {
        val id = nextId++
        messages += message.copy(id = id)
        return id
    }

    fun update(id: Long, change: (UiMessage) -> UiMessage) {
        val i = messages.indexOfFirst { it.id == id }
        if (i >= 0) messages[i] = change(messages[i])
    }
}
