package com.screentalk.ui.settings

import android.app.Application
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.appContainer
import com.screentalk.capture.PrivacyFilter
import com.screentalk.core.activitiesFor
import com.screentalk.data.retention.Retention
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.ui.lock.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An installed app for the "never read" list; [builtIn] ones are always private. */
data class AppChoice(val pkg: String, val label: String, val builtIn: Boolean)

data class PrivacyUiState(
    val appLock: Boolean = false,
    val lockAvailable: Boolean = true,
    val privateApps: Set<String> = emptySet(),
    val retentionDays: Int = 0,
    /** Installed apps, loaded when the picker opens; null while loading. */
    val apps: List<AppChoice>? = null
)

/** Settings → Privacy: app lock, apps Jarvis never reads, and auto-delete. */
class PrivacyViewModel(
    private val app: Application,
    private val settings: SettingsRepository,
    private val retention: Retention
) : ViewModel() {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<PrivacyUiState> = _state.asStateFlow()

    private fun load() = PrivacyUiState(
        appLock = settings.appLock,
        lockAvailable = AppLock.available(app),
        privateApps = settings.privateApps,
        retentionDays = settings.retentionDays
    )

    fun refresh() = _state.update { it.copy(lockAvailable = AppLock.available(app)) }

    /** Turning it on is done after a successful prompt (see PrivacySection), so nobody locks themselves out. */
    fun setAppLock(on: Boolean) {
        settings.appLock = on
        _state.update { it.copy(appLock = on) }
    }

    fun togglePrivateApp(pkg: String) {
        val now = settings.privateApps.let { if (pkg in it) it - pkg else it + pkg }
        settings.privateApps = now
        _state.update { it.copy(privateApps = now) }
    }

    fun setRetention(days: Int) {
        settings.retentionDays = days
        _state.update { it.copy(retentionDays = days) }
        viewModelScope.launch(Dispatchers.IO) { retention.run() }
    }

    fun loadApps() {
        if (_state.value.apps != null) return
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { launcherApps() }
            _state.update { it.copy(apps = apps) }
        }
    }

    private fun launcherApps(): List<AppChoice> {
        val pm = app.packageManager
        return pm.activitiesFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { (pkg, _) -> pkg != app.packageName }
            .distinctBy { it.first }
            .map { (pkg, label) -> AppChoice(pkg, label, builtIn = PrivacyFilter.isPrivateApp(pkg)) }
            .sortedWith(compareBy({ !it.builtIn }, { it.label.lowercase() }))
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                val c = app.appContainer
                PrivacyViewModel(app, c.settings, c.retention)
            }
        }
    }
}
