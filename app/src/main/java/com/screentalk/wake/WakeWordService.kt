package com.screentalk.wake

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.screentalk.BuildConfig
import com.screentalk.MainActivity
import com.screentalk.R
import com.screentalk.ScreenReaderService
import com.screentalk.SettingsStore

/**
 * Foreground service that listens for the chosen wake word, fully offline ([WakeDetector]).
 * It lets go of the microphone while a conversation, the chat panel or the assistant is using it.
 */
class WakeWordService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    @Volatile private var running = false
    private var debugReceiver: BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
        if (BuildConfig.DEBUG) {
            // Test hook (debug builds only): `adb shell am broadcast -a com.screentalk.DEBUG_WAKE`
            debugReceiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) = onDetected()
            }
            registerReceiver(debugReceiver, IntentFilter(ACTION_DEBUG_WAKE), RECEIVER_EXPORTED)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            SettingsStore(this).wakeEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIF_ID, listeningNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Android only lets a microphone service start while the app is in use.
            Log.w(TAG, "could not start in foreground", e)
            postResumeNotification(this)
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        if (worker == null) {
            running = true
            worker = Thread(::listenLoop, "wake-word").also { it.start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        synchronized(lock) { lock.notifyAll() }
        worker?.join(1500)
        worker = null
        debugReceiver?.let { unregisterReceiver(it) }
        if (instance === this) instance = null
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun listenLoop() {
        val settings = SettingsStore(this)
        val detector = try {
            WakeDetector.create(this, settings)
        } catch (e: Throwable) {
            Log.e(TAG, "wake word model failed to load", e)
            main.post { stopSelf() }
            return
        }
        val chunk = ShortArray(WakeWordDetector.CHUNK)
        var lastFire = 0L

        detector.use {
            while (running) {
                if (holds.isNotEmpty()) {
                    synchronized(lock) { if (holds.isNotEmpty() && running) lock.wait(500) }
                    continue
                }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    main.post { stopSelf() }
                    return
                }
                val rec = openRecorder() ?: run { SystemClock.sleep(2000); null } ?: continue
                detector.reset()
                try {
                    rec.startRecording()
                    while (running && holds.isEmpty()) {
                        var read = 0
                        while (read < chunk.size && running) {
                            val n = rec.read(chunk, read, chunk.size - read)
                            if (n <= 0) break
                            read += n
                        }
                        if (read < chunk.size) break
                        val heard = detector.hears(chunk)
                        val now = SystemClock.elapsedRealtime()
                        if (heard && now - lastFire > 2000) {
                            lastFire = now
                            Log.i(TAG, "wake word detected")
                            hold(HOLD_CONVERSATION, true) // releases the mic below
                            detector.suppress()
                            main.post { onDetected() }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "recording failed", e)
                    SystemClock.sleep(1000)
                } finally {
                    runCatching { rec.stop() }
                    rec.release()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(): AudioRecord? {
        val min = AudioRecord.getMinBufferSize(
            WakeWordDetector.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            WakeWordDetector.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(min, WakeWordDetector.CHUNK * 2 * 4),
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        return rec
    }

    /** Runs on the main thread when "Hey Jarvis" is heard. */
    private fun onDetected() {
        hold(HOLD_CONVERSATION, true)
        val reader = ScreenReaderService.instance
        if (reader == null) {
            Toast.makeText(this, "Jarvis: turn on the screen reader in the Jarvis app", Toast.LENGTH_LONG).show()
            hold(HOLD_CONVERSATION, false)
            return
        }
        reader.onWakeWord()
    }

    private fun listeningNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_LISTENING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Listening for “${SettingsStore(this).wakeLabel}”")
            .setContentText("Audio stays on this phone until you say the wake word.")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Turn off", stop).build())
            .build()
    }

    companion object {
        private const val TAG = "WakeWord"
        const val ACTION_STOP = "com.screentalk.wake.STOP"
        const val ACTION_DEBUG_WAKE = "com.screentalk.DEBUG_WAKE"
        private const val CHANNEL_LISTENING = "wake_listening"
        private const val CHANNEL_ALERTS = "wake_alerts"
        private const val NOTIF_ID = 1
        private const val NOTIF_RESUME_ID = 2

        const val HOLD_CONVERSATION = "conversation"
        const val HOLD_PANEL = "panel"
        const val HOLD_ASSISTANT = "assistant"

        @Volatile var instance: WakeWordService? = null
            private set

        private val lock = Object()
        private val holds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

        /**
         * Pause ([on] = true) or resume listening for a reason. Listening runs only when no reason
         * holds it, and the microphone is released while paused.
         */
        fun hold(reason: String, on: Boolean) {
            if (on) holds.add(reason) else holds.remove(reason)
            synchronized(lock) { lock.notifyAll() }
        }

        val isRunning get() = instance != null

        /** Start listening. Returns false if Android refused (app not in use). */
        fun start(context: Context): Boolean = try {
            context.startForegroundService(Intent(context, WakeWordService::class.java))
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_RESUME_ID)
            true
        } catch (e: Exception) {
            Log.w(TAG, "start refused", e)
            postResumeNotification(context)
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        private fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_LISTENING, "Hey Jarvis listening", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERTS, "Hey Jarvis alerts", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        /** Ask the user to open the app so listening can restart (e.g. after a reboot). */
        fun postResumeNotification(context: Context) {
            createChannels(context)
            val open = PendingIntent.getActivity(
                context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            val n = Notification.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("“Hey Jarvis” is paused")
                .setContentText("Tap to turn wake-word listening back on.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { context.getSystemService(NotificationManager::class.java).notify(NOTIF_RESUME_ID, n) }
        }
    }
}
