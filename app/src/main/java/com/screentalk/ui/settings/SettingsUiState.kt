package com.screentalk.ui.settings

import com.screentalk.data.settings.Languages
import com.screentalk.data.settings.Provider
import com.screentalk.data.settings.WakeWord

/** Result of "Test connection". [detail] is technical (shown in monospace) when the test failed. */
data class KeyTest(val running: Boolean, val ok: Boolean = false, val message: String = "", val detail: String = "")

data class PermissionStatus(
    val mic: Boolean = false,
    val screenAccess: Boolean = false,
    val contacts: Boolean = false,
    val notifications: Boolean = false,
    val defaultAssistant: Boolean = false
)

/** A text-to-speech voice choice; [name] null is the engine's default voice. */
data class VoiceOption(val name: String?, val number: Int = 0, val gender: Gender = Gender.UNKNOWN, val online: Boolean = false)

enum class Gender { FEMALE, MALE, UNKNOWN }

/** Custom wake phrase model download: null = idle, else progress 0..1. */
data class ModelDownload(val ready: Boolean = false, val progress: Float? = null, val failed: Boolean = false)

data class SettingsUiState(
    val userName: String = "",
    val provider: Provider = Provider.GEMINI,
    val apiKey: String = "",
    val model: String = "",
    val keyTest: KeyTest? = null,
    val wakeEnabled: Boolean = false,
    val wakeRunning: Boolean = false,
    val wakeLabel: String? = null,
    val wakeWord: WakeWord = WakeWord.HEY_JARVIS,
    val customPhrase: String = "",
    val unknownWords: List<String> = emptyList(),
    val sensitivity: Float = 0.6f,
    /** Set when "Tune for my voice" just finished. */
    val tunedSensitivity: Float? = null,
    val speechModel: ModelDownload = ModelDownload(),
    val silenceSec: Float = 3f,
    val speakAnswers: Boolean = true,
    val keepListening: Boolean = true,
    val voiceCard: Boolean = true,
    val webSearch: Boolean = true,
    val bargeIn: Boolean = true,
    val smartEndpoint: Boolean = true,
    val fastReplies: Boolean = true,
    val language: String = Languages.AUTO,
    val voice: String? = null,
    val voices: List<VoiceOption> = emptyList(),
    val rate: Float = 1f,
    val pitch: Float = 1f,
    val memoryEnabled: Boolean = true,
    val summarizeLongChats: Boolean = true,
    val memory: List<String> = emptyList(),
    val permissions: PermissionStatus = PermissionStatus()
)
