package com.screentalk.data.retention

import com.screentalk.data.chat.Chat
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.testing.FakeSecrets
import com.screentalk.testing.InMemoryPrefs
import com.screentalk.testing.TestFiles
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RetentionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val day = TimeUnit.DAYS.toMillis(1)

    @Test
    fun cutoff() {
        assertNull(Retention.cutoff(100 * day, 0))
        assertEquals(93 * day, Retention.cutoff(100 * day, 7))
    }

    @Test
    fun deletesOnlyOldChatsAndOtherStores() {
        val settings = SettingsRepository(InMemoryPrefs(), FakeSecrets)
        val chats = ChatRepository(tmp.root, TestFiles)
        val now = 100 * day
        chats.save(Chat("old", "old", null, 0, now - 10 * day, emptyList()))
        chats.save(Chat("new", "new", null, 0, now - 2 * day, emptyList()))
        val r = Retention(settings, chats)
        var otherCutoff = 0L
        r.register { cutoff ->
            otherCutoff = cutoff
            3
        }

        assertEquals(0, r.run(now)) // keep forever by default
        settings.retentionDays = 7
        assertEquals(4, r.run(now))
        assertEquals(listOf("new"), chats.chats.value.map { it.id })
        assertEquals(now - 7 * day, otherCutoff)
    }
}
