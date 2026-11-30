package com.screentalk.ui.settings

import androidx.annotation.StringRes
import com.screentalk.R

/** The pages under Settings, each reusing the existing sections (see SettingsPageScreen). */
enum class SettingsPage(@param:StringRes val title: Int, @param:StringRes val keywords: Int) {
    ACCOUNT(R.string.page_account, R.string.kw_account),
    PROVIDER(R.string.settings_ai, R.string.kw_provider),
    AUTOMATION(R.string.automation_title, R.string.kw_automation),
    VOICE(R.string.page_voice, R.string.kw_voice),
    OFFLINE(R.string.page_offline, R.string.kw_offline),
    WAKE(R.string.settings_wake, R.string.kw_wake),
    MEMORY(R.string.settings_memory, R.string.kw_memory),
    PERMISSIONS(R.string.settings_permissions, R.string.kw_permissions),
    PRIVACY(R.string.page_privacy, R.string.kw_privacy),
    DATA(R.string.page_data, R.string.kw_data);

    val route: String get() = name.lowercase()

    companion object {
        fun fromRoute(route: String?) = entries.firstOrNull { it.route == route }
    }
}

/** A page as Settings search sees it: its title and its keywords, already localized. */
data class SettingsEntry(val page: SettingsPage, val title: String, val keywords: String)

/**
 * "Search settings": every word typed must start a word in the page's title or keywords, so
 * "lock" finds Privacy and "speak sp" finds Voice. A blank query shows everything.
 */
fun filterSettings(entries: List<SettingsEntry>, query: String): List<SettingsEntry> {
    val words = query.lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return entries
    return entries.filter { e ->
        val haystack = (e.title + " " + e.keywords).lowercase().split(Regex("""[^\p{L}\p{N}]+"""))
        words.all { w -> haystack.any { it.startsWith(w) } }
    }
}
