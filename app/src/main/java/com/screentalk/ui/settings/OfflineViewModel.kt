package com.screentalk.ui.settings

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.appContainer
import com.screentalk.data.models.LocalModelRepository
import com.screentalk.data.models.ModelState
import com.screentalk.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OfflineUiState(
    val model: ModelState = ModelState.NotInstalled,
    val sizeMb: Int = 0,
    val allowMobileData: Boolean = false,
    /** The last download was refused because the phone is on mobile data. */
    val needsWifi: Boolean = false,
    val offlineSpeech: Boolean = false
)

/** Settings → Offline AI: download or delete the on-phone model, and offline speech. */
class OfflineViewModel(
    private val app: Application,
    private val models: LocalModelRepository,
    private val settings: SettingsRepository,
    private val appScope: CoroutineScope
) : ViewModel() {
    private val _state = MutableStateFlow(OfflineUiState(sizeMb = (models.spec.sizeBytes / BYTES_PER_MB).toInt()))
    val state: StateFlow<OfflineUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { models.state.collect { m -> _state.update { it.copy(model = m) } } }
        refresh()
    }

    fun refresh() = _state.update {
        it.copy(
            allowMobileData = settings.modelOnMobileData,
            offlineSpeech = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)
        )
    }

    /** Wi-Fi only unless allowed; runs in the app's scope so leaving the page doesn't stop it. */
    fun download() {
        val metered = app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false
        if (metered && !settings.modelOnMobileData) {
            _state.update { it.copy(needsWifi = true) }
            return
        }
        _state.update { it.copy(needsWifi = false) }
        appScope.launch { models.download() }
    }

    fun delete() = models.delete()

    fun setAllowMobileData(on: Boolean) {
        settings.modelOnMobileData = on
        _state.update { it.copy(allowMobileData = on, needsWifi = false) }
    }

    /** Asks the phone's on-device recognizer to fetch its language pack (Android 13+). */
    fun downloadOfflineSpeech(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) return false
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        recognizer.triggerModelDownload(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, settings.localeTag())
        )
        recognizer.destroy()
        return true
    }

    companion object {
        private const val BYTES_PER_MB = 1_000_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                val c = app.appContainer
                OfflineViewModel(app, c.localModels, c.settings, c.appScope)
            }
        }
    }
}
