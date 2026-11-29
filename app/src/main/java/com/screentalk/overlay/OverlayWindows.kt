package com.screentalk.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import androidx.compose.runtime.Composable
import com.screentalk.core.dp

/**
 * The three overlay windows Jarvis draws over other apps — the floating button, the small voice
 * card and the chat sheet — and their visibility rules. Only positions and visibility live here;
 * what they show comes from the Compose content passed in.
 */
class OverlayWindows(private val context: Context, private val owner: OverlayOwner) {
    private val wm = context.getSystemService(WindowManager::class.java)

    private var bubble: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var card: View? = null
    private var sheet: View? = null

    /** Hidden while the assistant session or Jarvis's own app is showing. */
    var suppressed = false
        set(value) {
            field = value
            updateBubble()
        }

    var ownAppInFront = false
        set(value) {
            field = value
            updateBubble()
        }

    val sheetShown get() = sheet != null
    val cardShown get() = card != null

    fun showBubble(content: @Composable () -> Unit) {
        val size = context.dp(BUBBLE_DP)
        val bounds = wm.currentWindowMetrics.bounds
        bubbleParams = params(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            .apply {
                gravity = Gravity.TOP or Gravity.START
                x = bounds.width() - size - context.dp(EDGE_DP)
                y = (bounds.height() * BUBBLE_START_Y).toInt()
            }
        val view = ComposeWindow(context, owner, content = content)
        wm.addView(view, bubbleParams)
        bubble = view
    }

    fun moveBubble(dx: Float, dy: Float) {
        val v = bubble ?: return
        bubbleParams.x += dx.toInt()
        bubbleParams.y += dy.toInt()
        wm.updateViewLayout(v, bubbleParams)
    }

    /** Spring the bubble to the nearest screen edge. */
    fun snapBubble() {
        val v = bubble ?: return
        val width = wm.currentWindowMetrics.bounds.width()
        val size = bubbleParams.width
        val target = if (bubbleParams.x + size / 2 < width / 2) -context.dp(EDGE_DP) else width - size + context.dp(EDGE_DP)
        ValueAnimator.ofInt(bubbleParams.x, target).apply {
            duration = SNAP_MS
            interpolator = OvershootInterpolator(SNAP_OVERSHOOT)
            addUpdateListener {
                bubbleParams.x = it.animatedValue as Int
                if (v.isAttachedToWindow) wm.updateViewLayout(v, bubbleParams)
            }
            start()
        }
    }

    fun showCard(content: @Composable () -> Unit) {
        if (card != null) return
        val lp = params(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        ).apply { gravity = Gravity.BOTTOM }
        card = ComposeWindow(context, owner, content = content).also { wm.addView(it, lp) }
    }

    fun removeCard() {
        card?.let(::remove)
        card = null
    }

    fun showSheet(onBack: () -> Unit, content: @Composable () -> Unit) {
        if (sheet != null) {
            sheet?.visibility = View.VISIBLE
            updateBubble()
            return
        }
        val lp = params(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        )
            .apply {
                gravity = Gravity.BOTTOM
                @Suppress("DEPRECATION") // still the way to resize overlay windows for the keyboard
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) blurBehindRadius = context.dp(BLUR_DP)
            }
        sheet = ComposeWindow(context, owner, onBack = onBack, content = content).also { wm.addView(it, lp) }
        updateBubble()
    }

    fun removeSheet() {
        sheet?.let(::remove)
        sheet = null
        updateBubble()
    }

    /** Temporarily hide the sheet (e.g. while the camera is open). */
    fun setSheetHidden(hidden: Boolean) {
        sheet?.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    /** Hide everything for a moment (so it isn't in a screenshot), or show it again. */
    fun setAllVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.INVISIBLE
        card?.visibility = v
        sheet?.visibility = v
        if (visible) updateBubble() else bubble?.visibility = View.INVISIBLE
    }

    fun removeAll() {
        listOfNotNull(bubble, card, sheet).forEach(::remove)
        bubble = null
        card = null
        sheet = null
    }

    private fun updateBubble() {
        bubble?.visibility = if (suppressed || ownAppInFront || sheet != null) View.GONE else View.VISIBLE
    }

    private fun remove(view: View) {
        if (view.isAttachedToWindow) wm.removeView(view)
    }

    private fun params(width: Int, height: Int, flags: Int) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT
    )

    private companion object {
        const val BUBBLE_DP = 68
        const val EDGE_DP = 4
        const val BLUR_DP = 18
        const val BUBBLE_START_Y = 0.45f
        const val SNAP_MS = 380L
        const val SNAP_OVERSHOOT = 1.2f
    }
}
