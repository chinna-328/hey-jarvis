package com.screentalk.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryListTest {
    @Test
    fun addDedupeForget() {
        val m = MemoryList()
        assertTrue(m.add("User's name is Varun."))
        assertFalse(m.add("user's name is varun"))
        assertTrue(m.add("Lives in Hyderabad"))
        assertTrue(m.add("Prefers answers in Telugu"))
        assertEquals(1, m.forget("hyderabad"))
        assertEquals(listOf("User's name is Varun", "Prefers answers in Telugu"), m.all)
        assertEquals(0, m.forget("   "))
    }

    @Test
    fun keepsNewestWhenFull() {
        val m = MemoryList()
        repeat(MemoryList.MAX + 5) { m.add("fact $it") }
        assertEquals(MemoryList.MAX, m.all.size)
        assertEquals("fact 5", m.all.first())
    }
}
