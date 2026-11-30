package com.screentalk.wake

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.screentalk.BuildConfig
import com.screentalk.R
import com.screentalk.ScreenReaderService
import com.screentalk.appContainer
import com.screentalk.core.AppLog
import java.io.IOException

/**
 * Foreground service that listens for the chosen wake word, fully offline ([WakeDetector]).
 * It lets go of the microphone while a conversation, the chat panel or the assistant uses it.
 *
 * Keep this class name and package: it's referenced by notifications Android may still hold.
 */
class WakeWordService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    private var listener: WakeListener? = null
    private var debugReceiver: BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WakeNotifications.createChannels(this)
        if (BuildConfig.DEBUG) registerDebugTrigger()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            appContainer.settings.wakeEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(
                WakeNotifications.LISTENING_ID,
                WakeNotifications.listening(this, appContainer.settings.wakeLabel),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+): a microphone service may only start while the app is in use.
            AppLog.w("Wake word can't start in the background", e)
            WakeNotifications.postResume(this)
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        if (worker == null) startWorker()
        return START_STICKY
    }

    override fun onDestroy() {
        listener?.running = false
        WakeHolds.wakeAll()
        worker?.join(JOIN_TIMEOUT_MS)
        worker = null
        debugReceiver?.let(::unregisterReceiver)
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun startWorker() {
        worker = Thread({
            val detector = try {
                WakeDetector.create(this, appContainer.settings)
            } catch (e: IOException) {
                AppLog.e("Wake-word model failed to load", e)
                null
            } catch (e: IllegalArgumentException) {
                AppLog.e("Wake word not ready: ${e.message}")
                null
            }
            if (detector == null) {
                main.post(::stopSelf)
                return@Thread
            }
            detector.use {
                WakeListener(it, ::micAllowed) { main.post(::onDetected) }.also { l -> listener = l }.loop()
            }
            main.post(::stopSelf)
        }, "wake-word").also { it.start() }
    }

    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Runs on the main thread when the wake word is heard. */
    private fun onDetected() {
        hold(HOLD_CONVERSATION, true)
        val reader = ScreenReaderService.instance
        if (reader == null) {
            Toast.makeText(this, R.string.wake_no_reader, Toast.LENGTH_LONG).show()
            hold(HOLD_CONVERSATION, false)
            return
        }
        reader.onWakeWord()
    }

    /** Debug builds only: `adb shell am broadcast -a com.screentalk.DEBUG_WAKE` simulates the wake word. */
    private fun registerDebugTrigger() {
        debugReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) = onDetected()
        }
        ContextCompat.registerReceiver(this, debugReceiver, IntentFilter(ACTION_DEBUG_WAKE), ContextCompat.RECEIVER_EXPORTED)
    }

    companion object {
        const val ACTION_STOP = "com.screentalk.wake.STOP"
        const val ACTION_DEBUG_WAKE = "com.screentalk.DEBUG_WAKE"
        const val HOLD_CONVERSATION = "conversation"
        const val HOLD_PANEL = "panel"
        const val HOLD_ASSISTANT = "assistant"
        const val HOLD_APP_CHAT = "app_chat"
        const val HOLD_CALL = "call"
        private const val JOIN_TIMEOUT_MS = 1_500L

        @Volatile var instance: WakeWordService? = null
            private set

        val isRunning get() = instance != null

        /** Pause ([on] = true) or resume listening for [reason]. */
        fun hold(reason: String, on: Boolean) = WakeHolds.set(reason, on)

        /** Start listening. Returns false if Android refused (app not in use). */
        fun start(context: Context): Boolean = try {
            context.startForegroundService(Intent(context, WakeWordService::class.java))
            WakeNotifications.cancelResume(context)
            true
        } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException on API 31+
            AppLog.w("Wake word start refused", e)
            WakeNotifications.postResume(context)
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** Restart so a changed wake word or sensitivity takes effect. */
        fun restartIfRunning(context: Context) {
            if (isRunning) {
                stop(context)
                start(context)
            }
        }
    }
}
