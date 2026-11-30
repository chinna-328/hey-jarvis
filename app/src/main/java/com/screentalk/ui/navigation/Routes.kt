package com.screentalk.ui.navigation

import com.screentalk.ui.chat.ChatViewModel

/** The app's screens. */
object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val AUTOMATION = "automation"
    private const val CHAT = "chat"
    const val CHAT_PATTERN = "$CHAT?${ChatViewModel.ARG_CHAT_ID}={${ChatViewModel.ARG_CHAT_ID}}"

    /** A saved chat, or a new one when [id] is null. */
    fun chat(id: String?) = if (id == null) CHAT else "$CHAT?${ChatViewModel.ARG_CHAT_ID}=$id"
}
