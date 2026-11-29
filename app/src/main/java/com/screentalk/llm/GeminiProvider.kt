package com.screentalk.llm

import com.google.genai.Client
import com.google.genai.types.Content
import com.google.genai.types.GenerateContentConfig
import com.google.genai.types.GoogleSearch
import com.google.genai.types.Part
import com.google.genai.types.Tool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class GeminiProvider(apiKey: String, private val model: String, private val webSearch: Boolean) : LlmProvider {
    private val client: Client = Client.builder().apiKey(apiKey).build()

    override suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer = withContext(Dispatchers.IO) {
        val config = GenerateContentConfig.builder()
            .systemInstruction(Content.fromParts(Part.fromText(ctx.system)))
            .apply { if (webSearch) tools(Tool.builder().googleSearch(GoogleSearch.builder()).build()) }
            .build()
        val contents = conversation(screen, history, question, photo).map { t ->
            Content.builder()
                .role(if (t.role == Role.USER) "user" else "model")
                .parts(t.images.map { Part.fromBytes(it, "image/jpeg") } + Part.fromText(t.text))
                .build()
        }
        val text = StringBuilder()
        var usedWeb = false
        client.models.generateContentStream(model, contents, config).use { rs ->
            for (chunk in rs) {
                ensureActive()
                chunk.text()?.let {
                    if (it.isNotEmpty()) {
                        text.append(it)
                        onText(text.toString())
                    }
                }
                if (!usedWeb) {
                    usedWeb = chunk.candidates().orElse(emptyList()).any { c ->
                        c.groundingMetadata().flatMap { it.webSearchQueries() }.map { it.isNotEmpty() }.orElse(false)
                    }
                }
            }
        }
        Answer(text.toString().trim(), usedWeb)
    }
}
