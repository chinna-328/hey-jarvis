package com.screentalk.actions

/** Work that needs the accessibility service: the screen agent and tapping WhatsApp's Send. */
interface ScreenTasks {
    /** Starts the screen agent on [goal]; false if screen access or an AI key is missing. */
    fun start(goal: String): Boolean

    /** Taps [pkg]'s Send button once it shows; [onDone] gets whether it worked. False if unavailable. */
    fun tapSend(pkg: String, onDone: (Boolean) -> Unit): Boolean
}
