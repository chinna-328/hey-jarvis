package com.screentalk.ui.navigation

import com.screentalk.ui.chat.ChatViewModel
import com.screentalk.ui.settings.SettingsPage

/** The app's screens. A new chat is the start screen, like ChatGPT. */
object Routes {
    const val CHATS = "chats"
    const val SETTINGS = "settings"
    const val AUTOMATION = "automation"
    const val SETTINGS_PAGE_ARG = "page"
    const val SETTINGS_PAGE_PATTERN = "settings/{$SETTINGS_PAGE_ARG}"
    private const val CHAT = "chat"
    const val CHAT_PATTERN = "$CHAT?${ChatViewModel.ARG_CHAT_ID}={${ChatViewModel.ARG_CHAT_ID}}"

    /** A saved chat, or a new one when [id] is null. */
    fun chat(id: String?) = if (id == null) CHAT else "$CHAT?${ChatViewModel.ARG_CHAT_ID}=$id"

    fun settingsPage(page: SettingsPage) = "settings/${page.route}"
}
