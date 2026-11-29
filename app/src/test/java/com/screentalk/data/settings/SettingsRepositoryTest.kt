package com.screentalk.data.settings

import com.screentalk.testing.FakeSecrets
import com.screentalk.testing.InMemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {
    private val prefs = InMemoryPrefs()
    private val settings = SettingsRepository(prefs, FakeSecrets)

    @Test
    fun apiKeysAreCleanedAndNeverStoredInPlainText() {
        settings.setApiKey(Provider.CLAUDE, "  \"sk-ant-abc​123\"\n")
        assertEquals("sk-ant-abc123", settings.apiKey(Provider.CLAUDE))
        assertFalse(prefs.all.values.any { it.toString().contains("sk-ant-abc123") })
        settings.setApiKey(Provider.CLAUDE, "   ")
        assertEquals("", settings.apiKey(Provider.CLAUDE))
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun eachProviderKeepsItsOwnKeyAndModel() {
        settings.setApiKey(Provider.GEMINI, "g-key")
        settings.setApiKey(Provider.OPENAI, "sk-o")
        settings.setModel(Provider.OPENAI, " gpt-custom ")
        settings.provider = Provider.OPENAI
        assertEquals("sk-o", settings.activeKey())
        assertEquals("gpt-custom", settings.activeModel())
        settings.provider = Provider.GEMINI
        assertEquals("g-key", settings.activeKey())
        assertEquals(Provider.GEMINI.defaultModel, settings.activeModel())
    }

    @Test
    fun silenceAndThresholdAreClamped() {
        assertEquals(SettingsRepository.DEFAULT_SILENCE_MS, settings.silenceMs)
        settings.silenceMs = 60_000
        assertEquals(SettingsRepository.MAX_SILENCE_MS, settings.silenceMs)
        settings.wakeThreshold = 0f
        assertEquals(SettingsRepository.MIN_THRESHOLD, settings.wakeThreshold)
    }

    @Test
    fun customWakeWordLabel() {
        settings.wakeWord = WakeWord.CUSTOM
        assertNull(settings.wakeLabel)
        settings.customPhrase = "  Hey, FRIDAY!! "
        assertEquals("hey friday", settings.customPhrase)
        assertEquals("Hey Friday", settings.wakeLabel)
    }

    @Test
    fun changingLanguageResetsVoice() {
        settings.ttsVoice = "hi-in-x-female"
        settings.language = "te-IN"
        assertNull(settings.ttsVoice)
        assertEquals("te-IN", settings.localeTag())
        assertEquals("Telugu", settings.languageName())
        settings.language = Languages.AUTO
        assertNull(settings.languageName())
    }
}
