package com.screentalk.ui.settings

import android.app.Application
import android.speech.tts.Voice
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.R
import com.screentalk.appContainer
import com.screentalk.core.AppLog
import com.screentalk.core.StringResolver
import com.screentalk.core.SystemStatus
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.Languages
import com.screentalk.data.settings.Provider
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.data.settings.WakeWord
import com.screentalk.llm.AnswerText
import com.screentalk.llm.LlmProviderFactory
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.llm.errorDetail
import com.screentalk.llm.friendlyError
import com.screentalk.voice.VoiceIO
import com.screentalk.wake.TuneProgress
import com.screentalk.wake.VoskModel
import com.screentalk.wake.WakeMeter
import com.screentalk.wake.WakeWordService
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings: AI provider and key, wake word, voice, language, memory, permissions and data. */
@Suppress("TooManyFunctions") // one small handler per setting
class SettingsViewModel(
    private val app: Application,
    private val settings: SettingsRepository,
    private val providers: LlmProviderFactory,
    private val memory: MemoryRepository,
    private val chats: ChatRepository,
    private val status: SystemStatus,
    private val strings: StringResolver
) : ViewModel() {
    private val voice = VoiceIO(app, settings, strings)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private var phraseJob: Job? = null
    private var testJob: Job? = null

    /** Live wake-word score for the Settings meter (0..1). */
    val wakeScore: StateFlow<Float> = WakeMeter.score

    /** The "Tune for my voice" session. */
    val tune: StateFlow<TuneProgress> = WakeMeter.tune

    init {
        viewModelScope.launch { memory.facts.collect { facts -> _state.update { it.copy(memory = facts) } } }
        viewModelScope.launch { WakeMeter.tune.collect { t -> t.threshold?.let(::applyTune) } }
        refreshVoices()
    }

    private fun load() = SettingsUiState(
        userName = settings.userName,
        provider = settings.provider,
        apiKey = settings.activeKey(),
        model = settings.activeModel(),
        wakeEnabled = settings.wakeEnabled,
        wakeRunning = WakeWordService.isRunning,
        wakeLabel = settings.wakeLabel,
        wakeWord = settings.wakeWord,
        customPhrase = settings.customPhrase,
        sensitivity = SENSITIVITY_SUM - settings.wakeThreshold,
        speechModel = ModelDownload(ready = VoskModel.isReady(app)),
        silenceSec = settings.silenceMs / MS_PER_S,
        speakAnswers = settings.speakAnswers,
        keepListening = settings.keepListening,
        voiceCard = settings.showVoiceCard,
        webSearch = settings.webSearch,
        bargeIn = settings.bargeIn,
        smartEndpoint = settings.smartEndpoint,
        fastReplies = settings.fastReplies,
        language = settings.language,
        voice = settings.ttsVoice,
        rate = settings.speechRate,
        pitch = settings.speechPitch,
        memoryEnabled = settings.memoryEnabled,
        summarizeLongChats = settings.summarizeLongChats,
        memory = memory.facts.value,
        permissions = permissions()
    )

    /** Re-check permissions (call on resume and after a permission dialog). Starts the wake word if it was waiting for the mic. */
    fun refresh() {
        if (settings.wakeEnabled && status.micGranted() && !WakeWordService.isRunning) WakeWordService.start(app)
        _state.update { it.copy(permissions = permissions()) }
        refreshVoices()
        watchWakeService()
    }

    private fun permissions() = PermissionStatus(
        mic = status.micGranted(),
        screenAccess = status.screenAccessOn(),
        contacts = status.contactsGranted(),
        notifications = status.notificationsGranted(),
        defaultAssistant = status.isDefaultAssistant()
    )

    fun setUserName(name: String) {
        settings.userName = name
        _state.update { it.copy(userName = name) }
    }

    // ---- AI provider

    fun selectProvider(p: Provider) {
        settings.provider = p
        _state.update { it.copy(provider = p, apiKey = settings.apiKey(p), model = settings.model(p), keyTest = null) }
    }

    fun setApiKey(key: String) {
        settings.setApiKey(_state.value.provider, key)
        _state.update { it.copy(apiKey = key, keyTest = null) }
    }

    fun setModel(model: String) {
        settings.setModel(_state.value.provider, model)
        _state.update { it.copy(model = model) }
    }

    fun testConnection() {
        val provider = settings.provider
        val key = settings.activeKey()
        val model = settings.activeModel()
        if (key.isBlank()) {
            _state.update { it.copy(keyTest = KeyTest(running = false, message = strings.get(R.string.test_need_key))) }
            return
        }
        _state.update { it.copy(keyTest = KeyTest(running = true)) }
        testJob?.cancel()
        testJob = viewModelScope.launch {
            val result = try {
                val reply = providers.create(provider, key, model, settings.webSearch)
                    .answer(ScreenSnapshot.NONE, emptyList(), TEST_PROMPT)
                KeyTest(running = false, ok = true, message = AnswerText.clean(reply.text).ifBlank { strings.get(R.string.test_ok) })
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Show whatever went wrong, with details to help fix the key.
                val info = strings.get(R.string.test_key_info, SettingsRepository.fingerprint(key), model)
                val detail = listOfNotNull(errorDetail(e), info, keyShapeHint(provider, key)).joinToString("\n")
                KeyTest(running = false, ok = false, message = friendlyError(e, strings), detail = detail)
            }
            _state.update { it.copy(keyTest = result) }
        }
    }

    private fun keyShapeHint(p: Provider, key: String): String? = when {
        p == Provider.CLAUDE && !key.startsWith("sk-ant-") -> strings.get(R.string.hint_not_claude_key)
        p == Provider.OPENAI && key.startsWith("sk-ant-") -> strings.get(R.string.hint_claude_key_for_openai)
        p == Provider.OPENAI && !key.startsWith("sk-") -> strings.get(R.string.hint_not_openai_key)
        p == Provider.GEMINI && key.startsWith("sk-") -> strings.get(R.string.hint_not_gemini_key)
        else -> null
    }

    // ---- wake word

    /** Turning on needs the mic (the screen asks for it first, then calls [refresh]). */
    fun setWakeEnabled(on: Boolean) {
        settings.wakeEnabled = on
        if (on) {
            if (status.micGranted()) WakeWordService.start(app)
        } else {
            WakeWordService.stop(app)
        }
        _state.update { it.copy(wakeEnabled = on) }
        watchWakeService()
    }

    fun selectWakeWord(w: WakeWord) {
        settings.wakeWord = w
        _state.update { it.copy(wakeWord = w, wakeLabel = settings.wakeLabel) }
        restartWake()
    }

    /** Applied a moment after typing stops. */
    fun setCustomPhrase(text: String) {
        _state.update { it.copy(customPhrase = text) }
        phraseJob?.cancel()
        phraseJob = viewModelScope.launch {
            delay(PHRASE_DEBOUNCE_MS)
            val phrase = SettingsRepository.normalizePhrase(text)
            val unknown = if (VoskModel.isReady(app)) withContext(Dispatchers.IO) { VoskModel.unknownWords(app, phrase) } else emptyList()
            _state.update { it.copy(unknownWords = unknown) }
            if (phrase != settings.customPhrase) {
                settings.customPhrase = phrase
                _state.update { it.copy(wakeLabel = settings.wakeLabel) }
                if (settings.wakeWord == WakeWord.CUSTOM) restartWake()
            }
        }
    }

    fun setSensitivity(value: Float) = _state.update { it.copy(sensitivity = value) }

    fun commitSensitivity() {
        settings.wakeThreshold = SENSITIVITY_SUM - _state.value.sensitivity
        restartWake()
    }

    /** Start "say the wake word 3 times"; the result sets the sensitivity. */
    fun startTune() {
        _state.update { it.copy(tunedSensitivity = null) }
        WakeMeter.startTune(minThreshold = SENSITIVITY_SUM - MAX_SENSITIVITY, maxThreshold = SENSITIVITY_SUM - MIN_SENSITIVITY)
    }

    fun cancelTune() = WakeMeter.cancelTune()

    private fun applyTune(threshold: Float) {
        WakeMeter.cancelTune()
        settings.wakeThreshold = threshold
        val sensitivity = SENSITIVITY_SUM - settings.wakeThreshold
        _state.update { it.copy(sensitivity = sensitivity, tunedSensitivity = sensitivity) }
        restartWake()
    }

    fun downloadSpeechModel() {
        _state.update { it.copy(speechModel = ModelDownload(progress = 0f)) }
        viewModelScope.launch {
            val ok = try {
                VoskModel.download(app) { p -> _state.update { it.copy(speechModel = ModelDownload(progress = p)) } }
                true
            } catch (e: IOException) {
                AppLog.w("Speech model download failed", e)
                false
            }
            _state.update { it.copy(speechModel = ModelDownload(ready = ok, failed = !ok)) }
            if (ok) {
                setCustomPhrase(_state.value.customPhrase)
                restartWake()
            }
        }
    }

    private fun restartWake() {
        if (settings.wakeEnabled) WakeWordService.restartIfRunning(app)
        watchWakeService()
    }

    /** The service starts asynchronously; check for a few seconds so the "Listening" label is right. */
    private fun watchWakeService() {
        viewModelScope.launch {
            repeat(WAKE_POLLS) {
                _state.update { it.copy(wakeRunning = WakeWordService.isRunning) }
                delay(WAKE_POLL_MS)
            }
        }
    }

    // ---- conversation

    fun setSilence(sec: Float) = _state.update { it.copy(silenceSec = sec) }

    fun commitSilence() {
        settings.silenceMs = (_state.value.silenceSec * MS_PER_S).toLong()
    }

    fun setSpeakAnswers(on: Boolean) = toggle(on, { settings.speakAnswers = it }) { copy(speakAnswers = it) }

    fun setKeepListening(on: Boolean) = toggle(on, { settings.keepListening = it }) { copy(keepListening = it) }

    fun setVoiceCard(on: Boolean) = toggle(on, { settings.showVoiceCard = it }) { copy(voiceCard = it) }

    fun setWebSearch(on: Boolean) = toggle(on, { settings.webSearch = it }) { copy(webSearch = it) }

    fun setBargeIn(on: Boolean) = toggle(on, { settings.bargeIn = it }) { copy(bargeIn = it) }

    fun setSmartEndpoint(on: Boolean) = toggle(on, { settings.smartEndpoint = it }) { copy(smartEndpoint = it) }

    /** Switching models changes what the model field shows. */
    fun setFastReplies(on: Boolean) {
        settings.fastReplies = on
        _state.update { it.copy(fastReplies = on, model = settings.activeModel(), keyTest = null) }
    }

    fun setMemoryEnabled(on: Boolean) = toggle(on, { settings.memoryEnabled = it }) { copy(memoryEnabled = it) }

    fun setSummarizeLongChats(on: Boolean) = toggle(on, { settings.summarizeLongChats = it }) { copy(summarizeLongChats = it) }

    private inline fun toggle(on: Boolean, save: (Boolean) -> Unit, crossinline change: SettingsUiState.(Boolean) -> SettingsUiState) {
        save(on)
        _state.update { it.change(on) }
    }

    // ---- language & voice

    fun setLanguage(tag: String) {
        settings.language = tag // also resets the voice
        _state.update { it.copy(language = tag, voice = null) }
        refreshVoices()
    }

    fun selectVoice(name: String?) {
        settings.ttsVoice = name
        _state.update { it.copy(voice = name) }
        preview()
    }

    /** Speak a sample with [name] (or the current voice) without changing the setting. */
    fun previewVoice(name: String?) {
        val saved = settings.ttsVoice
        settings.ttsVoice = name
        preview()
        settings.ttsVoice = saved
    }

    fun setRate(v: Float) = _state.update { it.copy(rate = v) }

    fun commitRate() {
        settings.speechRate = _state.value.rate
        preview()
    }

    fun setPitch(v: Float) = _state.update { it.copy(pitch = v) }

    fun commitPitch() {
        settings.speechPitch = _state.value.pitch
        preview()
    }

    private fun preview() = voice.preview(Languages.sample(settings.localeTag()))

    private fun refreshVoices() {
        val options = voice.voicesFor(settings.localeTag()).mapIndexed { i, v -> v.toOption(i + 1) }
        _state.update { it.copy(voices = options) }
    }

    private fun Voice.toOption(number: Int) = VoiceOption(
        name = name,
        number = number,
        gender = when {
            name.contains("female", ignoreCase = true) -> Gender.FEMALE
            name.contains("male", ignoreCase = true) -> Gender.MALE
            else -> Gender.UNKNOWN
        },
        online = isNetworkConnectionRequired
    )

    // ---- memory & data

    fun forgetFact(fact: String) = memory.remove(fact)

    fun clearMemory() = memory.clear()

    fun clearHistory() = chats.deleteAll()

    override fun onCleared() {
        voice.release()
        WakeMeter.cancelTune()
    }

    companion object {
        private const val TEST_PROMPT = "Reply with just: Connected."
        const val SENSITIVITY_SUM = 1.1f
        const val MIN_SENSITIVITY = 0.3f
        const val MAX_SENSITIVITY = 0.8f
        private const val MS_PER_S = 1000f
        private const val PHRASE_DEBOUNCE_MS = 1_200L
        private const val WAKE_POLLS = 10
        private const val WAKE_POLL_MS = 300L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app: Application = this[APPLICATION_KEY]!!
                val c = app.appContainer
                SettingsViewModel(app, c.settings, c.providers, c.memory, c.chats, c.systemStatus, c.strings)
            }
        }
    }
}
