package com.screentalk.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import com.screentalk.MainActivity
import com.screentalk.ScreenReaderService
import com.screentalk.appContainer
import com.screentalk.capture.Jpeg
import com.screentalk.capture.ScreenCapture
import com.screentalk.capture.TextCollector
import com.screentalk.conversation.ConversationController
import com.screentalk.conversation.ConversationDeps
import com.screentalk.conversation.ConversationState
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.overlay.ComposeWindow
import com.screentalk.overlay.OverlayOwner
import com.screentalk.ui.components.InputActions
import com.screentalk.ui.overlay.ChatSheet
import com.screentalk.ui.overlay.SheetActions
import com.screentalk.voice.VoiceIO
import com.screentalk.wake.WakeWordService
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs when the user long-presses home / uses the assistant gesture with Jarvis as the default
 * assistant. Android hands over the screen's view structure and a screenshot (if allowed).
 */
class AssistSession(context: Context) : VoiceInteractionSession(context) {
    private val scope = MainScope()
    private val owner = OverlayOwner()
    private val deps = context.appContainer
    private val voice = VoiceIO(context, deps.settings, deps.strings)
    private val state = ConversationState()
    private val controller = ConversationController(
        state = state,
        speech = voice,
        scope = scope,
        deps = ConversationDeps(deps.settings, deps.chats, deps.memory, deps.providers, deps.actions, deps.strings)
    )

    private var text = TextCollector()
    private var appName: String? = null
    private var appPkg = ""
    private var shot: Bitmap? = null
    private var gotStructure = false
    private var gotShot = false
    private var started = false
    private var timeout: Job? = null

    override fun onCreateContentView(): View = ComposeWindow(context, owner, onBack = ::hide) {
        ChatSheet(
            state = state,
            input = InputActions(controller::send, controller::micPressed, onConfirm = controller::answerConfirm),
            actions = SheetActions(
                onClose = ::hide,
                onOpenHistory = { openApp(controller.chatId) },
                onReadAloud = controller::readAloud
            )
        )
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
        timeout = scope.launch {
            delay(ASSIST_DATA_TIMEOUT_MS)
            begin()
        }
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
            if (gotShot) begin()
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        shot = screenshot
        gotShot = true
        if (gotStructure) begin()
    }

    private fun begin() {
        if (started) return
        started = true
        timeout?.cancel()
        val jpeg = shot?.let(Jpeg::encode)
        val screenText = text.toString()
        val reader = ScreenReaderService.instance
        if (screenText.isBlank() && jpeg == null && reader != null) {
            // Android sent no screen data ("Use text from screen" is off): read it ourselves.
            scope.launch {
                setUiEnabled(false) // take our window off screen so the app below is readable
                delay(HIDE_BEFORE_CAPTURE_MS)
                val snap = reader.captureNow()
                setUiEnabled(true)
                controller.start(snap)
            }
        } else {
            val snap = ScreenSnapshot(appName.orEmpty(), screenText, jpeg, appPkg)
            controller.start(deps.screenPrivacy.protect(snap, passwordVisible = text.sawPassword))
        }
    }

    private fun openApp(chatId: String?) {
        hide()
        startAssistantActivity(
            Intent(context, MainActivity::class.java).apply {
                if (chatId !=
                    null
                ) {
                    putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
                }
            }
        )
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

    private companion object {
        const val ASSIST_DATA_TIMEOUT_MS = 1_500L
        const val HIDE_BEFORE_CAPTURE_MS = 400L
    }
}
