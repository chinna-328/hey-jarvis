package com.screentalk

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.screentalk.actions.ActionParser
import com.screentalk.actions.PhoneActions
import com.screentalk.data.Chat
import com.screentalk.data.ChatStore
import com.screentalk.data.MemoryStore
import com.screentalk.data.StoredMessage
import com.screentalk.llm.AnswerText
import com.screentalk.llm.LlmProvider
import com.screentalk.llm.Prompts
import com.screentalk.llm.RequestContext
import com.screentalk.llm.Role
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.llm.Turn
import com.screentalk.llm.friendlyError
import com.screentalk.ui.JarvisState
import com.screentalk.ui.Phase
import com.screentalk.voice.SentenceSpeaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * One conversation, with the screen as context: listen (until a silence) → stream the reply
 * from the LLM while speaking it sentence by sentence → run any phone actions → listen again.
 * Publishes everything to [state] for the overlays and the app screens.
 */
class ChatController(
    private val context: Context,
    val state: JarvisState,
    private val voice: VoiceIO,
    private val scope: CoroutineScope,
    private val openSettings: () -> Unit = {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    },
) {
    private val settings = SettingsStore(context)
    private val main = Handler(Looper.getMainLooper())
    private val actions = PhoneActions(context)

    init {
        ChatStore.init(context)
        MemoryStore.init(context)
    }

    private var snapshot: ScreenSnapshot? = null
    private val turns = mutableListOf<Turn>()
    private var job: Job? = null
    private var active = false
    private var pendingPhotoBytes: ByteArray? = null

    /** Saved conversation id; created on the first message. */
    var chatId: String? = null
        private set
    private var chatCreated = 0L

    private var cachedId: String? = null
    private var cached: LlmProvider? = null

    /** Called on the main thread whenever the conversation changes phase. */
    var onPhaseChange: ((Phase) -> Unit)? = null
    val phase get() = state.phase

    /** When the conversation was last used (wall clock ms); 0 if never. */
    var lastActive = 0L
        private set

    /** Package of the app the current conversation is about, or null if there is none. */
    val screenPackage: String? get() = snapshot?.packageName

    private fun setPhase(p: Phase) {
        lastActive = System.currentTimeMillis()
        if (p != Phase.LISTENING) state.level = 0f
        if (p == state.phase) return
        state.phase = p
        onPhaseChange?.invoke(p)
    }

    /** Start a fresh conversation with [screen] as context, and (optionally) start listening. */
    fun start(screen: ScreenSnapshot, listenNow: Boolean = true) {
        stop(notify = false)
        active = true
        snapshot = screen
        chatId = null
        turns.clear()
        state.messages.clear()
        clearPhoto()
        state.appName = screen.appName.takeIf { it.isNotBlank() }
        state.thumbnail = screen.jpeg?.let { thumb(it, 4) }
        state.hint = ""
        if (settings.activeKey().isBlank()) {
            showError("Add your ${settings.provider.label} API key in Jarvis settings first (gear icon).")
            return
        }
        if (listenNow) listen() else setPhase(Phase.IDLE)
    }

    /** A chat inside the Jarvis app, with no screen. */
    fun startBlank() {
        start(ScreenSnapshot.NONE, listenNow = false)
        state.appName = null
    }

    /** Continue a saved chat (text and your photos; old screens aren't stored). */
    fun resume(chat: Chat) {
        stop(notify = false)
        active = true
        snapshot = ScreenSnapshot(chat.app.orEmpty(), "", null)
        chatId = chat.id
        chatCreated = chat.created
        turns.clear()
        state.messages.clear()
        clearPhoto()
        state.thumbnail = null
        state.appName = chat.app
        state.hint = ""
        chat.messages.forEach { m ->
            val text = if (m.fromUser || m.isError) m.text else AnswerText.clean(m.text).ifBlank { m.text }
            val bytes = m.image?.let { ChatStore.loadImage(it) }
            val id = state.add(m.fromUser, text, m.usedWeb, m.isError, m.at, bytes?.let { thumb(it, 2) }, m.image, m.notes)
            state.revealed += id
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
        voice.cancelListening()
        voice.stopSpeaking()
        state.transcript = ""
        state.speaking = ""
        if (notify) setPhase(Phase.IDLE) else state.phase = Phase.IDLE
    }

    /** Mic button: start listening, or (while listening) send now; interrupts speech. */
    fun micPressed() {
        if (voice.isListening) voice.finishListening() else { active = true; listen() }
    }

    /** Attach a photo (JPEG) to the next message. */
    fun attachPhoto(jpeg: ByteArray) {
        pendingPhotoBytes = jpeg
        state.pendingPhoto = thumb(jpeg, 2)
    }

    fun clearPhoto() {
        pendingPhotoBytes = null
        state.pendingPhoto = null
    }

    /** A typed question, a suggestion chip, or a photo question. */
    fun send(text: String) {
        val photo = pendingPhotoBytes
        val q = text.trim().ifBlank { if (photo != null) "What's in this photo?" else return }
        ask(q, photo)
    }

    /** Speak a message again (long-press → Read aloud). */
    fun readAloud(text: String) {
        voice.cancelListening()
        voice.speak(text) {}
    }

    fun openSettingsScreen() {
        stop()
        openSettings()
    }

    private fun listen() {
        if (!active) return
        voice.stopSpeaking()
        state.speaking = ""
        state.transcript = ""
        state.hint = ""
        setPhase(Phase.LISTENING)
        voice.listenUntilSilence(settings.silenceMs, ListenCallbacks(
            onLevel = { state.level = it },
            onTranscript = { state.transcript = it },
            onDone = { text ->
                state.transcript = ""
                if (text.isBlank()) {
                    state.hint = "Didn't hear anything. Tap the mic or say “${settings.wakeLabel}”."
                    setPhase(Phase.IDLE)
                } else send(text)
            },
            onError = { msg ->
                state.transcript = ""
                state.hint = msg
                setPhase(Phase.IDLE)
            },
        ))
    }

    private fun ask(question: String, photo: ByteArray?) {
        val screen = snapshot ?: ScreenSnapshot.NONE.also { snapshot = it }
        active = true
        voice.cancelListening()
        voice.stopSpeaking()
        val imageFile = photo?.let { ChatStore.saveImage(it) }
        state.add(fromUser = true, text = question, image = photo?.let { thumb(it, 2) }, imageFile = imageFile)
        clearPhoto()
        state.hint = ""
        persist()

        val provider = provider()
        if (provider == null) {
            showError("Add your ${settings.provider.label} API key in Jarvis settings first (gear icon).")
            return
        }
        setPhase(Phase.THINKING)
        val history = turns.toList()
        val ctx = RequestContext(
            Prompts.system(if (settings.memoryEnabled) MemoryStore.facts.value else emptyList(), settings.languageName())
        )
        val speakOn = settings.speakAnswers
        var replyId: Long? = null
        val speaker = SentenceSpeaker { sentence -> voice.speakQueued(sentence) }
        if (speakOn) {
            voice.beginSpeech(
                onDone = { if (settings.keepListening && active) listen() else setPhase(Phase.IDLE) },
                onInterrupt = { listen() }, // the user started talking over Jarvis
            )
        }

        job?.cancel()
        job = scope.launch {
            try {
                val a = provider.stream(screen, history, question, photo, ctx) { full ->
                    main.post {
                        if (!active) return@post
                        val shown = AnswerText.clean(full)
                        val id = replyId ?: state.add(fromUser = false, text = shown, streaming = true).also { replyId = it }
                        state.update(id) { it.copy(text = shown) }
                        state.speaking = shown
                        state.spokenUntil = shown.length
                        if (speakOn) { speaker.update(full); setPhase(Phase.SPEAKING) }
                    }
                }
                val text = AnswerText.clean(a.text).ifBlank { a.text }
                // Run any phone actions the model asked for.
                val results = ActionParser.parse(a.text).map { actions.run(it) }
                val notes = results.map { it.message }
                val id = replyId ?: state.add(fromUser = false, text = text, streaming = true).also { replyId = it }
                state.update(id) { it.copy(text = text, usedWeb = a.usedWeb, notes = notes, streaming = false) }
                state.speaking = text
                turns += Turn(Role.USER, question, listOfNotNull(photo))
                turns += Turn(Role.ASSISTANT, text)
                persist()
                if (speakOn) {
                    speaker.finish(a.text)
                    results.filter { !it.ok }.forEach { voice.speakQueued(it.message) }
                    voice.endSpeech()
                } else {
                    if (settings.keepListening && active) listen() else setPhase(Phase.IDLE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                replyId?.let { id -> state.messages.removeAll { it.id == id } }
                showError(friendlyError(e))
            }
        }
    }

    private fun showError(text: String) {
        state.add(fromUser = false, text = text, isError = true)
        persist()
        state.speaking = text
        if (settings.speakAnswers) {
            setPhase(Phase.SPEAKING)
            voice.speak(text) { setPhase(Phase.IDLE) }
        } else setPhase(Phase.IDLE)
    }

    /** Save the conversation to history (after every message). */
    private fun persist() {
        val msgs = state.messages
        val first = msgs.firstOrNull { it.fromUser } ?: return
        val now = System.currentTimeMillis()
        val id = chatId ?: java.util.UUID.randomUUID().toString().also { chatId = it; chatCreated = now }
        ChatStore.save(
            Chat(
                id = id,
                title = first.text.replace('\n', ' ').let { if (it.length > 60) it.take(57).trimEnd() + "…" else it },
                app = snapshot?.appName?.takeIf { it.isNotBlank() },
                created = chatCreated,
                updated = now,
                messages = msgs.filter { !it.streaming }.map {
                    StoredMessage(it.fromUser, it.text, it.usedWeb, it.isError, it.at, it.imageFile, it.notes)
                },
            )
        )
    }

    private fun provider(): LlmProvider? {
        val key = settings.activeKey()
        if (key.isBlank()) return null
        val id = "${settings.provider}|${settings.activeModel()}|${settings.webSearch}|${key.hashCode()}"
        if (id != cachedId || cached == null) {
            cached = settings.newProvider()
            cachedId = id
        }
        return cached
    }

    companion object {
        fun thumb(jpeg: ByteArray, sample: Int): ImageBitmap? = runCatching {
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
        }.getOrNull()

        /** Downscale a photo to at most 1280 px and encode as JPEG for sending. */
        fun prepare(bmp: Bitmap): ByteArray = ScreenCapture.toJpeg(bmp)
    }
}
