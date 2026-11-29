package com.screentalk.llm

import com.screentalk.data.settings.Provider
import com.screentalk.data.settings.SettingsRepository

/** Supplies the AI provider to use for the next request. */
fun interface ProviderSource {
    /** The provider for the selected AI, or null when no API key is set. */
    fun current(): LlmProvider?
}

/** Creates the [LlmProvider] for the current settings, reusing it while settings are unchanged. */
class LlmProviderFactory(private val settings: SettingsRepository) : ProviderSource {
    private var cachedId: String? = null
    private var cached: LlmProvider? = null

    @Synchronized
    override fun current(): LlmProvider? {
        val key = settings.activeKey()
        if (key.isBlank()) return null
        val id = "${settings.provider}|${settings.activeModel()}|${settings.webSearch}|${key.hashCode()}"
        if (id != cachedId || cached == null) {
            cached = create(settings.provider, key, settings.activeModel(), settings.webSearch)
            cachedId = id
        }
        return cached
    }

    /** A fresh provider for [provider] (used by the connection test). */
    fun create(provider: Provider, key: String, model: String, webSearch: Boolean): LlmProvider =
        DebugProviders.override(key) ?: when (provider) {
            Provider.CLAUDE -> ClaudeProvider(key, model, webSearch)
            Provider.GEMINI -> GeminiProvider(key, model, webSearch)
            Provider.OPENAI -> OpenAiProvider(key, model, webSearch)
        }
}
