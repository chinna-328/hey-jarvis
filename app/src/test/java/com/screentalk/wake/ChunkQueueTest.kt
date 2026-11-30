package com.screentalk.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChunkQueueTest {
    @Test
    fun keepsOrderAndDropsOldestWhenFull() {
        val q = ChunkQueue(3)
        (1..5).forEach { q.offer(shortArrayOf(it.toShort())) }
        assertEquals(2, q.dropped)
        assertEquals(listOf(3, 4, 5), List(3) { q.poll(10)!![0].toInt() })
        assertNull(q.poll(10))
    }
}
