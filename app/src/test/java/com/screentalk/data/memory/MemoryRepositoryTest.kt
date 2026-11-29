package com.screentalk.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun factsPersistAcrossInstances() {
        val file = tmp.root.resolve("memory.json")
        val repo = MemoryRepository(file)
        repo.add("Lives in Hyderabad")
        repo.add("Prefers Telugu")
        assertEquals(2, repo.facts.value.size)
        assertEquals(listOf("Lives in Hyderabad", "Prefers Telugu"), MemoryRepository(file).facts.value)
        repo.forget("hyderabad")
        assertEquals(listOf("Prefers Telugu"), MemoryRepository(file).facts.value)
        repo.clear()
        assertTrue(MemoryRepository(file).facts.value.isEmpty())
    }

    @Test
    fun brokenFileStartsEmpty() {
        val file = tmp.newFile("memory.json").apply { writeText("[oops") }
        assertTrue(MemoryRepository(file).facts.value.isEmpty())
    }
}
