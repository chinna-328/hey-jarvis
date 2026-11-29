package com.screentalk

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.OvershootInterpolator
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.ui.ChatSheet
import com.screentalk.ui.ComposeWindow
import com.screentalk.ui.JarvisState
import com.screentalk.ui.OverlayOwner
import com.screentalk.ui.Phase
import com.screentalk.ui.FloatingButton
import com.screentalk.ui.VoiceIndicator
import com.screentalk.wake.WakeWordService
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Jarvis's overlays over every app:
 * - Reactor bubble: tap = chat sheet (continues a recent conversation on the same app), long-press = talk.
 * - "Hey Jarvis" ([onWakeWord]) / long-press: voice conversation with the compact HUD.
 * The screen is captured as context each time a conversation starts.
 */
class ScreenReaderService : AccessibilityService() {
    private val scope = MainScope()
    private val owner = OverlayOwner()
    private lateinit var wm: WindowManager
    private lateinit var voice: VoiceIO
    private lateinit var controller: ChatController
    private lateinit var settings: SettingsStore
    private val state = JarvisState()

    private var bubble: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var hud: View? = null
    private var sheet: View? = null
    private var hudRemoval: Job? = null
    private var capturing = false
    private var suppressed = false
    private var ownAppInFront = false

    companion object {
        /** The running service, used by the assistant mode and the wake-word service. */
        var instance: ScreenReaderService? = null
            private set

        private const val CONTINUE_WINDOW_MS = 5 * 60_000L
    }

    override fun onServiceConnected() {
        wm = getSystemService(WindowManager::class.java)
        settings = SettingsStore(this)
        voice = VoiceIO(this)
        controller = ChatController(this, state, voice, scope, openSettings = {
            hideSheet()
            openApp(settings = true)
        })
        controller.onPhaseChange = { onPhase(it) }
        showBubble()
        instance = this

        // Bring "Hey Jarvis" back after a reboot or app update.
        if (settings.wakeEnabled && !WakeWordService.isRunning) WakeWordService.start(this)
    }

    // ---- entry points -------------------------------------------------------------------------

    /** "Hey Jarvis" was heard: read the screen, chime, and talk by voice. */
    fun onWakeWord() = startVoice(fromWake = true)

    /** Hide the bubble (and close our windows) while the assistant session is showing. */
    fun setSuppressed(on: Boolean) {
        suppressed = on
        if (on) { controller.stop(); hideSheet(); hideHud(now = true) }
        updateBubbleVisibility()
    }

    /** Read the current screen (text + screenshot) without touching our own UI. */
    suspend fun captureNow(): ScreenSnapshot {
        val t = ScreenCapture.readText(this)
        return ScreenSnapshot(t.appName, t.text, ScreenCapture.screenshot(this), t.packageName)
    }

