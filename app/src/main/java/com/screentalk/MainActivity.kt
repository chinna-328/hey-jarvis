package com.screentalk

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.screentalk.data.ChatStore
import com.screentalk.ui.ChatScreen
import com.screentalk.ui.HomeScreen
import com.screentalk.ui.JarvisState
import com.screentalk.ui.SettingsScreen
import com.screentalk.ui.theme.AppTheme
import com.screentalk.wake.WakeWordService

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)
    private var screen by mutableStateOf<Screen>(Screen.Home)

    private lateinit var voice: VoiceIO
    private lateinit var controller: ChatController

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    /** Mic + notifications for the wake word; starts listening once the mic is allowed. */
    private val wakePermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (micGranted() && SettingsStore(this).wakeEnabled) WakeWordService.start(this)
            resumeTick++
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ChatStore.init(this)
        voice = VoiceIO(this)
        controller = ChatController(this, JarvisState(), voice, lifecycleScope, openSettings = { screen = Screen.Settings })
        handle(intent)
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    val settings = remember { SettingsStore(this) }
                    when (val s = screen) {
                        Screen.Home -> {
                            val missing = remember(resumeTick) { setupMissing(settings) }
                            HomeScreen(
                                setupMissing = missing,
                                wakeLabel = settings.wakeLabel.takeIf { settings.wakeEnabled },
                                onOpenChat = { openChat(it) },
                                onNewChat = {
                                    controller.startBlank()
                                    WakeWordService.hold(HOLD_APP_CHAT, true)
                                    screen = Screen.Chat(null)
                                },
                                onSettings = { screen = Screen.Settings },
                            )
                        }
                        is Screen.Chat -> {
                            BackHandler { leaveChat() }
                            ChatScreen(
                                controller,
                                onBack = { leaveChat() },
                                onDelete = { controller.chatId?.let { ChatStore.delete(it) }; leaveChat() },
                            )
                        }
                        Screen.Settings -> {
                            BackHandler { screen = Screen.Home }
                            SettingsScreen(
                                tick = resumeTick,
                                onBack = { screen = Screen.Home },
                                requestMic = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
                                requestNotifications = { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                requestWakePermissions = {
                                    wakePermissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))
                                },
                                requestContacts = { contactsPermission.launch(Manifest.permission.READ_CONTACTS) },
                                voicesFor = { voice.voicesFor(it) },
                                previewVoice = { voice.preview(it) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Opened from the overlay's "All chats" button, possibly with a chat to show. */
    private fun handle(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_CHAT_ID)
        if (id != null) openChat(id) else if (intent?.getBooleanExtra(EXTRA_SETTINGS, false) == true) screen = Screen.Settings
    }

    private fun openChat(id: String) {
        val chat = ChatStore.load(id) ?: return
        controller.resume(chat)
        WakeWordService.hold(HOLD_APP_CHAT, true) // the in-app mic needs the microphone
        screen = Screen.Chat(id)
    }

    private fun leaveChat() {
        controller.stop()
        WakeWordService.hold(HOLD_APP_CHAT, false)
        screen = Screen.Home
    }

    private fun setupMissing(s: SettingsStore): List<String> = buildList {
        if (s.activeKey().isBlank()) add("Add an API key")
        if (!micGranted()) add("Allow the microphone")
        if (!accessibilityOn()) add("Turn on screen access")
    }

    override fun onResume() {
        super.onResume()
        // Restart wake-word listening if it was on (e.g. after a reboot); allowed while the app is open.
        if (SettingsStore(this).wakeEnabled && micGranted() && !WakeWordService.isRunning) {
            WakeWordService.start(this)
        }
        WakeWordService.hold(HOLD_APP_CHAT, screen is Screen.Chat)
        resumeTick++
    }

    override fun onPause() {
        super.onPause()
        controller.stop()
        WakeWordService.hold(HOLD_APP_CHAT, false)
    }

    override fun onDestroy() {
        voice.release()
        super.onDestroy()
    }

    sealed interface Screen {
        data object Home : Screen
        data class Chat(val id: String?) : Screen
        data object Settings : Screen
    }

    companion object {
        const val EXTRA_CHAT_ID = "chat_id"
        const val EXTRA_SETTINGS = "open_settings"
        private const val HOLD_APP_CHAT = "app_chat"
    }
}

fun Context.accessibilityOn(): Boolean {
    val am = getSystemService(AccessibilityManager::class.java)
    return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
        it.resolveInfo.serviceInfo.packageName == packageName &&
            it.resolveInfo.serviceInfo.name == ScreenReaderService::class.java.name
    }
}

fun Context.micGranted() =
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

fun Context.isAssistant() =
    getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true

fun Context.openFirst(vararg intents: Intent) {
    for (i in intents) {
        if (runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
