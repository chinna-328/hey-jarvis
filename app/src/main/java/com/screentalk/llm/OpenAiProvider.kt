package com.screentalk.llm

import android.util.Base64
import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.models.responses.EasyInputMessage
import com.openai.models.responses.ResponseCreateParams
import com.openai.models.responses.ResponseInputContent
import com.openai.models.responses.ResponseInputImage
import com.openai.models.responses.ResponseInputItem
import com.openai.models.responses.ResponseInputText
import com.openai.models.responses.Tool
import com.openai.models.responses.WebSearchTool
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/** ChatGPT via the OpenAI Responses API (official SDK), streamed. */
class OpenAiProvider(apiKey: String, private val model: String, private val webSearch: Boolean) : LlmProvider {
    private val client: OpenAIClient = OpenAIOkHttpClient.builder().apiKey(apiKey).build()

    override suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer = withContext(Dispatchers.IO) {
        val job = coroutineContext[Job]
        val items = conversation(screen, history, question, photo).map { t ->
            val msg = EasyInputMessage.builder()
                .role(if (t.role == Role.USER) EasyInputMessage.Role.USER else EasyInputMessage.Role.ASSISTANT)
            if (t.images.isNotEmpty()) {
                msg.contentOfResponseInputMessageContentList(
                    t.images.map { img ->
                        ResponseInputContent.ofInputImage(
                            ResponseInputImage.builder()
                                .imageUrl("data:image/jpeg;base64," + Base64.encodeToString(img, Base64.NO_WRAP))
                                .detail(ResponseInputImage.Detail.AUTO).build()
                        )
                    } + ResponseInputContent.ofInputText(ResponseInputText.builder().text(t.text).build())
                )
            } else {
                msg.content(t.text)
            }
            ResponseInputItem.ofEasyInputMessage(msg.build())
        }

        val params = ResponseCreateParams.builder()
            .model(model)
            .instructions(ctx.system)
            .inputOfResponse(items)
            .maxOutputTokens(4000L)
            .apply {
                if (webSearch) addTool(Tool.ofWebSearch(WebSearchTool.builder().type(WebSearchTool.Type.WEB_SEARCH).build()))
            }
            .build()

        val text = StringBuilder()
        var usedWeb = false
        client.responses().createStreaming(params).use { s ->
            s.stream().forEach { ev ->
                if (job?.isActive == false) throw CancellationException()
                ev.outputTextDelta().ifPresent {
                    text.append(it.delta())
                    onText(text.toString())
                }
                if (ev.webSearchCallSearching().isPresent || ev.webSearchCallCompleted().isPresent) usedWeb = true
            }
        }
        Answer(text.toString().trim(), usedWeb)
    }
}
