package com.screentalk.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatStoreTest {
    @Test
    fun saveListLoadDeleteRoundTrip() {
        ChatStore.init(InstrumentationRegistry.getInstrumentation().targetContext)
        ChatStore.deleteAll()
        val a = Chat("a", "What's the weather?", "Chrome", 1_000, 2_000, listOf(
            StoredMessage(true, "What's the weather?", false, false, 1_000),
            StoredMessage(false, "Sunny, 31°C in Delhi.", true, false, 2_000),
        ))
        val b = Chat("b", "Explain \"quotes\" & newlines\nok", null, 3_000, 4_000, listOf(
            StoredMessage(true, "Explain \"quotes\" & newlines\nok", false, false, 3_000),
            StoredMessage(false, "Key rejected", false, true, 4_000),
        ))
        ChatStore.save(a)
        ChatStore.save(b)

        val list = ChatStore.chats.value
        assertEquals(listOf("b", "a"), list.map { it.id })        // newest first
        assertEquals("Sunny, 31°C in Delhi.", list[1].preview)

        val loaded = ChatStore.load("b")!!
        assertEquals(b.title, loaded.title)
        assertNull(loaded.app)
        assertEquals(2, loaded.messages.size)
        assertTrue(loaded.messages[1].isError)
        assertEquals("Chrome", ChatStore.load("a")!!.app)
        assertTrue(ChatStore.load("a")!!.messages[1].usedWeb)

        ChatStore.delete("a")
        assertEquals(listOf("b"), ChatStore.chats.value.map { it.id })
        assertNull(ChatStore.load("a"))
        ChatStore.deleteAll()
        assertTrue(ChatStore.chats.value.isEmpty())
    }
}
