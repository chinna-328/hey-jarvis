package com.screentalk.agent

/** An element on screen the agent can act on, numbered for the AI. */
data class UiNode(val index: Int, val kind: Kind, val label: String, val isPassword: Boolean = false) {
    enum class Kind { BUTTON, FIELD, TEXT, LIST }
}

/** The current screen as the agent sees it. */
class ScreenView(val app: String, val packageName: String, val nodes: List<UiNode>, val jpeg: ByteArray?) {
    fun node(n: Int): UiNode? = nodes.firstOrNull { it.index == n }

    /** "[3] button: Send" lines for the AI. */
    fun listing(): String = nodes.joinToString("\n") { n ->
        val label = if (n.isPassword) "(password field)" else n.label.take(MAX_LABEL)
        "[${n.index}] ${n.kind.name.lowercase()}: $label"
    }

    private companion object {
        const val MAX_LABEL = 120
    }
}

/** What the agent can do on the real screen (the accessibility service), or a fake in tests. */
interface AgentScreen {
    suspend fun read(): ScreenView

    /** Performs [step]; false if it couldn't (element gone, not tappable…). */
    suspend fun perform(step: AgentStep, view: ScreenView): Boolean
}
