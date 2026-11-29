package com.screentalk.llm

import android.util.Base64
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaWebSearchTool20260209
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/** Claude via the Messages API (beta): streaming, optional web search, refusal fallback. */
class ClaudeProvider(apiKey: String, private val model: String, private val webSearch: Boolean) : LlmProvider {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder().apiKey(apiKey).build()

    override suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer = withContext(Dispatchers.IO) {
        val job = coroutineContext[Job]
        val params = baseParams(ctx)
        conversation(screen, history, question, photo).forEach { params.addTurn(it) }

        val text = StringBuilder()
        var usedWeb = false
        var continuations = 0
        do {
            val msg = streamOnce(params, job, text, onText)
            usedWeb = usedWeb || msg.content().any { it.isServerToolUse() }
            val stop = msg.stopReason().orElse(null)
            if (stop == BetaStopReason.REFUSAL) return@withContext Answer("", refused = true)
            // Server tools (web search) may pause a long turn; send it back to let Claude continue.
            val resume = stop == BetaStopReason.PAUSE_TURN && continuations++ < MAX_CONTINUATIONS
            if (resume) params.addMessage(msg)
        } while (resume)
        Answer(text.toString().trim(), usedWeb)
    }

    private fun baseParams(ctx: RequestContext): MessageCreateParams.Builder {
        val b = MessageCreateParams.builder().model(model).maxTokens(MAX_TOKENS).system(ctx.system)
        // Low effort keeps spoken replies fast; server-side fallback answers if the model refuses.
        if (model in EFFORT_MODELS) b.outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
        if (model in FALLBACK_MODELS) b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
        if (webSearch) b.addTool(BetaWebSearchTool20260209.builder().maxUses(MAX_SEARCHES).build())
        return b
    }

    private fun MessageCreateParams.Builder.addTurn(t: Turn) {
        when {
            t.role == Role.ASSISTANT -> addAssistantMessage(t.text)
            t.images.isEmpty() -> addUserMessage(t.text)
            else -> addUserMessageOfContentBlockParams(t.images.map(::imageBlock) + BetaContentBlockParam.ofText(t.text))
        }
    }

    private fun imageBlock(jpeg: ByteArray) = BetaContentBlockParam.ofImage(
        BetaImageBlockParam.builder().source(
            BetaBase64ImageSource.builder()
                .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                .data(Base64.encodeToString(jpeg, Base64.NO_WRAP))
                .build()
        ).build()
    )

    /** One streamed request; appends text deltas to [text] and returns the complete message. */
    private fun streamOnce(params: MessageCreateParams.Builder, job: Job?, text: StringBuilder, onText: (String) -> Unit): BetaMessage {
        val acc = BetaMessageAccumulator.create()
        client.beta().messages().createStreaming(params.build()).use { s ->
            s.stream().forEach { ev ->
                if (job?.isActive == false) throw CancellationException()
                acc.accumulate(ev)
                ev.contentBlockDelta().flatMap { it.delta().text() }.ifPresent {
                    text.append(it.text())
                    onText(text.toString())
                }
            }
        }
        return acc.message()
    }

    private companion object {
        const val MAX_TOKENS = 16_000L
        const val MAX_SEARCHES = 3L
        const val MAX_CONTINUATIONS = 3
        val EFFORT_MODELS = setOf(
            "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-sonnet-5",
            "claude-haiku-5-5", "claude-fable-5-2", "claude-fable-5-1", "claude-opus-4-8", "claude-opus-4-7"
        )
        val FALLBACK_MODELS = setOf("claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-fable-5-2", "claude-fable-5-1")
    }
}
