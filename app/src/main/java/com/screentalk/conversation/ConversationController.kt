package com.screentalk.conversation

import com.screentalk.R
import com.screentalk.actions.ActionExecutor
import com.screentalk.actions.ActionParser
import com.screentalk.core.StringResolver
import com.screentalk.data.chat.Chat
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.chat.StoredMessage
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.llm.Answer
import com.screentalk.llm.AnswerText
import com.screentalk.llm.Prompts
import com.screentalk.llm.ProviderSource
import com.screentalk.llm.RequestContext
import com.screentalk.llm.Role
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.llm.Turn
import com.screentalk.llm.friendlyError
import com.screentalk.voice.ListenCallbacks
import com.screentalk.voice.SentenceSpeaker
import com.screentalk.voice.SpeechPort
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Everything a [ConversationController] needs, grouped to keep its constructor small. */
class ConversationDeps(
    val settings: SettingsRepository,
    val chats: ChatRepository,
    val memory: MemoryRepository,
    val providers: ProviderSource,
    val actions: ActionExecutor,
    val strings: StringResolver,
    val mainThread: MainThread = AndroidMainThread,
    val images: ImageDecoder = AndroidImageDecoder
)

/**
 * One conversation, with the screen as context: listen (until a silence) → stream the reply from
 * the AI while speaking it sentence by sentence → run any phone actions → listen again.
 * Publishes everything to [state]; saves each message to chat history.
 */
