package com.screentalk.data.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val a = Chat(
        "a",
        "What's the weather?",
        "Chrome",
        1_000,
        2_000,
        listOf(
            StoredMessage(true, "What's the weather?", false, false, 1_000),
            StoredMessage(false, "Sunny, 31°C in Delhi.", true, false, 2_000, notes = listOf("Alarm set"))
        )
    )
    private val b = Chat(
        "b",
        "Explain \"quotes\" & newlines\nok",
        null,
        3_000,
        4_000,
        listOf(
            StoredMessage(true, "Explain \"quotes\" & newlines\nok", false, false, 3_000),
            StoredMessage(false, "Key rejected", false, true, 4_000)
        )
    )

    @Test
    fun saveListLoadDeleteRoundTrip() {
        val repo = ChatRepository(tmp.root)
        repo.save(a)
        repo.save(b)
        assertEquals(listOf("b", "a"), repo.chats.value.map { it.id }) // newest first
        assertEquals("Sunny, 31°C in Delhi.", repo.chats.value[1].preview)

        assertEquals(b, repo.load("b"))
        assertEquals(a, repo.load("a"))

        repo.delete("a")
        assertEquals(listOf("b"), repo.chats.value.map { it.id })
        assertNull(repo.load("a"))
        repo.deleteAll()
        assertTrue(repo.chats.value.isEmpty())
    }

    @Test
    fun reloadsFromDiskAndSkipsBrokenFiles() {
        ChatRepository(tmp.root).save(a)
        tmp.newFile("broken.json").writeText("{not json")
        val fresh = ChatRepository(tmp.root)
        assertEquals(listOf("a"), fresh.chats.value.map { it.id })
    }

    @Test
    fun searchLooksInsideMessages() {
        val repo = ChatRepository(tmp.root)
        repo.save(a)
        repo.save(b)
        assertEquals(listOf("a"), repo.search("delhi").map { it.id })
        assertEquals(listOf("b"), repo.search("QUOTES").map { it.id })
        assertEquals(2, repo.search(" ").size)
        assertTrue(repo.search("nothing like this").isEmpty())
    }

    @Test
    fun photosAreDeletedWithTheirChat() {
        val repo = ChatRepository(tmp.root)
        val name = repo.saveImage(byteArrayOf(1, 2, 3))!!
        repo.save(a.copy(messages = a.messages + StoredMessage(true, "photo", false, false, 3_000, image = name)))
        assertEquals(3, repo.loadImage(name)?.size)
        repo.delete("a")
        assertNull(repo.loadImage(name))
    }

    @Test
    fun titlesAreShortened() {
        assertEquals("Hi there", ChatRepository.titleFor("  Hi\nthere "))
        val long = ChatRepository.titleFor("x".repeat(200))
        assertEquals(60, long.length)
        assertTrue(long.endsWith("…"))
    }
}
