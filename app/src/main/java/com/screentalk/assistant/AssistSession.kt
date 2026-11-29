package com.screentalk.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import com.screentalk.ChatController
import com.screentalk.MainActivity
import com.screentalk.ScreenCapture
import com.screentalk.ScreenReaderService
import com.screentalk.SettingsStore
import com.screentalk.ui.ChatSheet
import com.screentalk.ui.ComposeWindow
import com.screentalk.ui.JarvisState
import com.screentalk.ui.OverlayOwner
import com.screentalk.TextCollector
import com.screentalk.VoiceIO
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.wake.WakeWordService
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs when the user long-presses home / uses the assistant gesture with Jarvis as the
 * default assistant. Android hands us the screen's view structure and a screenshot.
 */
class AssistSession(context: Context) : VoiceInteractionSession(context) {
    private val scope = MainScope()
    private val voice = VoiceIO(context)
    private val owner = OverlayOwner()
    private val state = JarvisState()
    private val settings = SettingsStore(context)
    private val controller = ChatController(
        context, state, voice, scope,
        openSettings = {
            hide()
            startAssistantActivity(Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true))
        },
    )

    private var text = TextCollector()
    private var appName: String? = null
    private var appPkg = ""
    private var shot: Bitmap? = null
    private var gotStructure = false
    private var gotShot = false
    private var started = false
    private var timeout: Job? = null
    private var root: View? = null

    override fun onCreateContentView(): View {
        val view = ComposeWindow(context, owner, onBack = { hide() }) {
            ChatSheet(
                state,
                onSend = { controller.send(it) },
                onMic = { controller.micPressed() },
                onClose = { hide() },
                onRescan = null,
                onReadAloud = { controller.readAloud(it) },
                onOpenHistory = {
                    val id = controller.chatId
                    hide()
                    startAssistantActivity(Intent(context, MainActivity::class.java).apply {
                        if (id != null) putExtra(MainActivity.EXTRA_CHAT_ID, id)
                    })
                },
            )
        }
        root = view
        return view
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        ScreenReaderService.instance?.setSuppressed(true)
        WakeWordService.hold(WakeWordService.HOLD_ASSISTANT, true)
        text = TextCollector()
        appName = null
        appPkg = ""
        shot = null
        gotStructure = false
        gotShot = false
        started = false
        // If the user turned off "use text/screenshot from screen", don't wait forever.
        timeout?.cancel()
        timeout = scope.launch { delay(1500); begin() }
    }

    override fun onHandleAssist(state: AssistState) {
        state.assistStructure?.let { s ->
            if (appName == null) {
                appPkg = s.activityComponent.packageName
                appName = ScreenCapture.appLabel(context, appPkg)
            }
            ScreenCapture.readStructure(s, text)
        }
        if (state.index >= state.count - 1) {
            gotStructure = true
            maybeBegin()
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        shot = screenshot
        gotShot = true
        maybeBegin()
    }

    private fun maybeBegin() {
        if (gotStructure && gotShot) begin()
    }

    private fun begin() {
        if (started) return
        started = true
        timeout?.cancel()
        val jpeg = shot?.let { runCatching { ScreenCapture.toJpeg(it) }.getOrNull() }
        val screenText = text.toString()
        val reader = ScreenReaderService.instance
        if (screenText.isBlank() && jpeg == null && reader != null) {
            // Android sent no screen data ("Use text from screen" is off): read it ourselves.
            scope.launch {
                setUiEnabled(false) // take our window off screen so the app below is readable
                delay(400)
                val snap = reader.captureNow()
                setUiEnabled(true)
                controller.start(snap)
            }
        } else {
            controller.start(ScreenSnapshot(appName ?: "this app", screenText, jpeg, appPkg))
        }
    }

    override fun onHide() {
        super.onHide()
        ScreenReaderService.instance?.setSuppressed(false)
        WakeWordService.hold(WakeWordService.HOLD_ASSISTANT, false)
        timeout?.cancel()
        controller.stop()
    }

    override fun onDestroy() {
        owner.destroy()
        scope.cancel()
        voice.release()
        super.onDestroy()
    }
}
