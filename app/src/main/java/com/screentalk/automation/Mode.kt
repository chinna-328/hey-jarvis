package com.screentalk.automation

import com.screentalk.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A state the user is in; anything but [OFF] turns on auto-replies. [SLEEP] also turns on Do Not Disturb. */
enum class Mode { OFF, BUSY, DRIVING, MEETING, SLEEP }

/** What turned a mode on, so the same trigger can turn it off again (and not a mode the user chose). */
enum class ModeSource { USER, CAR, CALENDAR }

/** The current mode, saved in settings so it survives restarts. Thread-safe. */
class ModeRepository(private val settings: SettingsRepository) {
    private val _mode = MutableStateFlow(settings.mode)
    val mode: StateFlow<Mode> = _mode.asStateFlow()

    val source: ModeSource get() = settings.modeSource

    /** When the current mode started (ms). */
    val since: Long get() = settings.modeSince

    /** Listeners (the notification, Do Not Disturb) run after every change. */
    private val listeners = mutableListOf<(Mode) -> Unit>()

    fun onChange(listener: (Mode) -> Unit) {
        synchronized(listeners) { listeners += listener }
    }

    @Synchronized
    fun set(mode: Mode, source: ModeSource = ModeSource.USER, nowMs: Long = System.currentTimeMillis()) {
        if (mode != _mode.value) settings.modeSince = nowMs
        settings.mode = mode
        settings.modeSource = source
        _mode.value = mode
        synchronized(listeners) { listeners.toList() }.forEach { it(mode) }
    }

    /** Ends a mode only if [source] turned it on (leaving the car doesn't end a meeting you started). */
    @Synchronized
    fun endIfFrom(source: ModeSource) {
        if (_mode.value != Mode.OFF && settings.modeSource == source) set(Mode.OFF, source)
    }
}
