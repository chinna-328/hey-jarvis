package com.screentalk.agent

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.screentalk.capture.ScreenCapture
import kotlinx.coroutines.delay

/**
 * The real screen for [ScreenAgent], through the accessibility service: lists the elements of the
 * app in front (Jarvis's own windows excluded) and taps, types and scrolls with node actions.
 */
class AccessibilityScreen(
    private val service: AccessibilityService,
    private val openApp: (String) -> Boolean
) : AgentScreen {
    private var handles: Map<Int, AccessibilityNodeInfo> = emptyMap()

    override suspend fun read(): ScreenView {
        val window = service.windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() != service.packageName }
            .sortedBy { !it.isActive }
            .firstOrNull()
        val root = window?.root
        val pkg = root?.packageName?.toString().orEmpty()
        val nodes = mutableListOf<UiNode>()
        val found = mutableMapOf<Int, AccessibilityNodeInfo>()
        if (root != null) collect(root, nodes, found, 0)
        handles = found
        val app = if (pkg.isEmpty()) "" else ScreenCapture.appLabel(service, pkg)
        return ScreenView(app, pkg, nodes, ScreenCapture.screenshot(service))
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<UiNode>, found: MutableMap<Int, AccessibilityNodeInfo>, depth: Int) {
        if (depth > MAX_DEPTH || out.size >= MAX_NODES) return
        if (node.isVisibleToUser) {
            val kind = kindOf(node)
            val label = label(node)
            if (kind != null && (label.isNotEmpty() || kind == UiNode.Kind.FIELD)) {
                val i = out.size
                out += UiNode(i, kind, label, node.isPassword)
                found[i] = node
            }
        }
        for (c in 0 until node.childCount) node.getChild(c)?.let { collect(it, out, found, depth + 1) }
    }

    private fun kindOf(node: AccessibilityNodeInfo): UiNode.Kind? = when {
        node.isEditable -> UiNode.Kind.FIELD
        node.isClickable || node.isCheckable -> UiNode.Kind.BUTTON
        node.isScrollable -> UiNode.Kind.LIST
        !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank() -> UiNode.Kind.TEXT
        else -> null
    }

    /** Text, description or hint; for an unlabeled button, its children's text. */
    private fun label(node: AccessibilityNodeInfo): String {
        val own = listOf(node.text, node.contentDescription, node.hintText).firstOrNull { !it.isNullOrBlank() }?.toString()
        if (own != null || !node.isClickable) return own?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
        val parts = (0 until minOf(node.childCount, MAX_CHILD_LABELS)).mapNotNull { i ->
            node.getChild(i)?.let { c -> (c.text ?: c.contentDescription)?.toString()?.takeIf { it.isNotBlank() } }
        }
        return parts.joinToString(" ").ifEmpty { node.viewIdResourceName?.substringAfterLast('/')?.replace('_', ' ').orEmpty() }
    }

    override suspend fun perform(step: AgentStep, view: ScreenView): Boolean = when (step) {
        is AgentStep.Tap -> handles[step.n]?.let(::click) == true

        is AgentStep.Type -> handles[step.n]?.let { type(it, step.text) } == true

        is AgentStep.Scroll -> scroll(step.down)

        AgentStep.Back -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

        is AgentStep.OpenApp -> openApp(step.name)

        AgentStep.Wait -> {
            delay(WAIT_MS)
            true
        }

        is AgentStep.Done, is AgentStep.Ask -> true
    }

    /** Clicks the node, or the nearest clickable parent (a row around a label). */
    private fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var hops = 0
        while (n != null && hops++ < MAX_PARENT_HOPS) {
            if (n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = n.parent
        }
        return false
    }

    private fun type(node: AccessibilityNodeInfo, text: String): Boolean {
        if (node.isPassword) return false // never type into password fields
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun scroll(down: Boolean): Boolean {
        val list = handles.values.filter { it.isScrollable }.maxByOrNull { n ->
            val r = android.graphics.Rect().also(n::getBoundsInScreen)
            r.width() * r.height()
        } ?: return false
        return list.performAction(if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }

    companion object {
        private const val MAX_DEPTH = 40
        private const val MAX_NODES = 150
        private const val MAX_CHILD_LABELS = 4
        private const val MAX_PARENT_HOPS = 5
        private const val WAIT_MS = 1_500L
        private const val SEND_POLL_MS = 400L
        private const val SEND_TIMEOUT_MS = 8_000L

        /**
         * Waits for [pkg]'s Send button (e.g. WhatsApp opened with the message filled in) and taps
         * it. Returns false if it never appeared.
         */
        suspend fun tapSend(service: AccessibilityService, pkg: String): Boolean {
            var waited = 0L
            while (waited < SEND_TIMEOUT_MS) {
                val root = service.windows.orEmpty().mapNotNull { it.root }.firstOrNull { it.packageName?.toString() == pkg }
                val send = root?.findAccessibilityNodeInfosByViewId("$pkg:id/send")?.firstOrNull()
                    ?: root?.let { findByDescription(it, "Send") }
                if (send != null && send.isVisibleToUser && send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                delay(SEND_POLL_MS)
                waited += SEND_POLL_MS
            }
            return false
        }

        private fun findByDescription(node: AccessibilityNodeInfo, desc: String, depth: Int = 0): AccessibilityNodeInfo? {
            if (depth > MAX_DEPTH) return null
            if (node.isClickable && node.contentDescription?.toString().equals(desc, ignoreCase = true)) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { c -> findByDescription(c, desc, depth + 1)?.let { return it } }
            return null
        }
    }
}
