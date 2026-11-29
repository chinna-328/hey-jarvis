package com.screentalk

import android.accessibilityservice.AccessibilityService
import android.app.assist.AssistStructure
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.view.Display
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/** Collects screen text lines, skipping blanks and immediate repeats, up to a size limit. */
class TextCollector(private val limit: Int = 40_000) {
    private val sb = StringBuilder()
    private var last: String? = null
    val full get() = sb.length >= limit

    fun add(raw: CharSequence?) {
        val line = raw?.toString()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (line.isEmpty() || line == last || full) return
        last = line
        sb.append(line).append('\n')
    }

    fun header(title: String) {
        if (!full) sb.append("--- ").append(title).append(" ---\n")
        last = null
    }

    override fun toString() = sb.toString().trim()
}

object ScreenCapture {

    class ScreenText(val appName: String, val packageName: String, val text: String)

    /** Text of every visible window except our own overlays; the focused app first. */
    fun readText(service: AccessibilityService): ScreenText {
        val out = TextCollector()
        val windows = runCatching { service.windows }.getOrDefault(emptyList())
            .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            .sortedWith(compareBy({ !it.isActive }, { it.type != AccessibilityWindowInfo.TYPE_APPLICATION }))

        var appName: String? = null
        var appPkg: String? = null
        for (w in windows) {
            val root = w.root ?: continue
            val pkg = root.packageName?.toString()
            if (pkg == service.packageName) continue
            if (appName == null && w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                appName = pkg?.let { appLabel(service, it) }
                appPkg = pkg
            }
            out.header(w.title?.toString() ?: pkg?.let { appLabel(service, it) } ?: "window")
            walk(root, out, 0)
            if (out.full) break
        }
        if (appName == null) {
            appPkg = foregroundPackage(service)
            appName = appPkg?.let { appLabel(service, it) }
        }
        return ScreenText(appName ?: "this app", appPkg.orEmpty(), out.toString())
    }

    /** Package of the app in front, ignoring our own windows. */
    fun foregroundPackage(service: AccessibilityService): String? =
        runCatching { service.windows }.getOrDefault(emptyList())
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedBy { !it.isActive }
            .firstNotNullOfOrNull { w ->
                w.root?.packageName?.toString()?.takeIf { it != service.packageName }
            }
            ?: service.rootInActiveWindow?.packageName?.toString()?.takeIf { it != service.packageName }


    private fun walk(node: AccessibilityNodeInfo, out: TextCollector, depth: Int) {
        if (depth > 60 || out.full) return
        if (node.isVisibleToUser) {
            val text = node.text
            out.add(text)
            val desc = node.contentDescription
            if (desc != null && desc.toString() != text?.toString()) out.add(desc)
            if (text.isNullOrEmpty()) out.add(node.hintText)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, out, depth + 1)
        }
    }

    /** Text from the assistant API's view structure (used by the digital-assistant mode). */
    fun readStructure(structure: AssistStructure, out: TextCollector) {
        for (i in 0 until structure.windowNodeCount) {
            val w = structure.getWindowNodeAt(i)
            w.title?.let { out.header(it.toString()) }
            walkView(w.rootViewNode, out, 0)
        }
    }

    private fun walkView(node: AssistStructure.ViewNode, out: TextCollector, depth: Int) {
        if (depth > 60 || out.full || node.visibility != View.VISIBLE) return
        val text = node.text
        out.add(text)
        val desc = node.contentDescription
        if (desc != null && desc.toString() != text?.toString()) out.add(desc)
        if (text.isNullOrEmpty()) out.add(node.hint)
        for (i in 0 until node.childCount) walkView(node.getChildAt(i), out, depth + 1)
    }

    fun appLabel(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
    }.getOrDefault(pkg)

    /** Screenshot of the default display as a JPEG, or null if blocked (e.g. FLAG_SECURE apps). */
    suspend fun screenshot(service: AccessibilityService): ByteArray? = suspendCancellableCoroutine { cont ->
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val jpeg = runCatching {
                            result.hardwareBuffer.use { hb ->
                                Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                                    ?.copy(Bitmap.Config.ARGB_8888, false)
                            }?.let { toJpeg(it) }
                        }.getOrNull()
                        if (cont.isActive) cont.resume(jpeg)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    /** Downscale so the long side is at most 1280px and encode as JPEG. */
    fun toJpeg(src: Bitmap): ByteArray {
        val maxSide = 1280
        val scale = maxSide.toFloat() / maxOf(src.width, src.height)
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true)
        } else src
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        return ByteArrayOutputStream().also { soft.compress(Bitmap.CompressFormat.JPEG, 75, it) }.toByteArray()
    }
}
