package com.screentalk.agent

import com.screentalk.llm.Answer
import com.screentalk.llm.LlmProvider
import com.screentalk.llm.RequestContext
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.llm.Turn
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAgentTest {
    private val chat = ScreenView(
        "WhatsApp",
        "com.whatsapp",
        listOf(UiNode(0, UiNode.Kind.FIELD, "Message"), UiNode(1, UiNode.Kind.BUTTON, "Send"), UiNode(2, UiNode.Kind.TEXT, "Ravi")),
        null
    )

    /** Replies with [steps] in order; records what it was asked. */
    private class Scripted(private val steps: List<String>) : LlmProvider {
        val questions = mutableListOf<String>()
        val screens = mutableListOf<String>()
        override suspend fun stream(
            screen: ScreenSnapshot,
            history: List<Turn>,
            question: String,
            photo: ByteArray?,
            ctx: RequestContext,
            onText: (String) -> Unit
        ): Answer {
            questions += question
            screens += screen.text
            return Answer(steps[questions.size - 1])
        }
    }

    private class FakeScreen(private val view: ScreenView) : AgentScreen {
        val done = mutableListOf<AgentStep>()
        override suspend fun read() = view

        override suspend fun perform(step: AgentStep, view: ScreenView): Boolean {
            done += step
            return true
        }
    }

    private class Answers(private val yes: Boolean) : AgentCallbacks {
        val asked = mutableListOf<String>()
        override fun progress(step: Int, text: String) = Unit

        override suspend fun confirm(action: String): Boolean {
            asked += action
            return yes
        }
    }

    private fun agent(ai: LlmProvider, screen: AgentScreen, cb: AgentCallbacks, private: Boolean = false) =
        ScreenAgent(ai, screen, cb, { private }, maxSteps = 5, settleMs = 0)

    @Test
    fun typesThenAsksBeforeSendingThenFinishes() = runTest {
        val ai = Scripted(
            listOf(
                """Type it. <step>{"do":"type","n":0,"text":"hi"}</step>""",
                """<step>{"do":"tap","n":1}</step>""",
                """<step>{"do":"done","summary":"Sent hi to Ravi."}</step>"""
            )
        )
        val screen = FakeScreen(chat)
        val cb = Answers(yes = true)
        val result = agent(ai, screen, cb).run("send hi to Ravi on WhatsApp")

        assertEquals(AgentResult.Done("Sent hi to Ravi."), result)
        assertEquals(listOf(AgentStep.Type(0, "hi"), AgentStep.Tap(1)), screen.done)
        assertEquals(listOf("Tap \"Send\""), cb.asked) // only the final button needed a yes
        assertTrue(ai.screens[0].contains("[1] button: Send"))
        assertTrue(ai.questions[2].contains("1. Type \"hi\" into \"Message\""))
    }

    @Test
    fun noYesMeansNothingIsSent() = runTest {
        val ai = Scripted(listOf("""<step>{"do":"tap","n":1}</step>"""))
        val screen = FakeScreen(chat)
        assertEquals(AgentResult.Declined, agent(ai, screen, Answers(yes = false)).run("send it"))
        assertTrue(screen.done.isEmpty())
    }

    @Test
    fun stopsInPrivateAppsAndOnPasswordScreens() = runTest {
        val ai = Scripted(listOf("""<step>{"do":"done","summary":"x"}</step>"""))
        assertEquals(
            AgentResult.Failed(AgentResult.Failed.Reason.PRIVATE_APP),
            agent(ai, FakeScreen(chat), Answers(true), private = true).run("pay")
        )
        val login = ScreenView("Bank", "com.bank", listOf(UiNode(0, UiNode.Kind.FIELD, "Enter UPI PIN")), null)
        assertEquals(AgentResult.HandedOver, agent(ai, FakeScreen(login), Answers(true)).run("pay"))
        val pwd = ScreenView("Site", "x", listOf(UiNode(0, UiNode.Kind.FIELD, "", isPassword = true)), null)
        assertEquals(AgentResult.HandedOver, agent(ai, FakeScreen(pwd), Answers(true)).run("log in"))
    }

    @Test
    fun givesUpAfterTooManyStepsOrNonsense() = runTest {
        val scroll = """<step>{"do":"scroll","dir":"down"}</step>"""
        assertEquals(
            AgentResult.Failed(AgentResult.Failed.Reason.TOO_MANY_STEPS),
            agent(Scripted(List(5) { scroll }), FakeScreen(chat), Answers(true)).run("find it")
        )
        assertEquals(
            AgentResult.Failed(AgentResult.Failed.Reason.NOT_UNDERSTOOD),
            agent(Scripted(listOf("hmm", "not sure")), FakeScreen(chat), Answers(true)).run("x")
        )
    }

    @Test
    fun parserAndSafety() {
        assertEquals(AgentStep.Scroll(down = false), AgentStepParser.parse("""<step>{"do":"scroll","dir":"up"}</step>"""))
        assertEquals(AgentStep.Ask("Which Ravi?"), AgentStepParser.parse("""<step>{"do":"ask","question":"Which Ravi?"}</step>"""))
        assertEquals(null, AgentStepParser.parse("""<step>{"do":"tap"}</step>"""))
        assertEquals(null, AgentStepParser.parse("no tag"))
        listOf("Send", "Place order", "Pay ₹250", "Delete chat", "Confirm booking").forEach { assertTrue(it, AgentSafety.isFinal(it)) }
        listOf("Chats", "Ravi", "Search", "Message").forEach { assertTrue(it, !AgentSafety.isFinal(it)) }
        // A chat message mentioning an OTP isn't a PIN screen.
        val chatWithOtp = ScreenView("Messages", "m", listOf(UiNode(0, UiNode.Kind.TEXT, "Your OTP is 1234")), null)
        assertTrue(!AgentSafety.isSensitiveScreen(chatWithOtp))
    }
}
