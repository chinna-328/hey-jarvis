package com.screentalk.agent

import org.json.JSONException
import org.json.JSONObject

/** One thing the screen agent does, chosen by the AI each turn. */
sealed interface AgentStep {
    data class Tap(val n: Int) : AgentStep
    data class Type(val n: Int, val text: String) : AgentStep
    data class Scroll(val down: Boolean) : AgentStep
    data object Back : AgentStep
    data class OpenApp(val name: String) : AgentStep
    data object Wait : AgentStep
    data class Done(val summary: String) : AgentStep
    data class Ask(val question: String) : AgentStep
}

/** Reads the `<step>{json}</step>` tag from the AI's reply. */
object AgentStepParser {
    private val TAG = Regex("""<step>\s*(\{.*?\})\s*</step>""", RegexOption.DOT_MATCHES_ALL)

    fun parse(reply: String): AgentStep? = TAG.find(reply)?.let { m ->
        try {
            step(JSONObject(m.groupValues[1]))
        } catch (_: JSONException) {
            null
        }
    }

    private fun step(o: JSONObject): AgentStep? {
        val n = o.optInt("n", -1)
        val text = o.optString("text", "")
        return when (o.optString("do").lowercase()) {
            "tap" -> AgentStep.Tap(n).takeIf { n >= 0 }
            "type" -> AgentStep.Type(n, text).takeIf { n >= 0 }
            "scroll" -> AgentStep.Scroll(o.optString("dir", "down").lowercase() != "up")
            "back" -> AgentStep.Back
            "open_app" -> o.optString("name").takeIf { it.isNotBlank() }?.let(AgentStep::OpenApp)
            "wait" -> AgentStep.Wait
            "done" -> AgentStep.Done(o.optString("summary", text))
            "ask" -> AgentStep.Ask(o.optString("question", text)).takeIf { it.question.isNotBlank() }
            else -> null
        }
    }
}
