package com.screentalk

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class Provider(val label: String, val keyHint: String, val keyUrl: String) {
    GEMINI("Gemini", "Free key", "aistudio.google.com"),
    CLAUDE("Claude", "API key", "platform.claude.com"),
    OPENAI("ChatGPT", "API key", "platform.openai.com/api-keys"),
}

/** A wake word the user can pick. Presets are offline openWakeWord models; CUSTOM uses Vosk. */
enum class WakeWord(val label: String, val model: String?) {
    HEY_JARVIS("Hey Jarvis", "hey_jarvis_v0.1.onnx"),
    ALEXA("Alexa", "alexa_v0.1.onnx"),
    HEY_MYCROFT("Hey Mycroft", "hey_mycroft_v0.1.onnx"),
    CUSTOM("Custom", null),
}

/** App settings. API keys are encrypted with an Android Keystore AES key before being stored. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("screentalk", Context.MODE_PRIVATE)

    var provider: Provider
        get() = runCatching { Provider.valueOf(prefs.getString("provider", null)!!) }.getOrDefault(Provider.GEMINI)
        set(v) = prefs.edit { putString("provider", v.name) }

    fun key(p: Provider): String = secret(keyPref(p))
    fun setKey(p: Provider, v: String) = putSecret(keyPref(p), v)

    fun model(p: Provider): String =
        prefs.getString(modelPref(p), null)?.takeIf { it.isNotBlank() } ?: defaultModel(p)
    fun setModel(p: Provider, v: String) = prefs.edit { putString(modelPref(p), v.trim()) }

    private fun keyPref(p: Provider) = when (p) {
        Provider.GEMINI -> "gemini_key"; Provider.CLAUDE -> "claude_key"; Provider.OPENAI -> "openai_key"
    }
    private fun modelPref(p: Provider) = when (p) {
        Provider.GEMINI -> "gemini_model"; Provider.CLAUDE -> "claude_model"; Provider.OPENAI -> "openai_model"
    }

    var speakAnswers: Boolean
        get() = prefs.getBoolean("speak", true)
        set(v) = prefs.edit { putBoolean("speak", v) }

    var keepListening: Boolean
        get() = prefs.getBoolean("keep_listening", true)
        set(v) = prefs.edit { putBoolean("keep_listening", v) }

    var wakeEnabled: Boolean
        get() = prefs.getBoolean("wake_enabled", false)
        set(v) = prefs.edit { putBoolean("wake_enabled", v) }

    var wakeWord: WakeWord
        get() = runCatching { WakeWord.valueOf(prefs.getString("wake_word", null)!!) }.getOrDefault(WakeWord.HEY_JARVIS)
        set(v) = prefs.edit { putString("wake_word", v.name) }

    /** The phrase for [WakeWord.CUSTOM], lower-case words, e.g. "hey friday". */
    var customPhrase: String
        get() = prefs.getString("custom_phrase", null).orEmpty()
        set(v) = prefs.edit { putString("custom_phrase", normalizePhrase(v)) }

    /** What to show the user, e.g. "Hey Jarvis" or "Hey Friday". */
    val wakeLabel: String
        get() = if (wakeWord == WakeWord.CUSTOM)
            customPhrase.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }.ifBlank { "your wake word" }
        else wakeWord.label

    /** Wake-word score needed to trigger (lower = more sensitive). */
    var wakeThreshold: Float
        get() = prefs.getFloat("wake_threshold", 0.5f)
        set(v) = prefs.edit { putFloat("wake_threshold", v.coerceIn(0.2f, 0.9f)) }

    var webSearch: Boolean
        get() = prefs.getBoolean("web_search", true)
        set(v) = prefs.edit { putBoolean("web_search", v) }

    /** Silence (ms) after the last word before Jarvis sends what you said. */
    var silenceMs: Long
        get() = prefs.getLong("silence_ms_v2", 3_000L)
        set(v) = prefs.edit { putLong("silence_ms_v2", v.coerceIn(2_000L, 10_000L)) }

    var showVoiceHud: Boolean
        get() = prefs.getBoolean("show_hud", true)
        set(v) = prefs.edit { putBoolean("show_hud", v) }

    /** "auto" (phone language) or a language tag like "hi-IN". */
    var language: String
        get() = prefs.getString("language", "auto") ?: "auto"
        set(v) = prefs.edit { putString("language", v); remove("tts_voice") }

    fun localeTag(): String = if (language == "auto") java.util.Locale.getDefault().toLanguageTag() else language

    /** English name of the chosen language for the prompt, or null for auto. */
    fun languageName(): String? = LANGUAGES.firstOrNull { it.tag == language && it.tag != "auto" }?.english

    var ttsVoice: String?
        get() = prefs.getString("tts_voice", null)
        set(v) = prefs.edit { if (v == null) remove("tts_voice") else putString("tts_voice", v) }

    var speechRate: Float
        get() = prefs.getFloat("speech_rate", 1.0f)
        set(v) = prefs.edit { putFloat("speech_rate", v.coerceIn(0.5f, 2f)) }

    var speechPitch: Float
        get() = prefs.getFloat("speech_pitch", 1.0f)
        set(v) = prefs.edit { putFloat("speech_pitch", v.coerceIn(0.5f, 2f)) }

    /** Stop talking when the user starts speaking. */
    var bargeIn: Boolean
        get() = prefs.getBoolean("barge_in", true)
        set(v) = prefs.edit { putBoolean("barge_in", v) }

    var memoryEnabled: Boolean
        get() = prefs.getBoolean("memory", true)
        set(v) = prefs.edit { putBoolean("memory", v) }

    fun newProvider(): com.screentalk.llm.LlmProvider? {
        val key = activeKey()
        if (key.isBlank()) return null
        if (com.screentalk.BuildConfig.DEBUG && key == "test-fake-stream") return com.screentalk.llm.FakeProvider()
        val model = activeModel()
        return when (provider) {
            Provider.CLAUDE -> com.screentalk.llm.ClaudeProvider(key, model, webSearch)
            Provider.GEMINI -> com.screentalk.llm.GeminiProvider(key, model, webSearch)
            Provider.OPENAI -> com.screentalk.llm.OpenAiProvider(key, model, webSearch)
        }
    }

    fun activeKey(): String = key(provider)
    fun activeModel(): String = model(provider)

    private fun secret(name: String): String =
        prefs.getString(name, null)?.let { KeyCrypto.decrypt(it) }?.let(::cleanKey) ?: ""

    private fun putSecret(name: String, value: String) {
        val v = cleanKey(value)
        prefs.edit { if (v.isEmpty()) remove(name) else putString(name, KeyCrypto.encrypt(v)) }
    }

    companion object {
        /**
         * API keys are plain ASCII with no spaces. Copying from a browser or chat often adds
         * spaces, line breaks, invisible characters or quotes, which make the provider reject it.
         */
        fun cleanKey(raw: String): String =
            raw.filter { it.code in 0x21..0x7E }.trim('"', '\'', '`')

        /** Safe description of a key for diagnostics: prefix and length only. */
        fun fingerprint(key: String): String =
            if (key.isEmpty()) "no key" else "${key.take(6)}… (${key.length} chars)"

        class Language(val tag: String, val label: String, val english: String)

        val LANGUAGES = listOf(
            Language("auto", "Auto (phone language)", "auto"),
            Language("en-IN", "English (India)", "English"),
            Language("en-US", "English (US)", "English"),
            Language("hi-IN", "हिन्दी · Hindi", "Hindi"),
            Language("te-IN", "తెలుగు · Telugu", "Telugu"),
            Language("ta-IN", "தமிழ் · Tamil", "Tamil"),
            Language("kn-IN", "ಕನ್ನಡ · Kannada", "Kannada"),
            Language("ml-IN", "മലയാളം · Malayalam", "Malayalam"),
            Language("mr-IN", "मराठी · Marathi", "Marathi"),
            Language("bn-IN", "বাংলা · Bengali", "Bengali"),
            Language("gu-IN", "ગુજરાતી · Gujarati", "Gujarati"),
        )

        fun defaultModel(p: Provider) = when (p) {
            Provider.GEMINI -> "gemini-flash-latest"
            Provider.CLAUDE -> "claude-opus-5-5"
            Provider.OPENAI -> "gpt-6.1-terra"
        }

        fun normalizePhrase(raw: String): String =
            raw.lowercase().replace(Regex("[^a-z' ]"), " ").split(" ").filter { it.isNotBlank() }.joinToString(" ")
    }
}

private object KeyCrypto {
    private const val ALIAS = "screentalk_api_keys"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(stored: String): String? = runCatching {
        val all = Base64.decode(stored, Base64.NO_WRAP)
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12))
        String(c.doFinal(all, 12, all.size - 12))
    }.getOrNull()
}
