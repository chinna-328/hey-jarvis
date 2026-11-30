package com.screentalk

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.screentalk.R
import com.screentalk.actions.ConfirmGate
import com.screentalk.actions.PhoneAction
import com.screentalk.agent.AccessibilityScreen
import com.screentalk.agent.AgentCallbacks
import com.screentalk.agent.AgentResult
import com.screentalk.agent.ScreenAgent
import com.screentalk.calls.CallWords
import com.screentalk.capture.ScreenCapture
import com.screentalk.conversation.ConfirmPrompt
import com.screentalk.conversation.ConversationController
import com.screentalk.conversation.ConversationState
import com.screentalk.conversation.Phase
import com.screentalk.core.AppLog
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.overlay.OverlayOwner
import com.screentalk.overlay.OverlayWindows
import com.screentalk.ui.components.InputActions
import com.screentalk.ui.overlay.ChatSheet
import com.screentalk.ui.overlay.FloatingButton
import com.screentalk.ui.overlay.SheetActions
import com.screentalk.ui.overlay.VoiceCard
import com.screentalk.ui.photo.PhotoPickerActivity
import com.screentalk.voice.ListenCallbacks
import com.screentalk.voice.VoiceIO
import com.screentalk.wake.WakeWordService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Jarvis over every app (an accessibility service, so it can read the screen and draw overlays):
 * - Floating button: tap = chat sheet (continues a recent chat on the same app), long-press = talk.
 * - Wake word ([onWakeWord]) or long-press: voice conversation with a small voice card.
 * The screen is captured as context each time a conversation starts.
 *
 * Keep this class name and package: Android stores it in the enabled-accessibility-services setting.
 */
class ScreenReaderService : AccessibilityService() {
    private val scope = MainScope()
    private val owner = OverlayOwner()
    private val state = ConversationState()
    private lateinit var windows: OverlayWindows
    private lateinit var voice: VoiceIO
    private lateinit var controller: ConversationController
    private var cardRemoval: Job? = null
    private var capturing = false

    override fun onServiceConnected() {
        val c = appContainer
        windows = OverlayWindows(this, owner)
        voice = VoiceIO(this, c.settings, c.strings)
        controller = ConversationController(
            state = state,
            speech = voice,
            scope = scope,
            deps = c.conversationDeps()
        )
        controller.onPhaseChange = ::onPhase
        windows.showBubble {
            FloatingButton(
                state = state,
                onTap = ::onBubbleTap,
                onLongPress = { startVoice(fromWake = false) },
                onDrag = windows::moveBubble,
                onDragEnd = windows::snapBubble
            )
        }
        instance = this
        scope.launch(Dispatchers.IO) { c.retention.run() } // auto-delete old chats
        // Bring wake-word listening back after a reboot or app update.
        if (c.settings.wakeEnabled && !WakeWordService.isRunning) WakeWordService.start(this)
    }

    /** The wake word was heard: read the screen, chime, and talk by voice. */
    fun onWakeWord() = startVoice(fromWake = true)

    /**
     * Someone is calling: say who, then listen briefly for "answer", "reject" or "I'm busy"
     * ([com.screentalk.calls.CallWords]). Skipped while a conversation is going on.
     */
    fun announceCall(caller: String) {
        if (state.phase != Phase.IDLE || capturing) return
        WakeWordService.hold(WakeWordService.HOLD_CALL, true)
        var done = false
        val finish = { heard: String? ->
            if (!done) {
                done = true
                WakeWordService.hold(WakeWordService.HOLD_CALL, false)
                heard?.let(CallWords::parse)?.let(appContainer.calls::onAnswer)
            }
        }
        voice.speak(getString(R.string.call_announce, caller)) {
            voice.listenUntilSilence(CALL_SILENCE_MS, ListenCallbacks(onDone = { finish(it) }, onError = { finish(null) }))
            scope.launch {
                delay(CALL_LISTEN_MS)
                voice.finishListening()
                finish(null)
            }
        }
    }

