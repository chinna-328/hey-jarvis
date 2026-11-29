package com.screentalk.llm

import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.google.genai.errors.ApiException
import com.google.genai.errors.GenAiIOException
import java.io.IOException

/** The provider's own error text (status + message), for diagnostics. Never includes the key. */
fun errorDetail(e: Throwable): String = when (e) {
    is AnthropicServiceException -> "HTTP ${e.statusCode()} · ${e.message?.take(220)}"
    is com.openai.errors.OpenAIServiceException -> "HTTP ${e.statusCode()} · ${e.message?.take(220)}"
    is ApiException -> "HTTP ${e.code()} ${e.status()} · ${e.message().take(220)}"
    else -> "${e.javaClass.simpleName}: ${e.message?.take(220)}"
}

/** Short, speakable message for a failed request. Also logs the real error (without the key). */
fun friendlyError(e: Throwable): String {
    android.util.Log.w("Jarvis", "AI request failed: ${errorDetail(e)}", e)
    return friendlyMessage(e)
}

private fun friendlyMessage(e: Throwable): String = when (e) {
    is com.openai.errors.UnauthorizedException -> "Your ChatGPT API key was rejected. Check it in Jarvis settings."
    is com.openai.errors.RateLimitException -> "ChatGPT rate limit or quota reached. Check your OpenAI billing, or wait a moment."
    is com.openai.errors.OpenAIServiceException -> when (e.statusCode()) {
        403 -> "Your ChatGPT API key isn't allowed to use this model."
        404 -> "That ChatGPT model name wasn't found. Check it in settings."
        500, 502, 503 -> "ChatGPT is busy right now. Try again in a moment."
        else -> "ChatGPT error ${e.statusCode()}. Try again."
    }
    is com.openai.errors.OpenAIIoException -> "I couldn't reach the internet. Check your connection."
    is UnauthorizedException -> "Your Claude API key was rejected. Check it in Jarvis settings."
    is RateLimitException -> "Too many requests right now. Wait a moment and try again."
    is AnthropicServiceException -> when (e.statusCode()) {
        403 -> "Your Claude API key isn't allowed to use this model."
        404 -> "That Claude model name wasn't found. Check it in settings."
        529, 500, 502, 503 -> "Claude is busy right now. Try again in a moment."
        else -> "Claude error ${e.statusCode()}. Try again."
    }
    is ApiException -> when (e.code()) {
        400 -> if (e.message().contains("API key", ignoreCase = true))
            "Your Gemini API key was rejected. Check it in Jarvis settings."
        else "Gemini couldn't handle that request."
        401, 403 -> "Your Gemini API key was rejected. Check it in Jarvis settings."
        404 -> "That Gemini model name wasn't found. Check it in settings."
        429 -> "Gemini rate limit or quota reached. Wait a moment and try again."
        else -> "Gemini error ${e.code()}. Try again."
    }
    is AnthropicIoException, is GenAiIOException, is IOException ->
        "I couldn't reach the internet. Check your connection."
    else -> "Something went wrong: ${e.message?.take(120) ?: e.javaClass.simpleName}"
}
