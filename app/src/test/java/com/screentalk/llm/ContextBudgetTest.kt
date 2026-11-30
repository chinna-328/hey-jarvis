package com.screentalk.llm

import com.screentalk.llm.ContextBudget.Item
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBudgetTest {
    @Test
    fun latinTextIsAboutFourCharactersPerToken() {
        assertEquals(25, TokenEstimate.of("a".repeat(100)))
    }

    @Test
    fun indianScriptsCountHigher() {
        val hindi = "नमस्ते आप कैसे हैं" // 18 characters
        assertTrue(TokenEstimate.of(hindi) > TokenEstimate.of("a".repeat(hindi.length)))
        assertTrue(TokenEstimate.of("నమస్కారం") >= 6)
    }

    @Test
    fun imagesCountToo() {
        assertEquals(TokenEstimate.IMAGE_TOKENS + 1, TokenEstimate.of(Turn(Role.USER, "hi", listOf(ByteArray(1)))))
    }

    @Test
    fun nothingToFoldWhileUnderBudget() {
        val b = ContextBudget(historyTokens = 100, keepRecentExchanges = 1)
        assertNull(b.foldPoint(chat(4, tokens = 10), from = 0, summaryTokens = 0))
    }

    @Test
    fun foldKeepsTheLastExchangesAndCutsOnAQuestion() {
        val b = ContextBudget(historyTokens = 50, keepRecentExchanges = 2)
        val items = chat(5, tokens = 10) // 10 messages, 100 tokens
        val cut = b.foldPoint(items, from = 0, summaryTokens = 0)!!
        assertEquals(6, cut)
        assertTrue(items[cut].fromUser)
    }

    @Test
    fun alreadyFoldedPartAndSummaryAreAccountedFor() {
        val b = ContextBudget(historyTokens = 50, keepRecentExchanges = 1)
        val items = chat(5, tokens = 10)
        assertNull(b.foldPoint(items, from = 6, summaryTokens = 5)) // 40 + 5 left
        assertEquals(8, b.foldPoint(items, from = 6, summaryTokens = 20)) // 40 + 20 > 50
    }

    @Test
    fun neverCutsBehindTheCurrentFold() {
        val b = ContextBudget(historyTokens = 10, keepRecentExchanges = 3)
        assertNull(b.foldPoint(chat(5, tokens = 10), from = 6, summaryTokens = 0)) // only 2 exchanges left
    }

    @Test
    fun hardTrimDropsOldestTurnsAndStartsWithAQuestion() {
        val b = ContextBudget(hardCapTokens = 60)
        val turns = (0 until 6).map { Turn(if (it % 2 == 0) Role.USER else Role.ASSISTANT, "x".repeat(80)) } // 20 tokens each
        val kept = b.hardTrim(turns)
        assertEquals(Role.USER, kept.first().role)
        assertTrue(TokenEstimate.of(kept) <= 60)
        assertEquals(turns.last(), kept.last())
        assertEquals(turns, ContextBudget(hardCapTokens = 1_000).hardTrim(turns))
    }

    private fun chat(exchanges: Int, tokens: Int) = (0 until exchanges).flatMap { listOf(Item(true, tokens), Item(false, tokens)) }
}
