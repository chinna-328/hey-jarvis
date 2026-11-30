package com.screentalk.data.settings

/**
 * AI provider the user picked. [keyUrl] is where to get an API key. [fastModel] is used with "Fast
 * replies" when the user hasn't typed a model (null: [defaultModel] is already fast).
 */
enum class Provider(val label: String, val keyUrl: String, val defaultModel: String, val fastModel: String? = null) {
    GEMINI("Gemini", "aistudio.google.com", "gemini-flash-latest"),
    CLAUDE("Claude", "platform.claude.com", "claude-opus-5-5", fastModel = "claude-haiku-5-5"),
    OPENAI("ChatGPT", "platform.openai.com/api-keys", "gpt-6.1-terra")
}

/** A wake word the user can pick. Presets are offline openWakeWord models; [CUSTOM] uses Vosk. */
enum class WakeWord(val label: String, val model: String?) {
    HEY_JARVIS("Hey Jarvis", "hey_jarvis_v0.1.onnx"),
    ALEXA("Alexa", "alexa_v0.1.onnx"),
    HEY_MYCROFT("Hey Mycroft", "hey_mycroft_v0.1.onnx"),
    CUSTOM("Custom", null)
}

/** A language for speech recognition, text-to-speech and replies. [tag] is a BCP-47 tag or "auto". */
data class Language(val tag: String, val label: String, val english: String)

object Languages {
    const val AUTO = "auto"

    /** Native names are content (shown as-is in every UI language). */
    val ALL = listOf(
        Language(AUTO, "", "auto"),
        Language("en-IN", "English (India)", "English"),
        Language("en-US", "English (US)", "English"),
        Language("hi-IN", "हिन्दी · Hindi", "Hindi"),
        Language("te-IN", "తెలుగు · Telugu", "Telugu"),
        Language("ta-IN", "தமிழ் · Tamil", "Tamil"),
        Language("kn-IN", "ಕನ್ನಡ · Kannada", "Kannada"),
        Language("ml-IN", "മലയാളം · Malayalam", "Malayalam"),
        Language("mr-IN", "मराठी · Marathi", "Marathi"),
        Language("bn-IN", "বাংলা · Bengali", "Bengali"),
        Language("gu-IN", "ગુજરાતી · Gujarati", "Gujarati")
    )

    /** A short greeting used to preview a voice. */
    fun sample(tag: String): String = when (tag.substringBefore('-')) {
        "hi" -> "नमस्ते, मैं जार्विस हूँ।"
        "te" -> "నమస్తే, నేను జార్విస్."
        "ta" -> "வணக்கம், நான் ஜார்விஸ்."
        "kn" -> "ನಮಸ್ಕಾರ, ನಾನು ಜಾರ್ವಿಸ್."
        "ml" -> "നമസ്കാരം, ഞാൻ ജാർവിസ്."
        "mr" -> "नमस्कार, मी जार्विस आहे."
        "bn" -> "নমস্কার, আমি জার্ভিস।"
        "gu" -> "નમસ્તે, હું જાર્વિસ છું."
        else -> "Hi, I'm Jarvis. How can I help?"
    }
}

/** What happens before Jarvis calls or texts someone. */
enum class ConfirmMode {
    /** Say "Calling Mom…", then do it unless the user says "cancel" within 3 seconds. */
    COUNTDOWN,

    /** Ask "Call Mom?" and only do it after "yes". */
    ASK,

    /** Open the dialer or message screen with everything filled in; the user taps Call or Send. */
    SCREEN
}
