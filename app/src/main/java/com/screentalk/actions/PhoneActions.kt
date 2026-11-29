package com.screentalk.actions

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.TelephonyManager
import com.screentalk.data.MemoryStore
import java.util.Calendar

/** Result of a phone action, shown under the reply (and spoken if it failed). */
data class ActionResult(val ok: Boolean, val message: String)

/**
 * Carries out [PhoneAction]s with standard Android intents. Calls and messages only open the
 * dialer / messaging app with everything filled in — the user always taps Call or Send.
 */
class PhoneActions(private val context: Context) {

    fun run(a: PhoneAction): ActionResult = try {
        when (a) {
            is PhoneAction.OpenApp -> openApp(a.name)
            is PhoneAction.SetAlarm -> start(
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, a.hour).putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
                    .apply { a.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                ok = "Alarm set for ${clock(a.hour, a.minute)}", fail = "I couldn't find a clock app to set the alarm.",
            )
            is PhoneAction.SetTimer -> start(
                Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, a.seconds)
                    .apply { a.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                ok = "Timer set for ${duration(a.seconds)}", fail = "I couldn't find a clock app to set the timer.",
            )
            is PhoneAction.Remind -> remind(a)
            is PhoneAction.Call -> call(a.contact)
            is PhoneAction.Message -> message(a)
            is PhoneAction.Flashlight -> flashlight(a.on)
            is PhoneAction.Navigate -> navigate(a.place)
            is PhoneAction.Play -> play(a)
            is PhoneAction.OpenSettings -> openSettings(a.page)
            is PhoneAction.Remember -> { MemoryStore.init(context); MemoryStore.add(a.fact); ActionResult(true, "I'll remember that") }
            is PhoneAction.Forget -> {
                MemoryStore.init(context)
                val n = MemoryStore.forget(a.fact)
                ActionResult(n > 0, if (n > 0) "Forgotten" else "I didn't have that remembered")
            }
        }
    } catch (e: Exception) {
        ActionResult(false, "That didn't work: ${e.message ?: e.javaClass.simpleName}")
    }

    // ---- apps

