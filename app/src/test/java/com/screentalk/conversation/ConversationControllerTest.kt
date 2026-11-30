package com.screentalk.conversation

import com.screentalk.R
import com.screentalk.actions.ActionResult
import com.screentalk.actions.PhoneAction
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.Provider
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.llm.Answer
import com.screentalk.llm.LlmProvider
import com.screentalk.llm.RequestContext
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.llm.Turn
import com.screentalk.testing.FakeSecrets
import com.screentalk.testing.FakeStrings
import com.screentalk.testing.InMemoryPrefs
import com.screentalk.testing.TestFiles
import com.screentalk.voice.ListenCallbacks
import com.screentalk.voice.SpeechPort
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationControllerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val settings = SettingsRepository(InMemoryPrefs(), FakeSecrets).apply {
        provider = Provider.CLAUDE
        setApiKey(Provider.CLAUDE, "sk-ant-test")
        keepListening = false
    }
    private val speech = FakeSpeech()
    private val actions = mutableListOf<PhoneAction>()
    private var provider: LlmProvider? = null
    private lateinit var chats: ChatRepository

    private fun TestScope.controller(): ConversationController {
        chats = ChatRepository(tmp.newFolder("chats"), TestFiles)
        val deps = ConversationDeps(
            settings = settings,
            chats = chats,
            memory = MemoryRepository(tmp.root.resolve("memory.json"), TestFiles),
            providers = { provider },
            actions = { a ->
                actions += a
                ActionResult(true, "done: ${a::class.simpleName}")
            },
            strings = FakeStrings,
            mainThread = { it() },
            images = { _, _ -> null }
        )
        return ConversationController(ConversationState(), speech, this, deps).also { it.startBlank() }
    }

    @Test
    fun streamsReplySpeaksItAndSavesTheChat() = runTest {
        provider = ScriptedProvider(listOf("Hello there. ", "Hello there. How are you?"))
        val c = controller()
        c.send("Hi")
        advanceUntilIdle()

        val msgs = c.state.messages
        assertEquals(listOf(true, false), msgs.map { it.fromUser })
        assertEquals("Hello there. How are you?", msgs[1].text)
        assertFalse(msgs[1].streaming)
        assertEquals(listOf("Hello there.", "How are you?"), speech.spoken)
        assertEquals(Phase.IDLE, c.state.phase)
        val saved = chats.load(c.chatId!!)!!
        assertEquals("Hi", saved.title)
        assertEquals(2, saved.messages.size)
    }

    @Test
    fun runsPhoneActionsAndHidesTheTag() = runTest {
        provider = ScriptedProvider(listOf("""Alarm set. <action>{"type":"set_alarm","hour":7,"minute":0}</action>"""))
        val c = controller()
        c.send("Wake me at 7")
        advanceUntilIdle()

        assertEquals(listOf<PhoneAction>(PhoneAction.SetAlarm(7, 0, null)), actions)
        val reply = c.state.messages.last()
        assertEquals("Alarm set.", reply.text)
        assertEquals(listOf("done: SetAlarm"), reply.notes)
    }

    @Test
    fun missingKeyShowsAnError() = runTest {
        provider = null
        val c = controller()
        c.send("Hi")
        advanceUntilIdle()

        val last = c.state.messages.last()
        assertTrue(last.isError)
        assertEquals(FakeStrings.of(R.string.conv_add_key, "Claude"), last.text)
    }

    @Test
    fun networkFailureBecomesAFriendlyMessage() = runTest {
        provider = ScriptedProvider(listOf("partial"), failWith = IOException("no route"))
        val c = controller()
        c.send("Hi")
        advanceUntilIdle()

        assertEquals(2, c.state.messages.size) // the partial reply was replaced by the error
        assertEquals(FakeStrings.of(R.string.err_offline), c.state.messages.last().text)
        assertTrue(c.state.messages.last().isError)
    }

    @Test
    fun refusalIsExplained() = runTest {
        provider = ScriptedProvider(emptyList(), refused = true)
        val c = controller()
        c.send("Something")
        advanceUntilIdle()

        assertEquals(FakeStrings.of(R.string.conv_refused), c.state.messages.last().text)
        assertEquals(listOf(FakeStrings.of(R.string.conv_refused)), speech.spoken)
    }

    @Test
    fun resumedChatKeepsHistoryForTheNextQuestion() = runTest {
        val first = ScriptedProvider(listOf("Paris."))
        provider = first
        val c = controller()
        c.send("Capital of France?")
        advanceUntilIdle()
        val saved = chats.load(c.chatId!!)!!

        val second = ScriptedProvider(listOf("About 2 million."))
        provider = second
        c.resume(saved)
        c.send("Population?")
        advanceUntilIdle()

        assertEquals(listOf("Capital of France?", "Paris."), second.lastHistory.map { it.text })
        assertEquals(4, chats.load(c.chatId!!)!!.messages.size)
    }
}

/** Streams the given partial texts, then answers with the last one (or fails). */
private class ScriptedProvider(
    private val parts: List<String>,
    private val failWith: Exception? = null,
    private val refused: Boolean = false
) : LlmProvider {
    var lastHistory: List<Turn> = emptyList()

    override suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer {
        lastHistory = history
        parts.forEach(onText)
        failWith?.let { throw it }
        return Answer(parts.lastOrNull().orEmpty(), refused = refused)
    }
}

/** Records spoken sentences; speech "finishes" as soon as the run ends. */
private class FakeSpeech : SpeechPort {
    val spoken = mutableListOf<String>()
    private var runDone: (() -> Unit)? = null
    override var isListening = false

    override fun listenUntilSilence(silenceMs: Long, callbacks: ListenCallbacks) {
        isListening = true
    }

    override fun finishListening() {
        isListening = false
    }

    override fun cancelListening() {
        isListening = false
    }

    override fun speak(text: String, onDone: () -> Unit) {
        spoken += text
        onDone()
    }

    override fun beginSpeech(onDone: () -> Unit, onInterrupt: (() -> Unit)?) {
        runDone = onDone
    }

    override fun speakQueued(sentence: String) {
        spoken += sentence
    }

    override fun endSpeech() {
        runDone?.invoke()
        runDone = null
    }

    override fun stopSpeaking() {
        runDone = null
    }
}
