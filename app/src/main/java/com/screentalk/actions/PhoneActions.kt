package com.screentalk.actions

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.text.format.DateFormat
import androidx.core.net.toUri
import com.screentalk.R
import com.screentalk.automation.ModeRepository
import com.screentalk.calls.CallAssistant
import com.screentalk.core.AppLog
import com.screentalk.core.StringResolver
import com.screentalk.core.activitiesFor
import com.screentalk.core.isInstalled
import com.screentalk.data.activity.ActivityEntry
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.notify.MessageInbox
import java.util.Calendar

/** What [PhoneActions] works with. */
class ActionDeps(
    val memory: MemoryRepository,
    val strings: StringResolver,
    val settings: SettingsRepository,
    val activity: ActivityLog,
    val inbox: MessageInbox,
    val modes: ModeRepository,
    val calls: CallAssistant,
    val system: SystemActions
)

/**
 * Carries out [PhoneAction]s with standard Android intents. Calls and SMS go out directly (the
 * conversation confirms first, see [ConfirmGate]) unless [ConfirmMode.SCREEN] is chosen or the
 * permission is missing; then the dialer / message screen opens filled in for the user to tap.
 * Everything sent on the user's behalf is written to the [ActivityLog].
 */
class PhoneActions(private val context: Context, deps: ActionDeps) : ActionExecutor {
    private val memory = deps.memory
    private val strings = deps.strings
    private val settings = deps.settings
    private val activity = deps.activity
    private val contacts = Contacts(context)
    private val sms = SmsSender(context)
    private val controls = DeviceControls(context, strings, deps.system)
    private val info = InfoActions(context, strings)
    private val messages = MessageActions(deps.inbox, deps.modes, deps.calls, strings, activity) { message(it) }
    private val direct get() = settings.confirmMode != ConfirmMode.SCREEN

    override fun run(action: PhoneAction): ActionResult = try {
        dispatch(action)
    } catch (e: ActivityNotFoundException) {
        fail(R.string.act_failed, e.message ?: e.javaClass.simpleName)
    } catch (e: SecurityException) {
        fail(R.string.act_failed, e.message ?: e.javaClass.simpleName)
    } catch (e: CameraAccessException) {
        fail(R.string.act_failed, e.message ?: e.javaClass.simpleName)
    } catch (e: IllegalArgumentException) {
        fail(R.string.act_failed, e.message ?: e.javaClass.simpleName)
    }

    private fun dispatch(a: PhoneAction): ActionResult = when (a) {
        is PhoneAction.SetAlarm -> setAlarm(a)
        is PhoneAction.SetTimer -> setTimer(a)
        is PhoneAction.Remind -> remind(a)
        is PhoneAction.Call -> call(a.contact)
        is PhoneAction.Message -> message(a)
        is PhoneAction.Flashlight -> flashlight(a.on)
        is PhoneAction.OpenApp, is PhoneAction.Navigate, is PhoneAction.Play, is PhoneAction.OpenSettings -> launch(a)
        is PhoneAction.Remember, is PhoneAction.Forget -> memoryAction(a)
        is PhoneAction.Media, is PhoneAction.Volume, is PhoneAction.DoNotDisturb, is PhoneAction.SystemControl -> controls.run(a)
        is PhoneAction.ScheduleMessage -> scheduleMessage(a)
        is PhoneAction.ReadMessages, is PhoneAction.Reply, is PhoneAction.SetMode, is PhoneAction.CallControl -> messages.run(a)
        is PhoneAction.TellTime, is PhoneAction.ReadCalendar -> info.run(a)
    }

    private fun launch(a: PhoneAction): ActionResult = when (a) {
        is PhoneAction.OpenApp -> openApp(a.name)
        is PhoneAction.Navigate -> navigate(a.place)
        is PhoneAction.Play -> play(a)
        is PhoneAction.OpenSettings -> openSettings(a.page)
        else -> error("Not an app launch: $a")
    }

    private fun memoryAction(a: PhoneAction): ActionResult = when {
        a is PhoneAction.Remember -> {
            memory.add(a.fact)
            ok(R.string.act_remembered)
        }

        a is PhoneAction.Forget && memory.forget(a.fact) > 0 -> ok(R.string.act_forgotten)

        else -> fail(R.string.act_not_remembered)
    }

