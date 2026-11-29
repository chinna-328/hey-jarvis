package com.screentalk.actions

/** Result of a phone action, shown under the reply (and spoken if it failed). */
data class ActionResult(val ok: Boolean, val message: String)

/** Carries out [PhoneAction]s. */
fun interface ActionExecutor {
    fun run(action: PhoneAction): ActionResult
}
