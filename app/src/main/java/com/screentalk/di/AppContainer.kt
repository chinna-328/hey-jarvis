package com.screentalk.di

import android.content.Context
import com.screentalk.ScreenReaderService
import com.screentalk.actions.ActionDeps
import com.screentalk.actions.ActionExecutor
import com.screentalk.actions.PhoneActions
import com.screentalk.automation.AutoReplier
import com.screentalk.automation.BusyPolicy
import com.screentalk.automation.CalendarTrigger
import com.screentalk.automation.DefaultRoutines
import com.screentalk.automation.ModeNotifier
import com.screentalk.automation.ModeRepository
import com.screentalk.automation.RoutineRepository
import com.screentalk.calls.CallAssistant
import com.screentalk.capture.ScreenPrivacy
import com.screentalk.conversation.ConversationDeps
import com.screentalk.core.AndroidStrings
import com.screentalk.core.StringResolver
import com.screentalk.core.SystemStatus
import com.screentalk.core.crypto.EncryptedFiles
import com.screentalk.core.crypto.KeystoreDataCipher
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.retention.Retention
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.llm.LlmProviderFactory
import com.screentalk.notify.MessageInbox
import com.screentalk.ui.lock.AppLockState
import java.io.File

/**
 * Manual dependency injection: the app's long-lived objects, created once per process.
 * Activities, services and ViewModels get them from here instead of constructing their own.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val strings: StringResolver = AndroidStrings(app)
    val settings = SettingsRepository(app)

    /** Everything Jarvis stores about the user goes through this (AES-256, Keystore key). */
    val files = EncryptedFiles(KeystoreDataCipher)
    val chats = ChatRepository(File(app.filesDir, "chats"), files)
    val memory = MemoryRepository(File(app.filesDir, "memory.json"), files)
    val providers = LlmProviderFactory(settings)
    val activity = ActivityLog(File(app.filesDir, "activity.json"), files)

    // Automation: modes, auto-replies, calls and messages.
    val modes = ModeRepository(settings)
    val modeNotifier = ModeNotifier(app, settings).also { n ->
        n.createChannels()
        modes.onChange(n::onModeChanged)
        // Updates and reboots clear notifications: show the mode again if one is on.
        if (modes.mode.value != com.screentalk.automation.Mode.OFF) n.onModeChanged(modes.mode.value)
    }
    val inbox = MessageInbox()
    private val busyPolicy = BusyPolicy()
    val autoReplier = AutoReplier(settings, modes, busyPolicy, activity, strings, modeNotifier)
    val calls = CallAssistant(app, settings, modes, busyPolicy, autoReplier, activity)
    val calendarTrigger = CalendarTrigger(app, settings, modes)
    val routines = RoutineRepository(File(app.filesDir, "routines.json"), files, DefaultRoutines.create(strings))

    val actions: ActionExecutor = PhoneActions(
        app,
        ActionDeps(memory, strings, settings, activity, inbox, modes, calls, ServiceScreenTasks) { action ->
            ScreenReaderService.instance?.performGlobalAction(action) == true
        }
    )
    val systemStatus = SystemStatus(app)
    val screenPrivacy = ScreenPrivacy(settings, strings)
    val retention = Retention(settings, chats).apply { register(activity::deleteOlderThan) }
    val appLock = AppLockState()

    /** What a conversation needs (overlay, assistant and in-app chats share these). */
    fun conversationDeps() = ConversationDeps(settings, chats, memory, providers, actions, strings, routines = routines)
}

/** [ScreenTasks] through the running accessibility service. */
private object ServiceScreenTasks : com.screentalk.actions.ScreenTasks {
    override fun start(goal: String) = ScreenReaderService.instance?.startAgent(goal) == true

    override fun tapSend(pkg: String, onDone: (Boolean) -> Unit) = ScreenReaderService.instance?.tapSend(pkg, onDone) != null
}
