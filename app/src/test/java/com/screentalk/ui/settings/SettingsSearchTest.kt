package com.screentalk.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSearchTest {
    private val entries = listOf(
        SettingsEntry(SettingsPage.VOICE, "Voice and language", "speak speed pitch hindi"),
        SettingsEntry(SettingsPage.PRIVACY, "Privacy and security", "lock fingerprint banking"),
        SettingsEntry(SettingsPage.WAKE, "Wake word", "hey jarvis sensitivity")
    )

    private fun find(q: String) = filterSettings(entries, q).map { it.page }

    @Test
    fun matchesTitlesAndKeywordsByWordStart() {
        assertEquals(entries.map { it.page }, find(""))
        assertEquals(listOf(SettingsPage.PRIVACY), find("lock"))
        assertEquals(listOf(SettingsPage.PRIVACY), find("Finger"))
        assertEquals(listOf(SettingsPage.VOICE), find("voice sp"))
        assertEquals(listOf(SettingsPage.WAKE), find("jarvis"))
        assertEquals(emptyList<SettingsPage>(), find("ock")) // middle of a word doesn't count
        assertEquals(emptyList<SettingsPage>(), find("voice lock"))
    }
}
