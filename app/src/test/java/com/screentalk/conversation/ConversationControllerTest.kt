package com.screentalk.conversation

import com.screentalk.R
import com.screentalk.actions.ActionResult
import com.screentalk.actions.PhoneAction
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.ConfirmMode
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
    private var actionResult: (PhoneAction) -> ActionResult = { a -> ActionResult(true, "done: ${a::class.simpleName}") }
    private var provider: LlmProvider? = null
    private var routine: com.screentalk.automation.Routine? = null
    private var localReply: String? = null
    private lateinit var chats: ChatRepository
    private var budget = com.screentalk.llm.ContextBudget()

    private fun TestScope.controller(): ConversationController {
        chats = ChatRepository(tmp.newFolder("chats"), TestFiles)
        val deps = ConversationDeps(
            settings = settings,
            chats = chats,
            memory = MemoryRepository(tmp.root.resolve("memory.json"), TestFiles),
            providers = { provider },
            actions = { a ->
                actions += a
                actionResult(a)
            },
            strings = FakeStrings,
            mainThread = { it() },
            images = { _, _ -> null },
            routines = { said -> routine?.takeIf { it.phrase == said } },
            localIntent = com.screentalk.llm.LocalIntent(
                { _, _ -> localReply },
                object : com.screentalk.llm.ActionChecks {
                    override fun contactExists(name: String) = name == "brother"

                    override fun appExists(name: String) = false
                }
            ),
            budget = budget
        )
        return ConversationController(ConversationState(), speech, this, deps).also { it.startBlank() }
    }

    @Test
    fun longChatFoldsOlderMessagesIntoASummary() = runTest {
        budget = com.screentalk.llm.ContextBudget(historyTokens = 150, keepRecentExchanges = 1)
        val p = FoldingProvider()
        provider = p
        val c = controller()
        repeat(3) { i ->
            c.send("Question $i " + "q".repeat(FoldingProvider.TEXT))
            advanceUntilIdle()
        }
        assertTrue(p.summaries >= 1)
        assertTrue(c.state.foldedCount > 0)
        assertEquals(6, c.state.messages.size) // the user still sees everything
        val saved = chats.load(c.chatId!!)!!
        assertEquals(c.state.foldedCount, saved.digest!!.messages)

        c.send("Last question")
        advanceUntilIdle()
        assertTrue(p.systems.last().contains(saved.digest!!.summary))
        // Only the messages after the fold are sent as turns.
        assertEquals(saved.messages.size - saved.digest!!.messages, p.histories.last().size)
    }

    @Test
    fun resumedChatSendsTheSummaryNotTheFoldedMessages() = runTest {
        val p = FoldingProvider()
        provider = p
        val c = controller()
        val msgs = (0 until 4).map { i -> com.screentalk.data.chat.StoredMessage(i % 2 == 0, "m$i", false, false, i.toLong()) }
        c.resume(
            com.screentalk.data.chat.Chat("x", "t", null, 0, 0, msgs, digest = com.screentalk.data.chat.ChatDigest("Old stuff", 2))
        )
        assertEquals(2, c.state.foldedCount)
        c.send("Tell me more about that")
        advanceUntilIdle()
        assertEquals(listOf("m2", "m3"), p.histories.last().map { it.text })
        assertTrue(p.systems.last().contains("Old stuff"))
        assertEquals(com.screentalk.data.chat.ChatDigest("Old stuff", 2), chats.load("x")!!.digest)
    }

    @Test
    fun foldingCanBeTurnedOff() = runTest {
        budget = com.screentalk.llm.ContextBudget(historyTokens = 50, keepRecentExchanges = 1)
        settings.summarizeLongChats = false
        val p = FoldingProvider()
        provider = p
        val c = controller()
        repeat(3) {
            c.send("Question " + "q".repeat(FoldingProvider.TEXT))
            advanceUntilIdle()
        }
        assertEquals(0, p.summaries)
        assertEquals(0, c.state.foldedCount)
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
        c.send("I need to get up early tomorrow")
        advanceUntilIdle()

        assertEquals(listOf<PhoneAction>(PhoneAction.SetAlarm(7, 0, null)), actions)
        val reply = c.state.messages.last()
        assertEquals("Alarm set.", reply.text)
        assertEquals(listOf("done: SetAlarm"), reply.notes)
    }

    @Test
    fun offlineCommandRunsWithoutTheAi() = runTest {
        provider = null // no key: commands still work
        val c = controller()
        c.send("open WhatsApp")
        advanceUntilIdle()

        assertEquals(listOf<PhoneAction>(PhoneAction.OpenApp("WhatsApp")), actions)
        assertEquals("done: OpenApp.", c.state.messages.last().text)
        assertEquals(listOf("done: OpenApp."), speech.spoken)
    }

    @Test
    fun unknownAppFromTheRulesGoesToTheAi() = runTest {
        provider = ScriptedProvider(listOf("The pod bay doors are not an app."))
        actionResult = { ActionResult(false, "not found", retryWithAi = true) }
        val c = controller()
        c.send("open the pod bay doors")
        advanceUntilIdle()

        assertEquals("The pod bay doors are not an app.", c.state.messages.last().text)
    }

    @Test
    fun callGoesAheadWhenNobodyCancels() = runTest {
        provider = null
        val c = controller()
        c.send("call Mom")
        assertEquals(FakeStrings.of(R.string.confirm_call, "Mom"), c.state.confirm?.text)
        assertTrue(actions.isEmpty()) // nothing happens during the countdown
        advanceUntilIdle() // 3 s pass in silence

        assertEquals(listOf<PhoneAction>(PhoneAction.Call("Mom")), actions)
        assertEquals(null, c.state.confirm)
        assertEquals(listOf("done: Call"), c.state.messages.last().notes)
    }

    @Test
    fun sayingCancelStopsTheCall() = runTest {
        provider = null
        speech.heard = "no wait cancel"
        val c = controller()
        c.send("call Mom")
        advanceUntilIdle()

        assertTrue(actions.isEmpty())
        assertEquals(listOf(FakeStrings.of(R.string.act_cancelled)), c.state.messages.last().notes)
    }

    @Test
    fun cancelButtonStopsTheText() = runTest {
        provider = null
        val c = controller()
        c.send("text Ravi saying running late")
        c.answerConfirm(false)
        advanceUntilIdle()

        assertTrue(actions.isEmpty())
    }

    @Test
    fun askModeNeedsAYes() = runTest {
        provider = null
        settings.confirmMode = ConfirmMode.ASK
        val c = controller()
        c.send("call Mom")
        advanceUntilIdle()
        assertTrue("silence is not a yes", actions.isEmpty())

        speech.heard = "yes please"
        c.send("call Mom")
        advanceUntilIdle()
        assertEquals(listOf<PhoneAction>(PhoneAction.Call("Mom")), actions)
    }

    @Test
    fun callsFromTheAiAreConfirmedToo() = runTest {
        provider = ScriptedProvider(listOf("""Calling Mom. <action>{"type":"call","contact":"Mom"}</action>"""))
        speech.heard = "cancel"
        val c = controller()
        c.send("can you get my mother on the phone")
        advanceUntilIdle()

        assertTrue(actions.isEmpty())
        assertEquals("Calling Mom.", c.state.messages.last().text)
    }

    @Test
    fun routineRunsOfflineStepsThenAsksTheAiTheRest() = runTest {
        routine =
            com.screentalk.automation.Routine(
                "g",
                "gym time",
                listOf("turn on the torch", "What's a good warm-up?", "set a timer for 5 minutes")
            )
        val ai = ScriptedProvider(listOf("Try jumping jacks."))
        provider = ai
        val c = controller()
        c.send("gym time")
        advanceUntilIdle()

        assertEquals(listOf(PhoneAction.Flashlight(true), PhoneAction.SetTimer(300, null)), actions)
        assertEquals(listOf("gym time", "done: Flashlight. done: SetTimer.", "Try jumping jacks."), c.state.messages.map { it.text })
    }

    @Test
    fun exactAnswersStayOnThePhone() = runTest {
        provider = ScriptedProvider(listOf("should not be asked"))
        val c = controller()
        c.send("what is 15% of 2400")
        advanceUntilIdle()

        val reply = c.state.messages.last()
        assertEquals(FakeStrings.of(R.string.offline_number, "15% of 2400", "360") + ".", reply.text)
        assertTrue(reply.onDevice)
    }

    @Test
    fun offlineModelTurnsFreeFormCommandsIntoCheckedActions() = runTest {
        provider = ScriptedProvider(listOf("cloud answer"))
        localReply = """<action>{"type":"call","contact":"brother"}</action>"""
        val c = controller()
        c.send("can you ring my brother")
        advanceUntilIdle() // the call's countdown passes in silence

        assertEquals(listOf<PhoneAction>(PhoneAction.Call("brother")), actions)
        assertTrue(c.state.messages.none { it.text == "cloud answer" })
    }

    @Test
    fun doubtfulOfflineGuessesGoToTheCloud() = runTest {
        provider = ScriptedProvider(listOf("Opening the pod bay doors is not possible."))
        localReply = """<action>{"type":"call","contact":"HAL"}</action>""" // not a contact
        val c = controller()
        c.send("could you get HAL on the line and call him")
        advanceUntilIdle()

        assertTrue(actions.toString(), actions.isEmpty())
        assertEquals("Opening the pod bay doors is not possible.", c.state.messages.last().text)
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

/** Answers questions with "Answer N" and summary requests with "Summary N". */
private class FoldingProvider : LlmProvider {
    val histories = mutableListOf<List<Turn>>()
    val systems = mutableListOf<String>()
    var answers = 0
    var summaries = 0

    override suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer {
        if (ctx.system == com.screentalk.llm.HistoryCompactor.PROMPT) return Answer("Summary ${++summaries}")
        histories += history
        systems += ctx.system
        return Answer("Answer ${++answers} " + "z".repeat(TEXT))
    }

    companion object {
        const val TEXT = 200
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

/** Records spoken sentences; speech "finishes" as soon as the run ends. Listening "hears" [heard]. */
private class FakeSpeech : SpeechPort {
    val spoken = mutableListOf<String>()
    var heard = ""
    private var runDone: (() -> Unit)? = null
    private var listener: ListenCallbacks? = null
    override var isListening = false

    override fun listenUntilSilence(silenceMs: Long, callbacks: ListenCallbacks, smart: Boolean) {
        isListening = true
        listener = callbacks
    }

    override fun finishListening() {
        isListening = false
        listener?.also { listener = null }?.onDone(heard)
    }

    override fun cancelListening() {
        isListening = false
        listener = null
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