    // ---- screen agent

    private var agentJob: Job? = null
    private var agentAnswer: CompletableDeferred<Boolean>? = null

    /** Runs the screen agent on [goal] in the background; false without an AI key. */
    fun startAgent(goal: String): Boolean {
        val c = appContainer
        val provider = c.providers.current() ?: return false
        agentJob?.cancel()
        agentJob = scope.launch {
            delay(AGENT_START_DELAY_MS) // let the reply finish speaking
            controller.stop()
            windows.removeSheet() // the agent works on the app underneath
            WakeWordService.hold(WakeWordService.HOLD_PANEL, false)
            showCard()
            val screen = AccessibilityScreen(this@ScreenReaderService) { name -> c.actions.run(PhoneAction.OpenApp(name)).ok }
            val result = try {
                ScreenAgent(provider, screen, agentCallbacks, c.screenPrivacy::isPrivate).run(goal)
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                AgentResult.Failed(AgentResult.Failed.Reason.NOT_UNDERSTOOD).also { AppLog.w("Screen agent failed", e) }
            }
            reportAgent(result)
        }
        return true
    }

    /** Taps [pkg]'s Send button when it appears (WhatsApp opened with the message filled in). */
    fun tapSend(
        pkg: String,
        onDone: (Boolean) -> Unit
    ) = scope.launch { onDone(AccessibilityScreen.tapSend(this@ScreenReaderService, pkg)) }

    private fun stopAgent() {
        agentJob?.cancel()
        agentJob = null
        agentAnswer?.complete(false)
        state.agentStep = null
        state.confirm = null
    }

