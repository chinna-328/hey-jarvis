package com.screentalk.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.screentalk.automation.Audience
import com.screentalk.automation.Mode
import com.screentalk.automation.ModeSource
import java.util.Locale

/** Encrypts secrets (API keys) before they are stored. */
interface SecretStore {
    fun encrypt(plain: String): String

    fun decrypt(stored: String): String?
}

/** [SecretStore] backed by the Android Keystore. */
object KeystoreSecretStore : SecretStore {
    override fun encrypt(plain: String) = KeyCrypto.encrypt(plain)

    override fun decrypt(stored: String) = KeyCrypto.decrypt(stored)
}

/**
 * App settings, stored in SharedPreferences. API keys are encrypted (see [SecretStore]) before
 * being stored. One instance per process (see [com.screentalk.di.AppContainer]).
 */
class SettingsRepository(
    private val prefs: SharedPreferences,
    private val secrets: SecretStore = KeystoreSecretStore
) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    var provider: Provider
        get() = enumOrDefault(prefs.getString(KEY_PROVIDER, null), Provider.GEMINI)
        set(value) = prefs.edit { putString(KEY_PROVIDER, value.name) }

    fun apiKey(p: Provider): String = prefs.getString(keyPref(p), null)?.let(secrets::decrypt)?.let(::cleanKey).orEmpty()

    fun setApiKey(p: Provider, value: String) {
        val clean = cleanKey(value)
        prefs.edit { if (clean.isEmpty()) remove(keyPref(p)) else putString(keyPref(p), secrets.encrypt(clean)) }
    }

    /** The model the user typed; else the fast one with "Fast replies"; else the provider's default. */
    fun model(p: Provider): String = prefs.getString(modelPref(p), null)?.takeIf { it.isNotBlank() && it != p.defaultModel }
        ?: p.fastModel?.takeIf { fastReplies }
        ?: p.defaultModel

    fun setModel(p: Provider, value: String) = prefs.edit { putString(modelPref(p), value.trim()) }

    fun activeKey(): String = apiKey(provider)

    fun activeModel(): String = model(provider)

    var speakAnswers: Boolean
        get() = prefs.getBoolean(KEY_SPEAK, true)
        set(value) = prefs.edit { putBoolean(KEY_SPEAK, value) }

    var keepListening: Boolean
        get() = prefs.getBoolean(KEY_KEEP_LISTENING, true)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_LISTENING, value) }

    var showVoiceCard: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CARD, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_CARD, value) }

    var webSearch: Boolean
        get() = prefs.getBoolean(KEY_WEB, true)
        set(value) = prefs.edit { putBoolean(KEY_WEB, value) }

    /** Stop talking when the user starts speaking. */
    var bargeIn: Boolean
        get() = prefs.getBoolean(KEY_BARGE_IN, true)
        set(value) = prefs.edit { putBoolean(KEY_BARGE_IN, value) }

    var memoryEnabled: Boolean
        get() = prefs.getBoolean(KEY_MEMORY, true)
        set(value) = prefs.edit { putBoolean(KEY_MEMORY, value) }

    /** Answer short commands and questions as soon as the user stops (see SmartEndpoint). */
    var smartEndpoint: Boolean
        get() = prefs.getBoolean(KEY_SMART_ENDPOINT, true)
        set(value) = prefs.edit { putBoolean(KEY_SMART_ENDPOINT, value) }

    /** Use the provider's faster model unless the user typed a model name. */
    var fastReplies: Boolean
        get() = prefs.getBoolean(KEY_FAST, true)
        set(value) = prefs.edit { putBoolean(KEY_FAST, value) }

    /** Fold the older part of long chats into a summary (like ChatGPT's context window). */
    var summarizeLongChats: Boolean
        get() = prefs.getBoolean(KEY_SUMMARIZE_CHATS, true)
        set(value) = prefs.edit { putBoolean(KEY_SUMMARIZE_CHATS, value) }

    /** Allow the offline model download on mobile data (else Wi-Fi only). */
    var modelOnMobileData: Boolean
        get() = prefs.getBoolean(KEY_MODEL_MOBILE, false)
        set(value) = prefs.edit { putBoolean(KEY_MODEL_MOBILE, value) }

    /** Silence (ms) after the last word before Jarvis sends what was said. */
    var silenceMs: Long
        get() = prefs.getLong(KEY_SILENCE, DEFAULT_SILENCE_MS)
        set(value) = prefs.edit { putLong(KEY_SILENCE, value.coerceIn(MIN_SILENCE_MS, MAX_SILENCE_MS)) }

    // ---- wake word

    var wakeEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_WAKE_ENABLED, value) }

    var wakeWord: WakeWord
        get() = enumOrDefault(prefs.getString(KEY_WAKE_WORD, null), WakeWord.HEY_JARVIS)
        set(value) = prefs.edit { putString(KEY_WAKE_WORD, value.name) }

    /** The phrase for [WakeWord.CUSTOM]: lower-case words, e.g. "hey friday". */
    var customPhrase: String
        get() = prefs.getString(KEY_CUSTOM_PHRASE, null).orEmpty()
        set(value) = prefs.edit { putString(KEY_CUSTOM_PHRASE, normalizePhrase(value)) }

    /** Wake-word score needed to trigger (lower = more sensitive). */
    var wakeThreshold: Float
        get() = prefs.getFloat(KEY_WAKE_THRESHOLD, DEFAULT_THRESHOLD)
        set(value) = prefs.edit { putFloat(KEY_WAKE_THRESHOLD, value.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)) }

    /** What to show the user, e.g. "Hey Jarvis" or "Hey Friday"; null if a custom phrase isn't set yet. */
    val wakeLabel: String?
        get() = if (wakeWord == WakeWord.CUSTOM) {
            customPhrase.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }.ifBlank { null }
        } else {
            wakeWord.label
        }

    // ---- language & voice

    /** [Languages.AUTO] or a language tag like "hi-IN". Changing it resets the chosen voice. */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, Languages.AUTO) ?: Languages.AUTO
        set(value) = prefs.edit {
            putString(KEY_LANGUAGE, value)
            remove(KEY_TTS_VOICE)
        }

    fun localeTag(): String = if (language == Languages.AUTO) Locale.getDefault().toLanguageTag() else language

    /** English name of the chosen language for the prompt, or null for auto. */
    fun languageName(): String? = Languages.ALL.firstOrNull { it.tag == language && it.tag != Languages.AUTO }?.english

    var ttsVoice: String?
        get() = prefs.getString(KEY_TTS_VOICE, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_TTS_VOICE) else putString(KEY_TTS_VOICE, value) }

    var speechRate: Float
        get() = prefs.getFloat(KEY_RATE, 1f)
        set(value) = prefs.edit { putFloat(KEY_RATE, value.coerceIn(MIN_VOICE_SCALE, MAX_VOICE_SCALE)) }

    var speechPitch: Float
        get() = prefs.getFloat(KEY_PITCH, 1f)
        set(value) = prefs.edit { putFloat(KEY_PITCH, value.coerceIn(MIN_VOICE_SCALE, MAX_VOICE_SCALE)) }

    /** The user's name, for the profile avatar's initials. */
    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_USER_NAME, value.trim().take(MAX_NAME)) }

    // ---- automation

    var confirmMode: ConfirmMode
        get() = enumOrDefault(prefs.getString(KEY_CONFIRM, null), ConfirmMode.COUNTDOWN)
        set(value) = prefs.edit { putString(KEY_CONFIRM, value.name) }

    var mode: Mode
        get() = enumOrDefault(prefs.getString(KEY_MODE, null), Mode.OFF)
        set(value) = prefs.edit { putString(KEY_MODE, value.name) }

    /** When the current mode started (ms); messages from before it get no auto-reply. */
    var modeSince: Long
        get() = prefs.getLong(KEY_MODE_SINCE, 0L)
        set(value) = prefs.edit { putLong(KEY_MODE_SINCE, value) }

    var modeSource: ModeSource
        get() = enumOrDefault(prefs.getString(KEY_MODE_SOURCE, null), ModeSource.USER)
        set(value) = prefs.edit { putString(KEY_MODE_SOURCE, value.name) }

    var autoReplyAudience: Audience
        get() = enumOrDefault(prefs.getString(KEY_AUDIENCE, null), Audience.EVERYONE)
        set(value) = prefs.edit { putString(KEY_AUDIENCE, value.name) }

    /** Reply to messages (WhatsApp, SMS…) while a mode is on. */
    var autoReplyMessages: Boolean
        get() = prefs.getBoolean(KEY_REPLY_MESSAGES, true)
        set(value) = prefs.edit { putBoolean(KEY_REPLY_MESSAGES, value) }

    /** Reject calls with a text while a mode is on (needs Jarvis as the caller ID app). */
    var autoReplyCalls: Boolean
        get() = prefs.getBoolean(KEY_REPLY_CALLS, true)
        set(value) = prefs.edit { putBoolean(KEY_REPLY_CALLS, value) }

    /** Say who's calling and listen for "answer" / "reject" / "busy". */
    var announceCalls: Boolean
        get() = prefs.getBoolean(KEY_ANNOUNCE, false)
        set(value) = prefs.edit { putBoolean(KEY_ANNOUNCE, value) }

    /** Custom reply text with "{mode}"; null = the default for the phone's language. */
    var callReply: String?
        get() = prefs.getString(KEY_CALL_REPLY, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit { putString(KEY_CALL_REPLY, value) }

    var messageReply: String?
        get() = prefs.getString(KEY_MESSAGE_REPLY, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit { putString(KEY_MESSAGE_REPLY, value) }

    /** Bluetooth address of the car: Driving mode while it's connected. */
    var carDevice: String?
        get() = prefs.getString(KEY_CAR, null)
        set(value) = prefs.edit { putString(KEY_CAR, value) }

    var carDeviceName: String?
        get() = prefs.getString(KEY_CAR_NAME, null)
        set(value) = prefs.edit { putString(KEY_CAR_NAME, value) }

    /** Meeting mode during busy calendar events. */
    var calendarMeetings: Boolean
        get() = prefs.getBoolean(KEY_CALENDAR, false)
        set(value) = prefs.edit { putBoolean(KEY_CALENDAR, value) }

    /** Jarvis turned Do Not Disturb on for a mode, so it may turn it off again. */
    var dndByJarvis: Boolean
        get() = prefs.getBoolean(KEY_DND_BY_JARVIS, false)
        set(value) = prefs.edit { putBoolean(KEY_DND_BY_JARVIS, value) }

    // ---- privacy

    /** Ask for fingerprint, face or PIN when opening the Jarvis app. */
    var appLock: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK, false)
        set(value) = prefs.edit { putBoolean(KEY_APP_LOCK, value) }

    /** Apps the user added to the never-read list (on top of the built-in banking/password apps). */
    var privateApps: Set<String>
        get() = prefs.getStringSet(KEY_PRIVATE_APPS, null)?.toSet().orEmpty()
        set(value) = prefs.edit { putStringSet(KEY_PRIVATE_APPS, value.toSet()) }

    /** Delete chats, photos and the activity log after this many days; 0 = keep forever. */
    var retentionDays: Int
        get() = prefs.getInt(KEY_RETENTION, 0)
        set(value) = prefs.edit { putInt(KEY_RETENTION, value.coerceAtLeast(0)) }

    private fun keyPref(p: Provider) = "${p.name.lowercase()}_key"

    private fun modelPref(p: Provider) = "${p.name.lowercase()}_model"

    companion object {
        private const val PREFS = "screentalk"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_SPEAK = "speak"
        private const val KEY_KEEP_LISTENING = "keep_listening"
        private const val KEY_SHOW_CARD = "show_hud"
        private const val KEY_WEB = "web_search"
        private const val KEY_BARGE_IN = "barge_in"
        private const val KEY_MEMORY = "memory"
        private const val KEY_SILENCE = "silence_ms_v2"
        private const val KEY_WAKE_ENABLED = "wake_enabled"
        private const val KEY_WAKE_WORD = "wake_word"
        private const val KEY_CUSTOM_PHRASE = "custom_phrase"
        private const val KEY_WAKE_THRESHOLD = "wake_threshold"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_TTS_VOICE = "tts_voice"
        private const val KEY_RATE = "speech_rate"
        private const val KEY_PITCH = "speech_pitch"
        private const val KEY_APP_LOCK = "app_lock"
        private const val KEY_SMART_ENDPOINT = "smart_endpoint"
        private const val KEY_FAST = "fast_replies"
        private const val KEY_MODEL_MOBILE = "model_mobile_data"
        private const val KEY_SUMMARIZE_CHATS = "summarize_long_chats"
        private const val KEY_USER_NAME = "user_name"
        private const val MAX_NAME = 60
        private const val KEY_CONFIRM = "confirm_mode"
        private const val KEY_MODE = "mode"
        private const val KEY_DND_BY_JARVIS = "dnd_by_jarvis"
        private const val KEY_CAR = "car_device"
        private const val KEY_CAR_NAME = "car_device_name"
        private const val KEY_CALENDAR = "calendar_meetings"
        private const val KEY_MODE_SOURCE = "mode_source"
        private const val KEY_MODE_SINCE = "mode_since"
        private const val KEY_AUDIENCE = "auto_reply_audience"
        private const val KEY_REPLY_MESSAGES = "auto_reply_messages"
        private const val KEY_REPLY_CALLS = "auto_reply_calls"
        private const val KEY_ANNOUNCE = "announce_calls"
        private const val KEY_CALL_REPLY = "call_reply"
        private const val KEY_MESSAGE_REPLY = "message_reply"
        private const val KEY_PRIVATE_APPS = "private_apps"
        private const val KEY_RETENTION = "retention_days"

        /** Choices for [retentionDays]. */
        val RETENTION_CHOICES = listOf(0, 7, 30, 90)

        const val DEFAULT_SILENCE_MS = 3_000L
        const val MIN_SILENCE_MS = 2_000L
        const val MAX_SILENCE_MS = 10_000L
        const val DEFAULT_THRESHOLD = 0.5f
        const val MIN_THRESHOLD = 0.2f
        const val MAX_THRESHOLD = 0.9f
        const val MIN_VOICE_SCALE = 0.5f
        const val MAX_VOICE_SCALE = 2f
        private const val FINGERPRINT_CHARS = 6
        private const val PRINTABLE_ASCII_START = 0x21
        private const val PRINTABLE_ASCII_END = 0x7E

        /**
         * API keys are plain ASCII with no spaces. Copying from a browser or chat often adds spaces,
         * line breaks, invisible characters or quotes, which make the provider reject the key.
         */
        fun cleanKey(raw: String): String = raw.filter { it.code in PRINTABLE_ASCII_START..PRINTABLE_ASCII_END }.trim('"', '\'', '`')

        /** Safe description of a key for diagnostics: prefix and length only. */
        fun fingerprint(key: String): String = if (key.isEmpty()) "—" else "${key.take(FINGERPRINT_CHARS)}… (${key.length})"

        fun normalizePhrase(raw: String): String = raw.lowercase().replace(Regex("[^a-z' ]"), " ")
            .split(" ").filter { it.isNotBlank() }.joinToString(" ")

        private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
            name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default
    }
}
