package com.screentalk.actions

/**
 * Result of a phone action, shown under the reply (and spoken if it failed). [retryWithAi]: the
 * offline rules probably misheard (no such app or contact), so the AI should get the request.
 */
data class ActionResult(val ok: Boolean, val message: String, val retryWithAi: Boolean = false)

/** Carries out [PhoneAction]s. */
fun interface ActionExecutor {
    fun run(action: PhoneAction): ActionResult
}