@Suppress("TooManyFunctions") // one cohesive state machine; helpers are small and private
class ConversationController(
    val state: ConversationState,
    private val speech: SpeechPort,
    private val scope: CoroutineScope,
    private val deps: ConversationDeps
) {
    private val settings get() = deps.settings
    private val strings get() = deps.strings

    private var snapshot: ScreenSnapshot? = null
    private val turns = mutableListOf<Turn>()
    private var job: Job? = null
    private var active = false
    private var pendingPhoto: ByteArray? = null

    /** Saved conversation id; created on the first message. */
    var chatId: String? = null
        private set
    private var chatCreated = 0L

    /** Called on the main thread whenever the conversation changes phase. */
    var onPhaseChange: ((Phase) -> Unit)? = null

    /** When the conversation was last used (wall clock ms); 0 if never. */
    var lastActive = 0L
        private set

    /** Package of the app the current conversation is about, or null if there is none. */
    val screenPackage: String? get() = snapshot?.packageName

    /** Start a fresh conversation with [screen] as context, and optionally start listening. */
    fun start(screen: ScreenSnapshot, listenNow: Boolean = true) {
        reset(screen)
        state.appName = screen.appName.takeIf { it.isNotBlank() }
        state.thumbnail = screen.jpeg?.let { deps.images.thumbnail(it, SCREEN_THUMB_SAMPLE) }
        if (settings.activeKey().isBlank()) {
            showError(strings.get(R.string.conv_add_key, settings.provider.label))
        } else if (listenNow) {
            listen()
        } else {
            setPhase(Phase.IDLE)
        }
    }

    /** A chat inside the Jarvis app, with no screen. */
    fun startBlank() = start(ScreenSnapshot.NONE, listenNow = false)

    /** Continue a saved chat (text and the user's photos; old screens aren't stored). */
    fun resume(chat: Chat) {
        reset(ScreenSnapshot(chat.app.orEmpty(), "", null))
        chatId = chat.id
        chatCreated = chat.created
        state.appName = chat.app
        chat.messages.forEach { m ->
            val text = if (m.fromUser || m.isError) m.text else AnswerText.clean(m.text).ifBlank { m.text }
            val bytes = m.image?.let(deps.chats::loadImage)
            state.add(
                UiMessage(
                    fromUser = m.fromUser,
                    text = text,
                    usedWeb = m.usedWeb,
                    isError = m.isError,
                    at = m.at,
                    image = bytes?.let { deps.images.thumbnail(it, PHOTO_THUMB_SAMPLE) },
                    imageFile = m.image,
                    notes = m.notes
                )
            )
            if (!m.isError) turns += Turn(if (m.fromUser) Role.USER else Role.ASSISTANT, text, listOfNotNull(bytes))
        }
        // A trailing user turn without an answer would break turn alternation.
        if (turns.lastOrNull()?.role == Role.USER) turns.removeAt(turns.lastIndex)
        setPhase(Phase.IDLE)
    }

    fun stop(notify: Boolean = true) {
        active = false
        job?.cancel()
        job = null
        speech.cancelListening()
        speech.stopSpeaking()
        state.transcript = ""
        state.speaking = ""
        if (notify) setPhase(Phase.IDLE) else state.phase = Phase.IDLE
    }

    /** Mic button: start listening, or (while listening) send now; interrupts speech. */
    fun micPressed() {
        if (speech.isListening) {
            speech.finishListening()
        } else {
            active = true
            listen()
        }
    }

    /** Attach a photo (JPEG) to the next message. */
    fun attachPhoto(jpeg: ByteArray) {
        pendingPhoto = jpeg
        state.pendingPhoto = deps.images.thumbnail(jpeg, PHOTO_THUMB_SAMPLE)
    }

    fun clearPhoto() {
        pendingPhoto = null
        state.pendingPhoto = null
    }

    /** A typed question, a suggestion chip, or a photo question. */
    fun send(text: String) {
        val photo = pendingPhoto
        val question = text.trim().ifBlank { if (photo != null) strings.get(R.string.conv_default_photo_question) else return }
        ask(question, photo)
    }

    /** Speak a message again (long-press → Read aloud). */
    fun readAloud(text: String) {
        speech.cancelListening()
        speech.speak(text) {}
    }

    // ---- internals

    private fun reset(screen: ScreenSnapshot) {
        stop(notify = false)
        active = true
        snapshot = screen
        chatId = null
        turns.clear()
        state.messages.clear()
        clearPhoto()
        state.thumbnail = null
        state.hint = ""
    }

    private fun setPhase(p: Phase) {
        lastActive = System.currentTimeMillis()
        if (p != Phase.LISTENING) state.level = 0f
        if (p == state.phase) return
        state.phase = p
        onPhaseChange?.invoke(p)
    }

    private fun listen() {
        if (!active) return
        speech.stopSpeaking()
        state.speaking = ""
        state.transcript = ""
        state.hint = ""
        setPhase(Phase.LISTENING)
        speech.listenUntilSilence(
            settings.silenceMs,
            ListenCallbacks(
                onLevel = { state.level = it },
                onTranscript = { state.transcript = it },
                onDone = ::onHeard,
                onError = { message ->
                    state.transcript = ""
                    state.hint = message
                    setPhase(Phase.IDLE)
                }
            )
        )
    }

    private fun onHeard(text: String) {
        state.transcript = ""
        if (text.isNotBlank()) {
            send(text)
        } else {
            val wake = settings.wakeLabel?.takeIf { settings.wakeEnabled }
            state.hint = if (wake != null) strings.get(R.string.conv_no_speech_wake, wake) else strings.get(R.string.conv_no_speech)
            setPhase(Phase.IDLE)
        }
    }

    private fun ask(question: String, photo: ByteArray?) {
        val screen = snapshot ?: ScreenSnapshot.NONE.also { snapshot = it }
        active = true
        speech.cancelListening()
        speech.stopSpeaking()
        state.add(
            UiMessage(
                fromUser = true,
                text = question,
                image = photo?.let { deps.images.thumbnail(it, PHOTO_THUMB_SAMPLE) },
                imageFile = photo?.let(deps.chats::saveImage)
            )
        )
        clearPhoto()
        state.hint = ""
        persist()

        val provider = deps.providers.current()
        if (provider == null) {
            showError(strings.get(R.string.conv_add_key, settings.provider.label))
            return
        }
        setPhase(Phase.THINKING)
        val reply = StreamingReply(question, photo)
        val history = turns.toList()
        val context = RequestContext(
            Prompts.system(if (settings.memoryEnabled) deps.memory.facts.value else emptyList(), settings.languageName())
        )
        job?.cancel()
        job = scope.launch {
            try {
                val answer = provider.stream(screen, history, question, photo, context) { full ->
                    deps.mainThread.post { reply.onText(full) }
                }
                deps.mainThread.post { reply.finish(answer) }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Any provider/network failure becomes a readable message in the chat.
                deps.mainThread.post { reply.fail(e) }
            }
        }
    }

    /** One assistant reply being streamed in, spoken sentence by sentence. */
    private inner class StreamingReply(private val question: String, private val photo: ByteArray?) {
        private val speakOn = settings.speakAnswers
        private var id: Long? = null
        private val speaker = SentenceSpeaker(speech::speakQueued)

        init {
            if (speakOn) {
                speech.beginSpeech(
                    onDone = { if (settings.keepListening && active) listen() else setPhase(Phase.IDLE) },
                    onInterrupt = { listen() } // the user started talking over Jarvis
                )
            }
        }

        fun onText(full: String) {
            if (!active) return
            val shown = AnswerText.clean(full)
            val msgId = id ?: state.add(UiMessage(fromUser = false, text = shown, streaming = true)).also { id = it }
            state.update(msgId) { it.copy(text = shown) }
            state.speaking = shown
            state.spokenUntil = shown.length
            if (speakOn) {
                speaker.update(full)
                setPhase(Phase.SPEAKING)
            }
        }

        fun finish(answer: Answer) {
            val text = when {
                answer.refused -> strings.get(R.string.conv_refused)
                else -> AnswerText.clean(answer.text).ifBlank { strings.get(R.string.conv_no_answer) }
            }
            val results = ActionParser.parse(answer.text).map(deps.actions::run)
            val msgId = id ?: state.add(UiMessage(fromUser = false, text = text, streaming = true)).also { id = it }
            state.update(msgId) {
                it.copy(text = text, usedWeb = answer.usedWeb, notes = results.map { r -> r.message }, streaming = false)
            }
            state.speaking = text
            turns += Turn(Role.USER, question, listOfNotNull(photo))
            turns += Turn(Role.ASSISTANT, text)
            persist()
            if (speakOn) {
                speaker.finish(if (answer.refused) text else answer.text)
                if (!speaker.spokeAnything && answer.text.isBlank()) speech.speakQueued(text)
                results.filterNot { it.ok }.forEach { speech.speakQueued(it.message) }
                speech.endSpeech()
            } else if (settings.keepListening && active) {
                listen()
            } else {
                setPhase(Phase.IDLE)
            }
        }

        fun fail(e: Exception) {
            id?.let { msgId -> state.messages.removeAll { it.id == msgId } }
            if (speakOn) speech.stopSpeaking()
            showError(friendlyError(e, strings))
        }
    }

    private fun showError(text: String) {
        state.add(UiMessage(fromUser = false, text = text, isError = true))
        persist()
        state.speaking = text
        if (settings.speakAnswers) {
            setPhase(Phase.SPEAKING)
            speech.speak(text) { setPhase(Phase.IDLE) }
        } else {
            setPhase(Phase.IDLE)
        }
    }

    /** Save the conversation to history (after every message). Nothing is saved until the user asks something. */
    private fun persist() {
        val first = state.messages.firstOrNull { it.fromUser } ?: return
        val now = System.currentTimeMillis()
        val id = chatId ?: UUID.randomUUID().toString().also {
            chatId = it
            chatCreated = now
        }
        deps.chats.save(
            Chat(
                id = id,
                title = ChatRepository.titleFor(first.text),
                app = snapshot?.appName?.takeIf { it.isNotBlank() },
                created = chatCreated,
                updated = now,
                messages = state.messages.filterNot { it.streaming }.map {
                    StoredMessage(it.fromUser, it.text, it.usedWeb, it.isError, it.at, it.imageFile, it.notes)
                }
            )
        )
    }

    private companion object {
        const val SCREEN_THUMB_SAMPLE = 4
        const val PHOTO_THUMB_SAMPLE = 2
    }
}
