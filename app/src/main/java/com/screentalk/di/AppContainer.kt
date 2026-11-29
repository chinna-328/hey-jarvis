package com.screentalk.di

import android.content.Context
import com.screentalk.actions.ActionExecutor
import com.screentalk.actions.PhoneActions
import com.screentalk.core.AndroidStrings
import com.screentalk.core.StringResolver
import com.screentalk.core.SystemStatus
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.llm.LlmProviderFactory
import java.io.File

/**
 * Manual dependency injection: the app's long-lived objects, created once per process.
 * Activities, services and ViewModels get them from here instead of constructing their own.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val strings: StringResolver = AndroidStrings(app)
    val settings = SettingsRepository(app)
    val chats = ChatRepository(File(app.filesDir, "chats"))
    val memory = MemoryRepository(File(app.filesDir, "memory.json"))
    val providers = LlmProviderFactory(settings)
    val actions: ActionExecutor = PhoneActions(app, memory, strings)
    val systemStatus = SystemStatus(app)
}
