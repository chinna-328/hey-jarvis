package com.screentalk.ui.automation

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.app.role.RoleManager
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.appContainer
import com.screentalk.automation.Audience
import com.screentalk.automation.AutoReplier
import com.screentalk.automation.CalendarTrigger
import com.screentalk.automation.Mode
import com.screentalk.automation.ModeRepository
import com.screentalk.automation.ModeSource
import com.screentalk.automation.Routine
import com.screentalk.automation.RoutineRepository
import com.screentalk.core.AppLog
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AutomationUiState(
    val confirmMode: ConfirmMode = ConfirmMode.COUNTDOWN,
    val mode: Mode = Mode.OFF,
    val autoReplyMessages: Boolean = true,
    val autoReplyCalls: Boolean = true,
    val audience: Audience = Audience.EVERYONE,
    val messageReply: String = "",
    val callReply: String = "",
    val defaultMessageReply: String = "",
    val defaultCallReply: String = "",
    val announceCalls: Boolean = false,
    val callsAllowed: Boolean = false,
    val smsAllowed: Boolean = false,
    val answerAllowed: Boolean = false,
    val contactsAllowed: Boolean = false,
    val dndAccess: Boolean = false,
    val notificationAccess: Boolean = false,
    val callerIdRole: Boolean = false,
    val activity: List<ActivityEntry> = emptyList(),
    val carName: String? = null,
    val calendarMeetings: Boolean = false,
    val calendarAllowed: Boolean = false,
    val bluetoothAllowed: Boolean = false,
    /** Paired Bluetooth devices (name to address), loaded when the picker opens. */
    val pairedDevices: List<Pair<String, String>> = emptyList(),
    val routines: List<Routine> = emptyList()
)

/** Settings → Automation: how Jarvis acts on its own, its permissions, and what it did. */
@Suppress("TooManyFunctions") // one small handler per setting
class AutomationViewModel(
    private val app: Application,
    private val settings: SettingsRepository,
    private val log: ActivityLog,
    private val modes: ModeRepository,
    private val replier: AutoReplier,
    private val routines: RoutineRepository,
    private val calendar: CalendarTrigger
) : ViewModel() {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AutomationUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { log.entries.collect { e -> _state.update { it.copy(activity = e) } } }
        viewModelScope.launch { modes.mode.collect { m -> _state.update { it.copy(mode = m) } } }
        viewModelScope.launch { routines.routines.collect { r -> _state.update { it.copy(routines = r) } } }
    }

    private fun load() = AutomationUiState(
        confirmMode = settings.confirmMode,
        autoReplyMessages = settings.autoReplyMessages,
        autoReplyCalls = settings.autoReplyCalls,
        audience = settings.autoReplyAudience,
        messageReply = settings.messageReply.orEmpty(),
        callReply = settings.callReply.orEmpty(),
        defaultMessageReply = app.getString(com.screentalk.R.string.reply_message_default, replier.modeWords(Mode.BUSY)),
        defaultCallReply = app.getString(com.screentalk.R.string.reply_call_default, replier.modeWords(Mode.BUSY)),
        announceCalls = settings.announceCalls,
        carName = settings.carDeviceName,
        calendarMeetings = settings.calendarMeetings
    )

    fun refresh() = _state.update {
        it.copy(
            callsAllowed = granted(Manifest.permission.CALL_PHONE),
            smsAllowed = granted(Manifest.permission.SEND_SMS),
            answerAllowed = granted(Manifest.permission.ANSWER_PHONE_CALLS),
            contactsAllowed = granted(Manifest.permission.READ_CONTACTS),
            dndAccess = app.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted,
            notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(app).contains(app.packageName),
            callerIdRole = app.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true,
            calendarAllowed = granted(Manifest.permission.READ_CALENDAR),
            bluetoothAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(Manifest.permission.BLUETOOTH_CONNECT)
        )
    }

    fun setCalendarMeetings(on: Boolean) {
        settings.calendarMeetings = on
        _state.update { it.copy(calendarMeetings = on) }
        if (on) viewModelScope.launch(Dispatchers.IO) { calendar.check() } else modes.endIfFrom(ModeSource.CALENDAR)
    }

    /** Paired devices, to pick the car from. */
    fun loadPairedDevices() {
        val devices = try {
            app.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .map { (it.name ?: it.address) to it.address }
                .sortedBy { it.first.lowercase() }
        } catch (e: SecurityException) {
            AppLog.w("Bluetooth not allowed", e)
            emptyList()
        }
        _state.update { it.copy(pairedDevices = devices) }
    }

    /** [device] is name to address, or null for "no car". */
    fun setCar(device: Pair<String, String>?) {
        settings.carDevice = device?.second
        settings.carDeviceName = device?.first
        _state.update { it.copy(carName = device?.first) }
        if (device == null) modes.endIfFrom(ModeSource.CAR)
    }

    fun saveRoutine(r: Routine) = routines.save(r)

    fun deleteRoutine(id: String) = routines.delete(id)

    fun setMode(mode: Mode) = modes.set(mode)

    fun setAutoReplyMessages(on: Boolean) {
        settings.autoReplyMessages = on
        _state.update { it.copy(autoReplyMessages = on) }
    }

    fun setAutoReplyCalls(on: Boolean) {
        settings.autoReplyCalls = on
        _state.update { it.copy(autoReplyCalls = on) }
    }

    fun setAudience(a: Audience) {
        settings.autoReplyAudience = a
        _state.update { it.copy(audience = a) }
    }

    fun setMessageReply(text: String) {
        settings.messageReply = text
        _state.update { it.copy(messageReply = text) }
    }

    fun setCallReply(text: String) {
        settings.callReply = text
        _state.update { it.copy(callReply = text) }
    }

    fun setAnnounceCalls(on: Boolean) {
        settings.announceCalls = on
        _state.update { it.copy(announceCalls = on) }
    }

    fun setConfirmMode(mode: ConfirmMode) {
        settings.confirmMode = mode
        _state.update { it.copy(confirmMode = mode) }
    }

    fun clearActivity() = log.clear()

    private fun granted(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                val c = app.appContainer
                AutomationViewModel(app, c.settings, c.activity, c.modes, c.autoReplier, c.routines, c.calendarTrigger)
            }
        }
    }
}
