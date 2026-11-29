package com.screentalk.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceSpeakerTest {
    private fun run(chunks: List<String>): List<String> {
        val out = mutableListOf<String>()
        val s = SentenceSpeaker { out += it }
        var text = ""
        chunks.forEach {
            text += it
            s.update(text)
        }
        s.finish(text)
        return out
    }

    @Test
    fun speaksEachSentenceAsSoonAsItEnds() {
        val out = mutableListOf<String>()
        val s = SentenceSpeaker { out += it }
        s.update("It is 31 degrees")
        assertEquals(emptyList<String>(), out)
        s.update("It is 31 degrees in Delhi. Expect")
        assertEquals(listOf("It is 31 degrees in Delhi."), out)
        s.update("It is 31 degrees in Delhi. Expect rain at 3.5 pm tomorrow.")
        assertEquals(1, out.size) // last sentence not yet followed by space
        s.finish("It is 31 degrees in Delhi. Expect rain at 3.5 pm tomorrow.")
        assertEquals(listOf("It is 31 degrees in Delhi.", "Expect rain at 3.5 pm tomorrow."), out)
    }

    @Test
    fun cleansLinksAndNeverSpeaksActionTags() {
        val out = run(
            listOf(
                "Done! I set your alarm for 7 AM. ([clock.com](https://clock.com?utm_source=openai)) ",
                "<action>{\"type\":\"set_al",
                "arm\",\"hour\":7}</action>"
            )
        )
        assertEquals(listOf("Done!", "I set your alarm for 7 AM."), out)
    }

    @Test
    fun hindiDandaEndsSentences() {
        assertEquals(listOf("नमस्ते।", "आज मौसम अच्छा है।"), run(listOf("नमस्ते। आज मौसम ", "अच्छा है।")))
    }
}
