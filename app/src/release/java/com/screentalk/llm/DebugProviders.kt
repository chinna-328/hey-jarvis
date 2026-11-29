package com.screentalk.llm

/** Release builds have no test providers. */
internal object DebugProviders {
    @Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant")
    fun override(apiKey: String): LlmProvider? = null
}
