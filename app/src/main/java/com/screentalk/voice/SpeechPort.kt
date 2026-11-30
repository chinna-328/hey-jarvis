package com.screentalk.voice

/** What a listening session reports back (all on the main thread). */
class ListenCallbacks(
    /** Mic loudness, 0..1. */
    val onLevel: (Float) -> Unit = {},
    /** Everything heard so far (live). */
    val onTranscript: (String) -> Unit = {},
    /** Final text when the user stopped talking; empty if nothing was said. */
    val onDone: (String) -> Unit,
    /** A real failure (permission, no recognizer, network), as a user-facing message. */
    val onError: (String) -> Unit
)

/** Speech in and out, as used by the conversation logic. Implemented by [VoiceIO]. */
interface SpeechPort {
    val isListening: Boolean

    /**
     * Listen until the user has been quiet for [silenceMs]; see [ListenCallbacks]. With [smart], short
     * commands and questions finish sooner ([SmartEndpoint]).
     */
    fun listenUntilSilence(silenceMs: Long, callbacks: ListenCallbacks, smart: Boolean = false)

    /** Stop listening now and deliver what was heard so far. */
    fun finishListening()

    /** Stop listening and drop what was heard. */
    fun cancelListening()

    /** Speak [text] in one go; [onDone] runs when it finishes (not if interrupted). */
    fun speak(text: String, onDone: () -> Unit)

    /**
     * Start a run of queued sentences. [onDone] runs after [endSpeech] once all are spoken;
     * [onInterrupt] runs if the user starts talking over it.
     */
    fun beginSpeech(onDone: () -> Unit, onInterrupt: (() -> Unit)? = null)

    /** Queue one sentence after the previous ones. */
    fun speakQueued(sentence: String)

    /** No more sentences are coming for this run. */
    fun endSpeech()

    fun stopSpeaking()
}
