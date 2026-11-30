package com.screentalk.ui.automation

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.appContainer
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AutomationUiState(
    val confirmMode: ConfirmMode = ConfirmMode.COUNTDOWN,
    val callsAllowed: Boolean = false,
    val smsAllowed: Boolean = false,
    val dndAccess: Boolean = false,
    val activity: List<ActivityEntry> = emptyList()
)

/** Settings → Automation: how Jarvis acts on its own, its permissions, and what it did. */
class AutomationViewModel(
    private val app: Application,
    private val settings: SettingsRepository,
    private val log: ActivityLog
) : ViewModel() {
    private val _state = MutableStateFlow(AutomationUiState(confirmMode = settings.confirmMode))
    val state: StateFlow<AutomationUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { log.entries.collect { e -> _state.update { it.copy(activity = e) } } }
    }

    fun refresh() = _state.update {
        it.copy(
            callsAllowed = granted(Manifest.permission.CALL_PHONE),
            smsAllowed = granted(Manifest.permission.SEND_SMS),
            dndAccess = app.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        )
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
                AutomationViewModel(app, app.appContainer.settings, app.appContainer.activity)
            }
        }
    }
}
