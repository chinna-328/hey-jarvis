package com.screentalk

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.screentalk.ui.lock.AppLock
import com.screentalk.ui.lock.AppLockState
import com.screentalk.ui.lock.LockScreen
import com.screentalk.ui.navigation.JarvisNavHost
import com.screentalk.ui.navigation.Routes
import com.screentalk.ui.theme.AppTheme
import com.screentalk.wake.WakeWordService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The Jarvis app: chat history, chats and settings (see [JarvisNavHost]).
 * Opened from the overlay with [EXTRA_CHAT_ID] to show a saved chat.
 * With the app lock on, it's covered by [LockScreen] until fingerprint, face or PIN.
 *
 * Keep this class name and package: launcher shortcuts and pending intents point to it.
 */
class MainActivity : FragmentActivity() {
    private var nav: NavHostController? = null
    private var pendingIntent: Intent? = null
    private val lockState: AppLockState get() = appContainer.appLock // survives rotation
    private val locked = mutableStateOf(false)
    private var prompting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) pendingIntent = intent
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    val controller = rememberNavController()
                    nav = controller
                    Box {
                        JarvisNavHost(controller)
                        if (locked.value) LockScreen(onUnlock = ::askToUnlock)
                    }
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

    override fun onStart() {
        super.onStart()
        lockState.onForeground(System.currentTimeMillis())
        val lockOn = appContainer.settings.appLock && AppLock.available(this)
        // Keep Jarvis out of screenshots and the recents preview while the lock is on.
        if (lockOn) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        locked.value = lockState.locked(lockOn)
        if (locked.value) askToUnlock()
        lifecycleScope.launch(Dispatchers.IO) { appContainer.retention.run() } // auto-delete old chats
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) lockState.onBackground(System.currentTimeMillis())
    }

    /** Called after turning the lock on in Settings: the user just proved it's them. */
    fun markUnlocked() = lockState.unlock()

    private fun askToUnlock() {
        if (prompting) return
        prompting = true
        AppLock.prompt(this) { ok ->
            prompting = false
            if (ok) {
                lockState.unlock()
                locked.value = false
            }
        }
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
