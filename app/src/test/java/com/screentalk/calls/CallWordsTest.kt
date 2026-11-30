package com.screentalk.calls

import org.junit.Assert.assertEquals
import org.junit.Test

class CallWordsTest {
    @Test
    fun understandsAnswers() {
        mapOf(
            "answer" to CallAnswer.ANSWER,
            "pick it up" to CallAnswer.ANSWER,
            "haan uthao" to CallAnswer.ANSWER,
            "reject" to CallAnswer.REJECT,
            "no cut it" to CallAnswer.REJECT,
            "vaddu" to CallAnswer.REJECT,
            "tell them I'm busy" to CallAnswer.BUSY,
            "baad mein" to CallAnswer.BUSY,
            "" to null,
            "hmm" to null
        ).forEach { (said, expected) -> assertEquals(said, expected, CallWords.parse(said)) }
    }
}
