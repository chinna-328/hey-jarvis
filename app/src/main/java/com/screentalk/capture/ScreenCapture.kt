package com.screentalk.capture

import android.accessibilityservice.AccessibilityService
import android.app.assist.AssistStructure
import android.content.Context
import android.graphics.Bitmap
import android.view.Display
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.screentalk.core.AppLog
import com.screentalk.core.appInfoOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** What's on screen as text, plus the app in front. [passwordVisible]: a password field is showing. */
class ScreenText(val appName: String?, val packageName: String, val text: String, val passwordVisible: Boolean = false)

/** Reads the current screen through the accessibility service (text tree and screenshot). */
object ScreenCapture {
    private const val MAX_DEPTH = 60

    /** Text of every visible window except Jarvis's own; the focused app first. */
    fun readText(service: AccessibilityService): ScreenText {
        val out = TextCollector()
        val windows = visibleWindows(service)
        val app = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root?.packageName?.toString()
        windows.forEach { w ->
            val root = w.root
            if (root != null && !out.full) {
                out.header(w.title?.toString() ?: appLabel(service, root.packageName?.toString().orEmpty()))
                walk(root, out, 0)
            }
        }
        val pkg = app ?: foregroundPackage(service)
        return ScreenText(pkg?.let { appLabel(service, it) }, pkg.orEmpty(), out.toString(), out.sawPassword)
    }

    /** Package of the app in front, ignoring Jarvis's own windows. */
    fun foregroundPackage(service: AccessibilityService): String? =
        visibleWindows(service).firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root?.packageName?.toString()
            ?: service.rootInActiveWindow?.packageName?.toString()?.takeIf { it != service.packageName }

    /** True when one of Jarvis's own app screens is visible (overlays don't count). */
    fun ownAppVisible(service: AccessibilityService): Boolean = windows(service).any {
        it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == service.packageName
    }

    /** Text from the assistant API's view structure (used by the digital-assistant mode). */
    fun readStructure(structure: AssistStructure, out: TextCollector) {
        for (i in 0 until structure.windowNodeCount) {
            val w = structure.getWindowNodeAt(i)
            w.title?.let { out.header(it.toString()) }
            walkView(w.rootViewNode, out, 0)
        }
    }

    fun appLabel(context: Context, pkg: String): String {
        val pm = context.packageManager
        return pm.appInfoOrNull(pkg)?.let { pm.getApplicationLabel(it).toString() } ?: pkg
    }

    /** Screenshot of the default display as a JPEG, or null if blocked (e.g. FLAG_SECURE apps). */
    suspend fun screenshot(service: AccessibilityService): ByteArray? = suspendCancellableCoroutine { cont ->
        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            service.mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val jpeg = result.hardwareBuffer.use { hb ->
                        Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    }?.let(Jpeg::encode)
                    if (cont.isActive) cont.resume(jpeg)
                }

                override fun onFailure(errorCode: Int) {
                    AppLog.d("Screenshot unavailable ($errorCode)")
                    if (cont.isActive) cont.resume(null)
                }
            }
        )
    }

    private fun windows(service: AccessibilityService): List<AccessibilityWindowInfo> = service.windows.orEmpty()

    /** Windows worth reading, focused app first; skips overlays, the keyboard and Jarvis itself. */
    private fun visibleWindows(service: AccessibilityService) = windows(service)
        .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        .filter { it.root?.packageName?.toString() != service.packageName }
        .sortedWith(compareBy({ !it.isActive }, { it.type != AccessibilityWindowInfo.TYPE_APPLICATION }))

    private fun walk(node: AccessibilityNodeInfo, out: TextCollector, depth: Int) {
        if (depth > MAX_DEPTH || out.full) return
        if (node.isPassword) {
            out.passwordField()
        } else if (node.isVisibleToUser) {
            addNodeText(out, node.text, node.contentDescription, node.hintText)
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, out, depth + 1) }
    }

    private fun walkView(node: AssistStructure.ViewNode, out: TextCollector, depth: Int) {
        if (depth > MAX_DEPTH || out.full || node.visibility != View.VISIBLE) return
        if (PasswordFields.isPassword(node)) out.passwordField() else addNodeText(out, node.text, node.contentDescription, node.hint)
        for (i in 0 until node.childCount) walkView(node.getChildAt(i), out, depth + 1)
    }

    private fun addNodeText(out: TextCollector, text: CharSequence?, description: CharSequence?, hint: CharSequence?) {
        out.add(text)
        if (description != null && description.toString() != text?.toString()) out.add(description)
        if (text.isNullOrEmpty()) out.add(hint)
    }
}
