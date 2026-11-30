package com.screentalk.capture

import android.app.assist.AssistStructure
import android.text.InputType

/** Recognizes password fields in the assistant API's view structure (their text is never read). */
internal object PasswordFields {
    private val PASSWORD_VARIATIONS = setOf(
        InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
    )

    fun isPassword(node: AssistStructure.ViewNode): Boolean {
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        val passwordType = node.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            variation in PASSWORD_VARIATIONS
        return passwordType || node.autofillHints?.any { it.contains("password", ignoreCase = true) } == true
    }
}
