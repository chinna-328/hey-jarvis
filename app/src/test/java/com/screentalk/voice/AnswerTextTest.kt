package com.screentalk.voice

import com.screentalk.llm.AnswerText
import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerTextTest {
    @Test
    fun removesOpenAiCitationLinks() {
        assertEquals(
            "It's 31°C and sunny in Delhi today.",
            AnswerText.clean(
                "It's 31°C and sunny in Delhi today. ([weather.com](https://weather.com/en-IN/weather/today/l/Delhi?utm_source=openai))"
            )
        )
        assertEquals(
            "India won the match by 5 wickets.",
            AnswerText.clean(
                "India won the match by 5 wickets (" +
                    "[espn.in](https://www.espn.in/x?utm_source=openai), [bbc.com](https://bbc.com/y?utm_source=openai))."
            )
        )
    }

    @Test
    fun keepsLinkTextButDropsUrl() {
        assertEquals(
            "See the Reuters report for details.",
            AnswerText.clean("See the [Reuters report](https://www.reuters.com/abc) for details.")
        )
    }

    @Test
    fun removesBareUrlsFootnotesAndMarkdown() {
        assertEquals("Prices rose 2% this week.", AnswerText.clean("Prices rose **2%** this week [1][2]. https://example.com/news"))
        assertEquals("The answer is 42.", AnswerText.clean("The answer is 42【3†source】."))
    }

    @Test
    fun leavesNormalTextAlone() {
        val t = "The capital of France is Paris. It has about 2 million people (in the city itself)."
        assertEquals(t, AnswerText.clean(t))
    }
}
