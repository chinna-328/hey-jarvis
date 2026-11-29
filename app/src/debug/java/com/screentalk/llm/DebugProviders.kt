package com.screentalk.llm

/** Debug builds: the key "test-fake-stream" selects [FakeProvider] for testing without an API key. */
internal object DebugProviders {
    const val FAKE_KEY = "test-fake-stream"

    fun override(apiKey: String): LlmProvider? = if (apiKey == FAKE_KEY) FakeProvider() else null
}