    private fun openApp(name: String): ActionResult {
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0),
        ).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        val pkg = bestMatch(name, apps) ?: return ActionResult(false, "I couldn't find an app called $name")
        val intent = pm.getLaunchIntentForPackage(pkg.second) ?: return ActionResult(false, "I can't open ${pkg.first}")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return ActionResult(true, "Opened ${pkg.first}")
    }

    // ---- reminders

    private fun remind(a: PhoneAction.Remind): ActionResult {
        val now = System.currentTimeMillis()
        val at = if (a.inMinutes != null) now + a.inMinutes * 60_000L else Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, a.hour!!); set(Calendar.MINUTE, a.minute ?: 0); set(Calendar.SECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val id = (now % Int.MAX_VALUE).toInt()
        val pi = PendingIntent.getBroadcast(
            context, id,
            Intent(context, ReminderReceiver::class.java).putExtra(ReminderReceiver.EXTRA_TEXT, a.text).putExtra(ReminderReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        val c = Calendar.getInstance().apply { timeInMillis = at }
        return ActionResult(true, "Reminder at ${clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))}: ${a.text}")
    }

    // ---- calls & messages (always opened for the user to confirm)

    private fun call(contact: String): ActionResult {
        val (name, number) = lookup(contact) ?: return contactProblem(contact)
        start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
        return ActionResult(true, "Dialer ready for $name. Tap call.")
    }

    private fun message(a: PhoneAction.Message): ActionResult {
        val (name, number) = lookup(a.contact) ?: return contactProblem(a.contact)
        if (a.app == "whatsapp") {
            val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { installed(it) }
                ?: return ActionResult(false, "WhatsApp isn't installed")
            val url = "https://wa.me/${international(number)}?text=" + Uri.encode(a.text)
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return ActionResult(true, "WhatsApp message to $name ready. Tap send.")
        }
        start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", a.text))
        return ActionResult(true, "Message to $name ready. Tap send.")
    }

    private fun contactProblem(contact: String) =
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            ActionResult(false, "Allow contacts access in Jarvis settings so I can find $contact")
        else ActionResult(false, "I couldn't find $contact in your contacts")

    /** Name and number for a contact name (or a number said directly). */
    private fun lookup(contact: String): Pair<String, String>? {
        val digits = contact.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 6 && contact.none { it.isLetter() }) return contact to digits
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val all = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { c -> while (c.moveToNext()) all += (c.getString(0) ?: "") to (c.getString(1) ?: "") }
        return bestMatch(contact, all.filter { it.second.isNotBlank() })
    }

    /** Digits with country code for wa.me links (adds the SIM country's code to local numbers). */
    private fun international(number: String): String {
        val n = number.filter { it.isDigit() || it == '+' }
        if (n.startsWith("+")) return n.drop(1)
        if (n.startsWith("00")) return n.drop(2)
        val iso = context.getSystemService(TelephonyManager::class.java)?.simCountryIso?.lowercase().orEmpty()
        val cc = COUNTRY_CODES[iso] ?: return n
        return cc + n.trimStart('0')
    }

    // ---- other

    private fun flashlight(on: Boolean): ActionResult {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return ActionResult(false, "This phone has no flashlight")
        cm.setTorchMode(id, on)
        return ActionResult(true, if (on) "Flashlight on" else "Flashlight off")
    }

    private fun navigate(place: String): ActionResult {
        val maps = "com.google.android.apps.maps"
        val i = if (installed(maps)) Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place))).setPackage(maps)
        else Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place)))
        return start(i, ok = "Directions to $place", fail = "I couldn't find a maps app")
    }

    private fun play(a: PhoneAction.Play): ActionResult {
        val q = Uri.encode(a.query)
        if (a.app == "spotify" && installed("com.spotify.music")) {
            return start(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$q")).setPackage("com.spotify.music"),
                ok = "Searching Spotify for ${a.query}", fail = "Couldn't open Spotify")
        }
        val yt = "com.google.android.youtube"
        val i = if (installed(yt)) Intent(Intent.ACTION_SEARCH).setPackage(yt).putExtra("query", a.query)
        else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q"))
        return start(i, ok = "Playing ${a.query} on YouTube", fail = "Couldn't open YouTube")
    }

    private fun openSettings(page: String): ActionResult {
        val action = when (page) {
            "wifi" -> Settings.Panel.ACTION_WIFI
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.Panel.ACTION_VOLUME
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "internet", "data" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            else -> Settings.ACTION_SETTINGS
        }
        return start(Intent(action), ok = "Opened ${page.replaceFirstChar { it.uppercase() }} settings", fail = "Couldn't open settings")
    }

    // ---- helpers

    private fun start(i: Intent, ok: String = "Done", fail: String = "No app can do that"): ActionResult {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i.resolveActivity(context.packageManager) == null && i.`package` == null) return ActionResult(false, fail)
        context.startActivity(i)
        return ActionResult(true, ok)
    }

    private fun installed(pkg: String) =
        runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)); true }.getOrDefault(false)

    companion object {
        private val COUNTRY_CODES = mapOf(
            "in" to "91", "us" to "1", "ca" to "1", "gb" to "44", "ae" to "971", "sa" to "966", "au" to "61",
            "sg" to "65", "my" to "60", "de" to "49", "fr" to "33", "pk" to "92", "bd" to "880", "lk" to "94", "np" to "977",
        )

        fun clock(h: Int, m: Int): String {
            val ampm = if (h < 12) "AM" else "PM"
            val hh = if (h % 12 == 0) 12 else h % 12
            return "$hh:${m.toString().padStart(2, '0')} $ampm"
        }

        fun duration(s: Int): String = when {
            s % 3600 == 0 -> "${s / 3600} hour" + if (s / 3600 > 1) "s" else ""
            s >= 60 && s % 60 == 0 -> "${s / 60} minute" + if (s / 60 > 1) "s" else ""
            s >= 60 -> "${s / 60} min ${s % 60} sec"
            else -> "$s seconds"
        }

        /** Best name match: exact, then starts-with, then contains, then small typos. */
        fun <T> bestMatch(query: String, items: List<Pair<String, T>>): Pair<String, T>? {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return null
            items.firstOrNull { it.first.lowercase() == q }?.let { return it }
            items.firstOrNull { it.first.lowercase().startsWith(q) }?.let { return it }
            items.firstOrNull { it.first.lowercase().split(" ").any { w -> w == q } }?.let { return it }
            items.firstOrNull { it.first.lowercase().contains(q) }?.let { return it }
            return items.map { it to distance(q, it.first.lowercase()) }
                .filter { (_, d) -> d <= maxOf(1, q.length / 4) }
                .minByOrNull { it.second }?.first
        }

        private fun distance(a: String, b: String): Int {
            val dp = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                var prev = dp[0]; dp[0] = i
                for (j in 1..b.length) {
                    val tmp = dp[j]
                    dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                    prev = tmp
                }
            }
            return dp[b.length]
        }
    }
}
