package com.screentalk.llm

import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException as ClaudeRateLimit
import com.anthropic.errors.UnauthorizedException as ClaudeUnauthorized
import com.google.genai.errors.ApiException
import com.google.genai.errors.GenAiIOException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import com.openai.errors.RateLimitException as OpenAiRateLimit
import com.openai.errors.UnauthorizedException as OpenAiUnauthorized
import com.screentalk.R
import com.screentalk.core.AppLog
import com.screentalk.core.StringResolver
import java.io.IOException

private const val HTTP_BAD_REQUEST = 400
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404
private const val HTTP_TOO_MANY = 429
private val HTTP_BUSY = setOf(500, 502, 503, 529)
private const val DETAIL_MAX = 220

/** The provider's own error text (status + message), for diagnostics. Never includes the key. */
fun errorDetail(e: Throwable): String = when (e) {
    is AnthropicServiceException -> "HTTP ${e.statusCode()} · ${e.message?.take(DETAIL_MAX)}"
    is OpenAIServiceException -> "HTTP ${e.statusCode()} · ${e.message?.take(DETAIL_MAX)}"
    is ApiException -> "HTTP ${e.code()} ${e.status()} · ${e.message().take(DETAIL_MAX)}"
    else -> "${e.javaClass.simpleName}: ${e.message?.take(DETAIL_MAX)}"
}

/** Short, speakable message for a failed request. Also logs the real error (without the key). */
fun friendlyError(e: Throwable, strings: StringResolver): String {
    AppLog.w("AI request failed: ${errorDetail(e)}", e)
    return when (e) {
        is ClaudeUnauthorized, is ClaudeRateLimit, is AnthropicServiceException -> claudeMessage(e, strings)
        is OpenAiUnauthorized, is OpenAiRateLimit, is OpenAIServiceException -> openAiMessage(e, strings)
        is ApiException -> geminiMessage(e, strings)
        is AnthropicIoException, is OpenAIIoException, is GenAiIOException, is IOException -> strings.get(R.string.err_offline)
        else -> strings.get(R.string.err_generic, e.message?.take(DETAIL_MAX) ?: e.javaClass.simpleName)
    }
}

private fun claudeMessage(e: Throwable, strings: StringResolver): String = when {
    e is ClaudeUnauthorized -> strings.get(R.string.err_key_rejected, "Claude")
    e is ClaudeRateLimit -> strings.get(R.string.err_rate_limit, "Claude")
    e !is AnthropicServiceException -> strings.get(R.string.err_offline)
    e.statusCode() == HTTP_FORBIDDEN -> strings.get(R.string.err_model_forbidden, "Claude")
    e.statusCode() == HTTP_NOT_FOUND -> strings.get(R.string.err_model_not_found, "Claude")
    e.statusCode() in HTTP_BUSY -> strings.get(R.string.err_busy, "Claude")
    else -> strings.get(R.string.err_http, "Claude", e.statusCode())
}

private fun openAiMessage(e: Throwable, strings: StringResolver): String = when {
    e is OpenAiUnauthorized -> strings.get(R.string.err_key_rejected, "ChatGPT")
    e is OpenAiRateLimit -> strings.get(R.string.err_quota, "ChatGPT")
    e !is OpenAIServiceException -> strings.get(R.string.err_offline)
    e.statusCode() == HTTP_FORBIDDEN -> strings.get(R.string.err_model_forbidden, "ChatGPT")
    e.statusCode() == HTTP_NOT_FOUND -> strings.get(R.string.err_model_not_found, "ChatGPT")
    e.statusCode() in HTTP_BUSY -> strings.get(R.string.err_busy, "ChatGPT")
    else -> strings.get(R.string.err_http, "ChatGPT", e.statusCode())
}

private fun geminiMessage(e: ApiException, strings: StringResolver): String = when (e.code()) {
    HTTP_BAD_REQUEST ->
        if (e.message().contains("API key", ignoreCase = true)) {
            strings.get(R.string.err_key_rejected, "Gemini")
        } else {
            strings.get(R.string.err_bad_request, "Gemini")
        }

    HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> strings.get(R.string.err_key_rejected, "Gemini")

    HTTP_NOT_FOUND -> strings.get(R.string.err_model_not_found, "Gemini")

    HTTP_TOO_MANY -> strings.get(R.string.err_quota, "Gemini")

    else -> strings.get(R.string.err_http, "Gemini", e.code())
}
