package com.screentalk.conversation

import com.screentalk.R
import com.screentalk.actions.ActionResult
import com.screentalk.actions.ConfirmGate
import com.screentalk.actions.PhoneAction
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.voice.ListenCallbacks
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs the calls and texts from a reply one by one through [ConfirmGate]: says what it's about to
 * do, listens briefly for "cancel" (or "yes"), and shows a Cancel button meanwhile
 * ([ConversationState.confirm]). Main thread only.
 */
internal class ActionRunner(
    private val state: ConversationState,
    private val deps: ConversationDeps,
    private val speech: com.screentalk.voice.SpeechPort,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val setPhase: (Phase) -> Unit
) {
    private var window: Job? = null
    private var current: Pending? = null

    private class Pending(val action: PhoneAction, val mode: ConfirmMode, val onDecided: (Boolean) -> Unit) {
        var listening = false
        var decided = false
    }

    val busy: Boolean get() = current != null

    /** Confirms and runs [actions] in order; [onResult] for each, then [then]. */
    fun confirmAll(actions: List<PhoneAction>, onResult: (ActionResult) -> Unit, then: () -> Unit) {
        val next = actions.firstOrNull() ?: return then()
        confirm(next) { go ->
            val result = if (go) deps.actions.run(next) else ActionResult(false, deps.strings.get(R.string.act_cancelled))
            onResult(result)
            val rest = { confirmAll(actions.drop(1), onResult, then) }
            if (!result.ok && deps.settings.speakAnswers) speech.speak(result.message) { rest() } else rest()
        }
    }

    private fun confirm(action: PhoneAction, onDecided: (Boolean) -> Unit) {
        val mode = deps.settings.confirmMode
        if (mode == ConfirmMode.SCREEN) return onDecided(true) // the dialer / message screen is the check
        val p = Pending(action, mode, onDecided)
        current = p
        val prompt = ConfirmGate.prompt(action, mode, deps.strings)
        state.confirm = ConfirmPrompt(prompt, ask = mode == ConfirmMode.ASK)
        state.speaking = prompt
        setPhase(Phase.SPEAKING)
        speech.speak(prompt) { if (current === p) listen(p) }
    }

    private fun listen(p: Pending) {
        p.listening = true
        state.transcript = ""
        setPhase(Phase.LISTENING)
        window = scope.launch {
            delay(ConfirmGate.windowMs(p.mode))
            speech.finishListening()
        }
        speech.listenUntilSilence(
            SILENCE_MS,
            ListenCallbacks(
                onLevel = { state.level = it },
                onTranscript = { heard ->
                    state.transcript = heard
                    if (ConfirmGate.isCancel(heard)) speech.finishListening()
                },
                onDone = { heard -> decide(p, ConfirmGate.proceed(p.mode, heard)) },
                // Mic trouble: in countdown mode the Cancel button was there; asking needs a yes.
                onError = { decide(p, p.mode == ConfirmMode.COUNTDOWN) }
            )
        )
    }

    /** The Cancel (or Yes) button. */
    fun answer(go: Boolean) {
        val p = current ?: return
        if (p.listening) speech.cancelListening() else speech.stopSpeaking()
        decide(p, go)
    }

    /** The conversation was stopped: drop anything not yet confirmed. */
    fun cancelAll() {
        current?.let { decided(it) }
    }

    private fun decide(p: Pending, go: Boolean) {
        if (p.decided || current !== p) return
        decided(p)
        state.transcript = ""
        p.onDecided(go)
    }

    private fun decided(p: Pending) {
        p.decided = true
        window?.cancel()
        window = null
        current = null
        state.confirm = null
    }

    private companion object {
        const val SILENCE_MS = 1_200L
    }
}
