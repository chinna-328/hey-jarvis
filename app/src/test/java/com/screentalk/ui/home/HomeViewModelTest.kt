package com.screentalk.ui.home

import com.screentalk.data.chat.ChatSummary
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeViewModelTest {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 29, 10, 0) }.timeInMillis
    private val hour = 3_600_000L

    @Test
    fun groupsByDay() {
        assertEquals(DayGroup.TODAY, HomeViewModel.dayGroup(now - hour, now))
        assertEquals(DayGroup.YESTERDAY, HomeViewModel.dayGroup(now - 20 * hour, now))
        assertEquals(DayGroup.EARLIER, HomeViewModel.dayGroup(now - 72 * hour, now))
    }

    @Test
    fun groupsKeepNewestFirst() {
        val chats = listOf(
            summary("t1", now - hour),
            summary("t2", now - 2 * hour),
            summary("y1", now - 20 * hour),
            summary("e1", now - 100 * hour)
        )
        val groups = HomeViewModel.groupByDay(chats, now)
        assertEquals(listOf(DayGroup.TODAY, DayGroup.YESTERDAY, DayGroup.EARLIER), groups.map { it.first })
        assertEquals(listOf("t1", "t2"), groups[0].second.map { it.id })
    }

    private fun summary(id: String, updated: Long) = ChatSummary(id, id, null, updated, "")
}
