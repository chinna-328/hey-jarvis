package com.screentalk.ui.chat

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.appContainer
import com.screentalk.conversation.ConversationController
import com.screentalk.conversation.ConversationDeps
import com.screentalk.conversation.ConversationState
import com.screentalk.data.chat.ChatRepository
import com.screentalk.voice.VoiceIO
import com.screentalk.wake.WakeWordService

/**
 * One conversation inside the app: a new chat, or a saved one ([ARG_CHAT_ID]) continued.
 * Owns the voice I/O for the screen; it's released when the screen leaves the back stack.
 */
class ChatViewModel(
    private val warmUp: () -> Unit,
    savedState: SavedStateHandle,
    private val chats: ChatRepository,
    private val voice: VoiceIO,
    deps: ConversationDeps
) : ViewModel() {
    val state = ConversationState()
    private val controller = ConversationController(state, voice, viewModelScope, deps)

    init {
        val chat = savedState.get<String>(ARG_CHAT_ID)?.let(chats::load)
        if (chat != null) controller.resume(chat) else controller.startBlank()
    }

    val canDelete get() = controller.chatId != null

    fun send(text: String) = controller.send(text)

    fun micPressed() = controller.micPressed()

    fun answerConfirm(go: Boolean) = controller.answerConfirm(go)

    fun attachPhoto(jpeg: ByteArray) = controller.attachPhoto(jpeg)

    fun clearPhoto() = controller.clearPhoto()

    fun readAloud(text: String) = controller.readAloud(text)

    fun deleteChat() {
        controller.stop()
        controller.chatId?.let(chats::delete)
    }

    /** The in-app mic needs the microphone, so wake-word listening pauses while the chat is visible. */
    fun onVisible() {
        WakeWordService.hold(WakeWordService.HOLD_APP_CHAT, true)
        warmUp()
    }

    fun onHidden() {
        controller.stop()
        WakeWordService.hold(WakeWordService.HOLD_APP_CHAT, false)
    }

    override fun onCleared() {
        onHidden()
        voice.release()
    }

    companion object {
        const val ARG_CHAT_ID = "chatId"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app: Application = this[APPLICATION_KEY]!!
                val c = app.appContainer
                ChatViewModel(
                    warmUp = c.localModel::warmUp,
                    savedState = createSavedStateHandle(),
                    chats = c.chats,
                    voice = VoiceIO(app, c.settings, c.strings),
                    deps = c.conversationDeps()
                )
            }
        }
    }
}
