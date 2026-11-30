package com.screentalk.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageInboxTest {
    private fun msg(key: String, conv: String, app: String = "WhatsApp", time: Long = 0) =
        InboxMessage(key, "com.whatsapp", app, conv, conv, "hi from $conv", time, false, null)

    @Test
    fun newestFirstOnePerConversationAndFindByName() {
        val inbox = MessageInbox()
        inbox.post(msg("a", "Ravi Kumar"))
        inbox.post(msg("b", "Mom"))
        inbox.post(msg("a", "Ravi Kumar", time = 5))
        assertEquals(listOf("Ravi Kumar", "Mom"), inbox.unread().map { it.conversation })
        assertEquals("Ravi Kumar", inbox.find("ravi")?.conversation)
        assertEquals("Ravi Kumar", inbox.find(null)?.conversation) // newest
        assertEquals(listOf("Mom"), inbox.unread(contact = "mom").map { it.conversation })
        inbox.remove("b")
        assertNull(inbox.find("mom"))
        assertEquals(1, inbox.unread(app = "whatsapp").size)
        assertEquals(0, inbox.unread(app = "telegram").size)
    }
}
