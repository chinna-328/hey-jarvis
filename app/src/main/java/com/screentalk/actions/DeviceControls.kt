package com.screentalk.actions

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import com.screentalk.R
import com.screentalk.actions.PhoneAction.Media.Command
import com.screentalk.actions.PhoneAction.SystemControl.Control
import com.screentalk.actions.PhoneAction.Volume.Direction
import com.screentalk.core.StringResolver

/** Back, home, lock… need the accessibility service; null when screen access is off. */
fun interface SystemActions {
    fun perform(globalAction: Int): Boolean
}

/** Media keys, volume, Do Not Disturb and screen controls. */
internal class DeviceControls(
    private val context: Context,
    private val strings: StringResolver,
    private val system: SystemActions
) {
    private val audio get() = context.getSystemService(AudioManager::class.java)

    fun run(a: PhoneAction): ActionResult = when (a) {
        is PhoneAction.Media -> media(a.command)
        is PhoneAction.Volume -> volume(a)
        is PhoneAction.DoNotDisturb -> doNotDisturb(a.on)
        is PhoneAction.SystemControl -> system(a.control)
        else -> error("Not a device control: $a")
    }

    fun media(c: Command): ActionResult {
        val code = when (c) {
            Command.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            Command.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            Command.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            Command.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        val msg = when (c) {
            Command.PLAY -> R.string.act_media_play
            Command.PAUSE -> R.string.act_media_pause
            Command.NEXT -> R.string.act_media_next
            Command.PREVIOUS -> R.string.act_media_previous
        }
        return ActionResult(true, strings.get(msg))
    }

    fun volume(v: PhoneAction.Volume): ActionResult {
        val stream = AudioManager.STREAM_MUSIC
        val flags = AudioManager.FLAG_SHOW_UI
        val max = audio.getStreamMaxVolume(stream)
        when {
            v.percent != null -> audio.setStreamVolume(stream, (max * v.percent + PERCENT / 2) / PERCENT, flags)
            v.direction == Direction.UP -> repeat(VOLUME_STEPS) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, flags) }
            v.direction == Direction.DOWN -> repeat(VOLUME_STEPS) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, flags) }
            v.direction == Direction.MUTE -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, flags)
            v.direction == Direction.UNMUTE -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, flags)
        }
        val now = audio.getStreamVolume(stream) * PERCENT / max.coerceAtLeast(1)
        return when (v.direction) {
            Direction.MUTE -> ActionResult(true, strings.get(R.string.act_muted))
            else -> ActionResult(true, strings.get(R.string.act_volume, now))
        }
    }

    fun doNotDisturb(on: Boolean): ActionResult {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return ActionResult(false, strings.get(R.string.act_dnd_need_access))
        }
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return ActionResult(true, strings.get(if (on) R.string.act_dnd_on else R.string.act_dnd_off))
    }

    fun system(c: Control): ActionResult {
        val action = when (c) {
            Control.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            Control.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            Control.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            Control.LOCK -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            Control.SCREENSHOT -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            Control.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            Control.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        }
        return if (system.perform(action)) {
            ActionResult(true, strings.get(if (c == Control.SCREENSHOT) R.string.act_screenshot else R.string.act_done))
        } else {
            ActionResult(false, strings.get(R.string.act_need_screen_access))
        }
    }

    private companion object {
        const val PERCENT = 100
        const val VOLUME_STEPS = 2
    }
}