    private val agentCallbacks = object : AgentCallbacks {
        override fun progress(step: Int, text: String) {
            state.agentStep = getString(R.string.agent_step, step, text)
        }

        override suspend fun confirm(action: String): Boolean {
            val prompt = getString(R.string.agent_confirm, action)
            val answer = CompletableDeferred<Boolean>()
            agentAnswer = answer
            state.confirm = ConfirmPrompt(prompt, ask = true)
            WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, true)
            voice.speak(prompt) {
                voice.listenUntilSilence(
                    AGENT_SILENCE_MS,
                    ListenCallbacks(
                        onDone = { answer.complete(ConfirmGate.proceed(ConfirmMode.ASK, it)) },
                        onError = { answer.complete(false) }
                    )
                )
                scope.launch {
                    delay(ConfirmGate.ASK_MS)
                    voice.finishListening()
                    answer.complete(false)
                }
            }
            return try {
                answer.await()
            } finally {
                voice.cancelListening()
                state.confirm = null
                agentAnswer = null
                WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
            }
        }
    }

    private fun reportAgent(result: AgentResult) {
        val text = when (result) {
            is AgentResult.Done -> result.summary.also {
                appContainer.activity.add(ActivityEntry.Kind.AGENT, getString(R.string.log_agent, it))
            }

            is AgentResult.NeedsInfo -> result.question

            AgentResult.Declined -> getString(R.string.agent_declined)

            AgentResult.HandedOver -> getString(R.string.agent_handed_over)

            is AgentResult.Failed -> getString(
                when (result.reason) {
                    AgentResult.Failed.Reason.TOO_MANY_STEPS -> R.string.agent_too_many
                    AgentResult.Failed.Reason.NOT_UNDERSTOOD -> R.string.agent_not_understood
                    AgentResult.Failed.Reason.PRIVATE_APP -> R.string.agent_private_app
                }
            )
        }
        state.agentStep = text
        if (appContainer.settings.speakAnswers) voice.speak(text) {}
        scope.launch {
            delay(CARD_LINGER_MS * 2)
            state.agentStep = null
            if (state.phase == Phase.IDLE) hideCard(now = false)
        }
    }

    /** Hide the button (and close our windows) while the assistant session is showing. */
    fun setSuppressed(on: Boolean) {
        if (on) {
            controller.stop()
            windows.removeSheet()
            hideCard(now = true)
        }
        windows.suppressed = on
    }

    /**
     * Read the current screen (text + screenshot) without touching our own UI. Private apps aren't
     * read at all, and codes and ID numbers are masked ([com.screentalk.capture.ScreenPrivacy]).
     */
    suspend fun captureNow(): ScreenSnapshot {
        val privacy = appContainer.screenPrivacy
        val t = ScreenCapture.readText(this)
        val shot = if (privacy.isPrivate(t.packageName) || t.passwordVisible) null else ScreenCapture.screenshot(this)
        return privacy.protect(ScreenSnapshot(t.appName.orEmpty(), t.text, shot, t.packageName), t.passwordVisible)
    }

    private fun startVoice(fromWake: Boolean) {
        wakeAt = SystemClock.elapsedRealtime()
        if (capturing || windows.suppressed) {
            if (fromWake) WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
            return
        }
        WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, true)
        if (windows.sheetShown) {
            controller.micPressed() // chat is open: just listen there
            return
        }
        appContainer.localModel.warmUp() // load the offline model while the user talks
        // Listen right away; the screen is captured meanwhile and only needed when the AI is asked.
        capturing = true
        controller.stop(notify = false)
        val snap = scope.async {
            try {
                windows.setAllVisible(false)
                delay(HIDE_BEFORE_CAPTURE_MS) // keep our windows out of the screenshot
                captureNow()
            } finally {
                windows.setAllVisible(true)
                capturing = false
            }
        }
        scope.launch {
            chime()
            delay(CHIME_GAP_MS)
            AppLog.d("Speed: listening ${SystemClock.elapsedRealtime() - wakeAt} ms after the wake word")
            controller.start(snap)
            snap.await()
            if (appContainer.settings.showVoiceCard) showCard()
        }
    }

    private var wakeAt = 0L

    /** Tap: open the chat. Continue a recent conversation on the same app, else read the screen fresh. */
    private fun onBubbleTap() {
        if (capturing) return
        val recent = System.currentTimeMillis() - controller.lastActive < CONTINUE_WINDOW_MS
        val sameApp = controller.screenPackage?.let { it.isNotEmpty() && it == ScreenCapture.foregroundPackage(this) } == true
        if (recent && sameApp) {
            hideCard(now = true)
            showSheet()
        } else {
            openFreshChat()
        }
    }

    private fun openFreshChat() {
        controller.stop()
        WakeWordService.hold(WakeWordService.HOLD_PANEL, true)
        withFreshScreen { snap ->
            hideCard(now = true)
            showSheet()
            controller.start(snap, listenNow = false)
        }
    }

    /** Hides our windows, captures the screen, shows them again, then runs [then]. */
    private fun withFreshScreen(then: suspend (ScreenSnapshot) -> Unit) {
        if (capturing) return
        capturing = true
        scope.launch {
            try {
                controller.stop(notify = false)
                windows.setAllVisible(false)
                delay(HIDE_BEFORE_CAPTURE_MS) // keep our windows out of the screenshot
                val snap = captureNow()
                windows.setAllVisible(true)
                then(snap)
            } finally {
                capturing = false
            }
        }
    }

    private fun chime() {
        val tone = ToneGenerator(AudioManager.STREAM_MUSIC, CHIME_VOLUME)
        tone.startTone(ToneGenerator.TONE_PROP_ACK, CHIME_MS)
        scope.launch {
            delay(CHIME_RELEASE_MS)
            tone.release()
        }
    }

    /** When a conversation ends, wake-word listening resumes and the voice card fades out. */
    private fun onPhase(p: Phase) {
        if (p == Phase.IDLE) {
            WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
            if (windows.cardShown) {
                cardRemoval?.cancel()
                cardRemoval = scope.launch {
                    delay(CARD_LINGER_MS)
                    hideCard(now = false)
                }
            }
        } else {
            cardRemoval?.cancel()
            if (windows.cardShown) state.hudVisible = true
        }
    }

    private fun showCard() {
        cardRemoval?.cancel()
        state.hudVisible = true
        windows.showCard {
            VoiceCard(
                state = state,
                onConfirm = { go -> agentAnswer?.complete(go) ?: controller.answerConfirm(go) },
                onExpand = {
                    hideCard(now = true)
                    showSheet()
                },
                onClose = {
                    stopAgent()
                    controller.stop()
                    hideCard(now = false)
                }
            )
        }
    }

    private fun hideCard(now: Boolean) {
        cardRemoval?.cancel()
        state.hudVisible = false
        if (now) {
            windows.removeCard()
        } else {
            scope.launch {
                delay(CARD_EXIT_MS) // let the exit animation play
                windows.removeCard()
            }
        }
    }

    private fun showSheet() {
        WakeWordService.hold(WakeWordService.HOLD_PANEL, true)
        windows.showSheet(onBack = ::closeSheet) {
            ChatSheet(
                state = state,
                input = InputActions(
                    controller::send,
                    controller::micPressed,
                    ::pickPhoto,
                    controller::clearPhoto,
                    controller::answerConfirm
                ),
                actions = SheetActions(
                    onClose = ::closeSheet,
                    onRescan = ::openFreshChat,
                    onOpenHistory = {
                        val id = controller.chatId
                        closeSheet()
                        openApp(chatId = id)
                    },
                    onReadAloud = controller::readAloud
                )
            )
        }
    }

    private fun closeSheet() {
        controller.stop()
        windows.removeSheet()
        WakeWordService.hold(WakeWordService.HOLD_PANEL, false)
    }

    /** Hide the sheet while the camera or gallery is open, then attach the photo. */
    private fun pickPhoto(camera: Boolean) {
        windows.setSheetHidden(true)
        PhotoPickerActivity.launch(this, camera) { jpeg ->
            scope.launch {
                windows.setSheetHidden(false)
                if (jpeg != null) controller.attachPhoto(jpeg)
            }
        }
    }

    /** Open the Jarvis app on a saved chat, or on the chat list. */
    private fun openApp(chatId: String?) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { if (chatId != null) putExtra(MainActivity.EXTRA_CHAT_ID, chatId) }
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !::windows.isInitialized) return
        // Hide the button while Jarvis's own app is visible.
        windows.ownAppInFront = ScreenCapture.ownAppVisible(this)
    }

    override fun onInterrupt() {
        if (::voice.isInitialized) voice.stopSpeaking()
    }

    override fun onDestroy() {
        stopAgent()
        if (instance === this) instance = null
        WakeWordService.hold(WakeWordService.HOLD_CONVERSATION, false)
        WakeWordService.hold(WakeWordService.HOLD_PANEL, false)
        scope.cancel()
        if (::voice.isInitialized) voice.release()
        if (::windows.isInitialized) windows.removeAll()
        owner.destroy()
        super.onDestroy()
    }

    companion object {
        /** The running service, used by the assistant mode and the wake-word service. */
        var instance: ScreenReaderService? = null
            private set

        private const val CONTINUE_WINDOW_MS = 5 * 60_000L
        private const val HIDE_BEFORE_CAPTURE_MS = 250L
        private const val CHIME_GAP_MS = 180L
        private const val CHIME_VOLUME = 60
        private const val CHIME_MS = 140
        private const val CHIME_RELEASE_MS = 400L
        private const val CARD_LINGER_MS = 2_500L
        private const val CARD_EXIT_MS = 320L
        private const val CALL_SILENCE_MS = 1_000L
        private const val AGENT_SILENCE_MS = 1_200L
        private const val AGENT_START_DELAY_MS = 1_500L
        private const val CALL_LISTEN_MS = 6_000L
    }
}
