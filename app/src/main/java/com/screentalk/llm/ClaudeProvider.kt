package com.screentalk.llm

import android.util.Base64
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaWebSearchTool20260209
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

class ClaudeProvider(apiKey: String, private val model: String, private val webSearch: Boolean) : LlmProvider {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder().apiKey(apiKey).build()

    override suspend fun stream(
        screen: ScreenSnapshot, history: List<Turn>, question: String, photo: ByteArray?,
        ctx: RequestContext, onText: (String) -> Unit,
    ): Answer = withContext(Dispatchers.IO) {
        val job = coroutineContext[Job]
        val b = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .system(ctx.system)

        // Low effort keeps spoken replies fast; server-side fallback answers if the model refuses.
        if (model in EFFORT_MODELS) b.outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
        if (model in FALLBACK_MODELS) b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
        if (webSearch) b.addTool(BetaWebSearchTool20260209.builder().maxUses(3L).build())

        conversation(screen, history, question, photo).forEach { t ->
            when {
                t.role == Role.ASSISTANT -> b.addAssistantMessage(t.text)
                t.images.isEmpty() -> b.addUserMessage(t.text)
                else -> b.addUserMessageOfContentBlockParams(t.images.map { img ->
                    BetaContentBlockParam.ofImage(
                        BetaImageBlockParam.builder().source(
                            BetaBase64ImageSource.builder()
                                .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                                .data(Base64.encodeToString(img, Base64.NO_WRAP))
                                .build()
                        ).build()
                    )
                } + BetaContentBlockParam.ofText(t.text))
            }
        }

        val text = StringBuilder()
        var usedWeb = false
        var rounds = 0
        while (true) {
            val acc = BetaMessageAccumulator.create()
            client.beta().messages().createStreaming(b.build()).use { s ->
                s.stream().forEach { ev ->
                    if (job?.isActive == false) throw CancellationException()
                    acc.accumulate(ev)
                    ev.contentBlockDelta().flatMap { it.delta().text() }.ifPresent {
                        text.append(it.text())
                        onText(text.toString())
                    }
                }
            }
            val msg = acc.message()
            usedWeb = usedWeb || msg.content().any { it.isServerToolUse() }
            val stop = msg.stopReason().orElse(null)
            if (stop == BetaStopReason.REFUSAL) return@withContext Answer("Sorry, I can't help with that.")
            // Server tools (web search) may pause a long turn; send it back to let Claude continue.
            if (stop == BetaStopReason.PAUSE_TURN && rounds++ < 3) { b.addMessage(msg); continue }
            break
        }
        Answer(text.toString().trim().ifEmpty { "Sorry, I didn't get an answer. Please try again." }, usedWeb)
    }

    private companion object {
        val EFFORT_MODELS = setOf(
            "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-sonnet-5",
            "claude-haiku-5-5", "claude-fable-5-2", "claude-fable-5-1", "claude-opus-4-8", "claude-opus-4-7",
        )
        val FALLBACK_MODELS = setOf(
            "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-fable-5-2", "claude-fable-5-1",
        )
    }
}
