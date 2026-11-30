package com.screentalk.agent

/** Where the agent must stop and ask, or stop completely. */
object AgentSafety {
    /** Buttons that do something final: the user says yes first. */
    private val FINAL = Regex(
        """\b(send|pay|buy|order|place order|checkout|check out|delete|remove|confirm|post|publish|book|submit|transfer|""" +
            """subscribe|purchase|proceed to pay|share|bhejo|pampu)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Text that means a payment or login screen: the agent hands over to the user. */
    private val SENSITIVE = Regex(
        """\b(upi pin|enter pin|enter your pin|cvv|card number|net banking|netbanking|otp|one[- ]time password|password)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isFinal(label: String) = FINAL.containsMatchIn(label)

    /** A password field, or an input asking for a PIN, CVV, OTP… (message text mentioning "OTP" doesn't count). */
    fun isSensitiveScreen(view: ScreenView) = view.nodes.any {
        it.isPassword || (it.kind == UiNode.Kind.FIELD && SENSITIVE.containsMatchIn(it.label))
    }
}
