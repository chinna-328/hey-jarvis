package com.screentalk.actions

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsPartsTest {
    @Test
    fun shortTextsAreOnePart() {
        assertEquals(1, SmsParts.split("a".repeat(160)).size)
        assertEquals(1, SmsParts.split("I’m driving right now.").size)
        assertEquals(1, SmsParts.split("मैं गाड़ी चला रहा हूँ").size)
    }

    @Test
    fun longTextsSplitByEncoding() {
        assertEquals(listOf(153, 47), SmsParts.split("a".repeat(200)).map { it.length })
        assertEquals(listOf(67, 33), SmsParts.split("’".repeat(100)).map { it.length })
        val text = "నేను డ్రైవ్ చేస్తున్నాను. ".repeat(6)
        assertEquals(text, SmsParts.split(text).joinToString(""))
    }

    @Test
    fun emojiIsNotCutInHalf() {
        val text = "a".repeat(66) + "😀" + "b".repeat(10) // unicode: 67 per part
        val parts = SmsParts.split(text)
        assertEquals(text, parts.joinToString(""))
        assertEquals(66, parts[0].length)
    }
}
