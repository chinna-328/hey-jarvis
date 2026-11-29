package com.screentalk.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Debug builds only: streams a canned reply (with an action) for testing without an API key. */
class FakeProvider : LlmProvider {
    override suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer = withContext(Dispatchers.IO) {
        val reply = "Sure! I've set an alarm for 7 AM tomorrow. It will ring with the label Wake up. " +
            "([clock.example](https://clock.example/a?utm_source=openai)) " +
            "<action>{\"type\":\"set_alarm\",\"hour\":7,\"minute\":0,\"label\":\"Wake up\"}</action>"
        val sb = StringBuilder()
        reply.split(" ").forEach { w ->
            delay(70)
            sb.append(w).append(' ')
            onText(sb.toString())
        }
        Answer(sb.toString().trim(), usedWeb = true)
    }
}
