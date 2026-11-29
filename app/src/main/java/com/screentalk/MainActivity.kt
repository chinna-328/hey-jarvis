package com.screentalk

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.screentalk.ui.navigation.JarvisNavHost
import com.screentalk.ui.navigation.Routes
import com.screentalk.ui.theme.AppTheme
import com.screentalk.wake.WakeWordService

/**
 * The Jarvis app: chat history, chats and settings (see [JarvisNavHost]).
 * Opened from the overlay with [EXTRA_CHAT_ID] to show a saved chat.
 *
 * Keep this class name and package: launcher shortcuts and pending intents point to it.
 */
class MainActivity : ComponentActivity() {
    private var nav: NavHostController? = null
    private var pendingIntent: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) pendingIntent = intent
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    val controller = rememberNavController()
                    nav = controller
                    JarvisNavHost(controller)
                    LaunchedEffect(controller) {
                        pendingIntent?.let { route(it, controller) }
                        pendingIntent = null
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        nav?.let { route(intent, it) } ?: run { pendingIntent = intent }
    }

    override fun onResume() {
        super.onResume()
        // Restart wake-word listening if it was on (e.g. after a reboot); Android allows it while the app is open.
        val c = appContainer
        if (c.settings.wakeEnabled && c.systemStatus.micGranted() && !WakeWordService.isRunning) WakeWordService.start(this)
    }

    private fun route(intent: Intent, nav: NavHostController) {
        intent.getStringExtra(EXTRA_CHAT_ID)?.let { nav.navigate(Routes.chat(it)) { launchSingleTop = true } }
    }

    companion object {
        const val EXTRA_CHAT_ID = "chat_id"
    }
}
