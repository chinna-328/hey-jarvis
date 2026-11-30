package com.screentalk.automation

import com.screentalk.R
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.notify.InboxMessage
import com.screentalk.testing.FakeSecrets
import com.screentalk.testing.FakeStrings
import com.screentalk.testing.InMemoryPrefs
import com.screentalk.testing.TestFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AutoReplierTest {
    @get:Rule val tmp = TemporaryFolder()
    private val settings = SettingsRepository(InMemoryPrefs(), FakeSecrets)
    private val modes = ModeRepository(settings)
    private val sent = mutableListOf<String>()
    private val alerts = mutableListOf<String>()

    private fun replier() = AutoReplier(
        settings,
        modes,
        BusyPolicy(),
        ActivityLog(tmp.root.resolve("log.json"), TestFiles),
        FakeStrings,
        { from, _ -> alerts += from },
        now = { 0 }
    )

    private fun msg(text: String, group: Boolean = false, time: Long = 10) =
        InboxMessage("k", "com.whatsapp", "WhatsApp", "Ravi", "Ravi", text, time, group) {
            sent += it
            true
        }

    @Test
    fun repliesOnlyWhileAModeIsOn() {
        val r = replier()
        r.onMessage(msg("hi"))
        assertTrue(sent.isEmpty())

        modes.set(Mode.DRIVING, nowMs = 5)
        r.onMessage(msg("before the mode", time = 1)) // an older notification re-posted
        assertTrue(sent.isEmpty())
        r.onMessage(msg("hi"))
        assertEquals(listOf(FakeStrings.of(R.string.reply_message_default, FakeStrings.of(R.string.mode_words_driving))), sent)
    }

    @Test
    fun customTextGroupsAndUrgentAlerts() {
        settings.messageReply = "Busy {mode}, back soon"
        modes.set(Mode.MEETING, nowMs = 0)
        val r = replier()
        r.onMessage(msg("hello", group = true))
        assertTrue(sent.isEmpty())
        r.onMessage(msg("URGENT call me"))
        assertEquals(listOf("Busy ${FakeStrings.of(R.string.mode_words_meeting)}, back soon"), sent)
        assertEquals(listOf("Ravi"), alerts)
    }
}