    private fun openApp(name: String): ActionResult {
        val pm = context.packageManager
        val apps = pm.activitiesFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)).map {
            it.loadLabel(pm).toString() to
                it.activityInfo.packageName
        }
        val app = NameMatcher.best(name, apps) ?: return fail(R.string.act_app_not_found, name).copy(retryWithAi = true)
        val intent = pm.getLaunchIntentForPackage(app.second) ?: return fail(R.string.act_app_cant_open, app.first)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return ok(R.string.act_app_opened, app.first)
    }

    private fun setAlarm(a: PhoneAction.SetAlarm): ActionResult = start(
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, a.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
            .apply { a.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
        ok = strings.get(R.string.act_alarm_set, clock(a.hour, a.minute)),
        fail = strings.get(R.string.act_no_clock)
    )

    private fun setTimer(a: PhoneAction.SetTimer): ActionResult = start(
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, a.seconds)
            .apply { a.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
        ok = strings.get(R.string.act_timer_set, duration(a.seconds)),
        fail = strings.get(R.string.act_no_clock)
    )

    /** In [inMinutes], or at [hour]:[minute] today (tomorrow if that's past). */
    private fun timeFor(inMinutes: Int?, hour: Int?, minute: Int?): Long {
        val now = System.currentTimeMillis()
        return if (inMinutes != null) {
            now + inMinutes * MINUTE_MS
        } else {
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour ?: 0)
                set(Calendar.MINUTE, minute ?: 0)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis
        }
    }

    private fun remind(a: PhoneAction.Remind): ActionResult {
        val now = System.currentTimeMillis()
        val at = timeFor(a.inMinutes, a.hour, a.minute)
        val id = (now % Int.MAX_VALUE).toInt()
        val pending = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, ReminderReceiver::class.java)
                .putExtra(ReminderReceiver.EXTRA_TEXT, a.text)
                .putExtra(ReminderReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        val c = Calendar.getInstance().apply { timeInMillis = at }
        return ok(R.string.act_reminder, clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)), a.text)
    }

    private fun call(contact: String): ActionResult {
        val (name, number) = contacts.lookup(contact) ?: return contactProblem(contact)
        val tel = ("tel:" + Uri.encode(number)).toUri()
        if (direct && context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            start(Intent(Intent.ACTION_CALL, tel))
            activity.add(ActivityEntry.Kind.CALL, strings.get(R.string.log_called, name))
            return ok(R.string.act_calling, name)
        }
        start(Intent(Intent.ACTION_DIAL, tel))
        return ok(R.string.act_dialer_ready, name)
    }

    private fun scheduleMessage(a: PhoneAction.ScheduleMessage): ActionResult {
        val (name, number) = contacts.lookup(a.contact) ?: return contactProblem(a.contact)
        if (!sms.allowed) return fail(R.string.act_need_sms)
        val at = timeFor(a.inMinutes, a.hour, a.minute)
        val id = (at % Int.MAX_VALUE).toInt()
        val pending = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, ScheduledMessageReceiver::class.java)
                .putExtra(ScheduledMessageReceiver.EXTRA_NUMBER, number)
                .putExtra(ScheduledMessageReceiver.EXTRA_NAME, name)
                .putExtra(ScheduledMessageReceiver.EXTRA_TEXT, a.text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        val c = Calendar.getInstance().apply { timeInMillis = at }
        activity.add(
            ActivityEntry.Kind.MESSAGE,
            strings.get(R.string.log_scheduled, name, clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
        )
        return ok(R.string.act_scheduled, name, clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
    }

    private fun message(a: PhoneAction.Message): ActionResult {
        val (name, number) = contacts.lookup(a.contact) ?: return contactProblem(a.contact)
        return if (a.app == PhoneAction.Message.WHATSAPP) whatsapp(name, number, a.text) else sendSms(name, number, a.text)
    }

    private fun whatsapp(name: String, number: String, text: String): ActionResult {
        val pkg = WHATSAPP_PACKAGES.firstOrNull(::installed) ?: return fail(R.string.act_whatsapp_missing)
        val url = "https://wa.me/${contacts.international(number)}?text=" + Uri.encode(text)
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return ok(R.string.act_whatsapp_ready, name)
    }

    private fun sendSms(name: String, number: String, text: String): ActionResult {
        if (direct && sms.allowed && text.isNotBlank()) {
            sms.send(number, text)
            activity.add(ActivityEntry.Kind.MESSAGE, strings.get(R.string.log_texted, name, text))
            return ok(R.string.act_sms_sent, name)
        }
        start(Intent(Intent.ACTION_SENDTO, ("smsto:" + Uri.encode(number)).toUri()).putExtra("sms_body", text))
        return ok(R.string.act_sms_ready, name)
    }

    private fun contactProblem(contact: String) = if (!contacts.canRead) {
        fail(R.string.act_need_contacts, contact)
    } else {
        fail(R.string.act_contact_not_found, contact).copy(retryWithAi = true)
    }

    private fun flashlight(on: Boolean): ActionResult {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return fail(R.string.act_no_flash)
        cm.setTorchMode(id, on)
        return ok(if (on) R.string.act_flash_on else R.string.act_flash_off)
    }

    private fun navigate(place: String): ActionResult {
        val intent = if (installed(MAPS)) {
            Intent(Intent.ACTION_VIEW, ("google.navigation:q=" + Uri.encode(place)).toUri()).setPackage(MAPS)
        } else {
            Intent(Intent.ACTION_VIEW, ("geo:0,0?q=" + Uri.encode(place)).toUri())
        }
        return start(intent, ok = strings.get(R.string.act_directions, place), fail = strings.get(R.string.act_no_maps))
    }

    private fun play(a: PhoneAction.Play): ActionResult {
        val q = Uri.encode(a.query)
        if (a.app == PhoneAction.Play.SPOTIFY && installed(SPOTIFY)) {
            return start(
                Intent(Intent.ACTION_VIEW, "spotify:search:$q".toUri()).setPackage(SPOTIFY),
                ok = strings.get(R.string.act_spotify, a.query),
                fail = strings.get(R.string.act_no_app)
            )
        }
        val intent = if (installed(YOUTUBE)) {
            Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE).putExtra("query", a.query)
        } else {
            Intent(Intent.ACTION_VIEW, "https://www.youtube.com/results?search_query=$q".toUri())
        }
        return start(intent, ok = strings.get(R.string.act_youtube, a.query), fail = strings.get(R.string.act_no_app))
    }

    private fun openSettings(page: String): ActionResult {
        val action = SETTINGS_PAGES[page] ?: Settings.ACTION_SETTINGS
        return start(
            Intent(action),
            ok = strings.get(R.string.act_settings_opened, page.replaceFirstChar { it.uppercase() }),
            fail = strings.get(R.string.act_no_app)
        )
    }

    // ---- helpers

    private fun start(intent: Intent, ok: String = "", fail: String = strings.get(R.string.act_no_app)): ActionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null && intent.`package` == null) return ActionResult(false, fail)
        context.startActivity(intent)
        return ActionResult(true, ok)
    }

    private fun installed(pkg: String) = context.packageManager.isInstalled(pkg)

    private fun ok(id: Int, vararg args: Any) = ActionResult(true, strings.get(id, *args))

    private fun fail(id: Int, vararg args: Any) = ActionResult(false, strings.get(id, *args)).also {
        AppLog.d("Action failed: ${it.message}")
    }

    /** Time like "7:05 AM" or "19:05", following the phone's 12/24-hour setting. */
    private fun clock(hour: Int, minute: Int): String {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }
        return DateFormat.getTimeFormat(context).format(c.time)
    }

    private fun duration(seconds: Int): String = when {
        seconds % HOUR_S == 0 -> strings.plural(R.plurals.duration_hours, seconds / HOUR_S, seconds / HOUR_S)
        seconds % MINUTE_S == 0 -> strings.plural(R.plurals.duration_minutes, seconds / MINUTE_S, seconds / MINUTE_S)
        seconds > MINUTE_S -> strings.get(R.string.duration_min_sec, seconds / MINUTE_S, seconds % MINUTE_S)
        else -> strings.plural(R.plurals.duration_seconds, seconds, seconds)
    }

    private companion object {
        const val MINUTE_S = 60
        const val HOUR_S = 3600
        const val MINUTE_MS = 60_000L
        const val MAPS = "com.google.android.apps.maps"
        const val YOUTUBE = "com.google.android.youtube"
        const val SPOTIFY = "com.spotify.music"
        val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
        val SETTINGS_PAGES = mapOf(
            "wifi" to Settings.Panel.ACTION_WIFI,
            "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "display" to Settings.ACTION_DISPLAY_SETTINGS,
            "sound" to Settings.Panel.ACTION_VOLUME,
            "volume" to Settings.Panel.ACTION_VOLUME,
            "battery" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
            "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            "internet" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY,
            "data" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        )
    }
}