    private fun startVoice(fromWake: Boolean) {
        if (capturing || suppressed) {
            if (fromWake) WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
            return
        }
        WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, true)
        if (sheet != null) { controller.micPressed(); return } // chat is open: just listen there
        capturing = true
        scope.launch {
            try {
                controller.stop(notify = false)
                setOverlaysVisible(false)
                delay(250) // keep our windows out of the screenshot
                val snap = captureNow()
                setOverlaysVisible(true)
                if (settings.showVoiceHud) showHud()
                chime()
                delay(180)
                controller.start(snap)
            } finally {
                capturing = false
            }
        }
    }

    /** Tap: open the chat. Continue a recent conversation on the same app, else read the screen fresh. */
    private fun onBubbleTap() {
        if (capturing) return
        val recent = System.currentTimeMillis() - controller.lastActive < CONTINUE_WINDOW_MS
        val sameApp = controller.screenPackage?.let { it.isNotEmpty() && it == ScreenCapture.foregroundPackage(this) } == true
        if (recent && sameApp) {
            hideHud(now = true)
            showSheet()
        } else {
            capture(listen = false)
        }
    }

    /** Read the screen and open the chat with a fresh conversation. */
    private fun capture(listen: Boolean) {
        if (capturing) return
        capturing = true
        scope.launch {
            try {
                controller.stop()
                WakeWordService.hold(WakeWordService.HOLD_PANEL, true)
                setOverlaysVisible(false)
                delay(250) // let the overlays disappear before the screenshot
                val snap = captureNow()
                hideHud(now = true)
                showSheet()
                setOverlaysVisible(true)
                controller.start(snap, listenNow = listen)
            } finally {
                capturing = false
            }
        }
    }

    private fun chime() = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, 60).apply {
            startTone(ToneGenerator.TONE_PROP_ACK, 140)
            scope.launch { delay(400); release() }
        }
    }

    /** When a conversation ends, wake-word listening resumes and the HUD fades out. */
    private fun onPhase(p: Phase) {
        if (p == Phase.IDLE) {
            WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
            if (hud != null) {
                hudRemoval?.cancel()
                hudRemoval = scope.launch { delay(2_500); hideHud(now = false) }
            }
        } else {
            hudRemoval?.cancel()
            if (hud != null) state.hudVisible = true
        }
    }

    // ---- windows ------------------------------------------------------------------------------

    private fun overlayParams(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT,
    )

    private fun showBubble() {
        val size = dp(76)
        val bounds = wm.currentWindowMetrics.bounds
        bubbleParams = overlayParams(
            size, size,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bounds.width() - size - dp(4)
            y = (bounds.height() * 0.45f).toInt()
        }
        val view = ComposeWindow(this, owner) {
            FloatingButton(
                state,
                onTap = { onBubbleTap() },
                onLongPress = { startVoice(fromWake = false) },
                onDrag = { dx, dy -> moveBubble(dx, dy) },
                onDragEnd = { snapBubble() },
            )
        }
        wm.addView(view, bubbleParams)
        bubble = view
    }

    private fun moveBubble(dx: Float, dy: Float) {
        val v = bubble ?: return
        bubbleParams.x += dx.toInt()
        bubbleParams.y += dy.toInt()
        wm.updateViewLayout(v, bubbleParams)
    }

    /** Spring the bubble to the nearest screen edge. */
    private fun snapBubble() {
        val v = bubble ?: return
        val w = wm.currentWindowMetrics.bounds.width()
        val size = bubbleParams.width
        val target = if (bubbleParams.x + size / 2 < w / 2) -dp(4) else w - size + dp(4)
        ValueAnimator.ofInt(bubbleParams.x, target).apply {
            duration = 380
            interpolator = OvershootInterpolator(1.2f)
            addUpdateListener {
                bubbleParams.x = it.animatedValue as Int
                if (v.isAttachedToWindow) wm.updateViewLayout(v, bubbleParams)
            }
            start()
        }
    }

    private fun showHud() {
        hudRemoval?.cancel()
        state.hudVisible = true
        if (hud != null) return
        val lp = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        ).apply { gravity = Gravity.BOTTOM }
        val view = ComposeWindow(this, owner) {
            VoiceIndicator(
                state,
                onExpand = { hideHud(now = true); showSheet() },
                onClose = { controller.stop(); hideHud(now = false) },
            )
        }
        wm.addView(view, lp)
        hud = view
    }

    private fun hideHud(now: Boolean) {
        hudRemoval?.cancel()
        state.hudVisible = false
        val v = hud ?: return
        hud = null
        if (now) runCatching { wm.removeView(v) }
        else scope.launch { delay(320); runCatching { wm.removeView(v) } } // let the exit animation play
    }

    private fun showSheet() {
        WakeWordService.hold(WakeWordService.HOLD_PANEL, true)
        if (sheet != null) { sheet?.visibility = View.VISIBLE; updateBubbleVisibility(); return }
        val lp = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND,
        ).apply {
            gravity = Gravity.BOTTOM
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            blurBehindRadius = dp(18)
        }
        val view = ComposeWindow(this, owner, onBack = { closeSheet() }) {
            ChatSheet(
                state,
                onSend = { controller.send(it) },
                onMic = { controller.micPressed() },
                onClose = { closeSheet() },
                onRescan = { capture(listen = false) },
                onOpenHistory = { val id = controller.chatId; closeSheet(); openApp(chatId = id) },
                onPickPhoto = { camera -> pickPhoto(camera) },
                onClearPhoto = { controller.clearPhoto() },
                onReadAloud = { controller.readAloud(it) },
            )
        }
        wm.addView(view, lp)
        sheet = view
        updateBubbleVisibility()
    }

    private fun closeSheet() {
        controller.stop()
        hideSheet()
    }

    private fun hideSheet() {
        sheet?.let { runCatching { wm.removeView(it) } }
        sheet = null
        updateBubbleVisibility()
        WakeWordService.hold(WakeWordService.HOLD_PANEL, false)
    }

    /** Hide the sheet while the camera or gallery is open, then attach the photo. */
    private fun pickPhoto(camera: Boolean) {
        sheet?.visibility = View.GONE
        com.screentalk.ui.PhotoPickerActivity.launch(this, camera) { jpeg ->
            scope.launch {
                sheet?.visibility = View.VISIBLE
                if (jpeg != null) controller.attachPhoto(jpeg)
            }
        }
    }

    /** Open the Jarvis app: a saved chat, settings, or the chat list. */
    private fun openApp(chatId: String? = null, settings: Boolean = false) {
        startActivity(
            android.content.Intent(this, MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply {
                    if (chatId != null) putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
                    if (settings) putExtra(MainActivity.EXTRA_SETTINGS, true)
                }
        )
    }

    private fun setOverlaysVisible(on: Boolean) {
        val vis = if (on) View.VISIBLE else View.INVISIBLE
        hud?.visibility = vis
        sheet?.visibility = vis
        if (on) updateBubbleVisibility() else bubble?.visibility = View.INVISIBLE
    }

    private fun updateBubbleVisibility() {
        bubble?.visibility = if (suppressed || ownAppInFront || sheet != null) View.GONE else View.VISIBLE
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Hide the reactor while Jarvis's own settings screen is visible (our overlays don't count).
        val front = runCatching {
            windows.any {
                it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                    it.root?.packageName?.toString() == packageName
            }
        }.getOrDefault(false)
        if (front != ownAppInFront) { ownAppInFront = front; updateBubbleVisibility() }
    }

    override fun onInterrupt() {
        voice.stopSpeaking()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
        WakeWordService.hold(WakeWordService.HOLD_PANEL, false)
        scope.cancel()
        if (::voice.isInitialized) voice.release()
        listOfNotNull(bubble, hud, sheet).forEach { runCatching { wm.removeView(it) } }
        owner.destroy()
        super.onDestroy()
    }
}
