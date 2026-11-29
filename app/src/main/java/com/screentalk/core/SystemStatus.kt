package com.screentalk.core

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import com.screentalk.ScreenReaderService

/** Permission and system-setting checks used by the setup and settings screens. */
class SystemStatus(private val context: Context) {
    fun micGranted(): Boolean = granted(Manifest.permission.RECORD_AUDIO)

    fun contactsGranted(): Boolean = granted(Manifest.permission.READ_CONTACTS)

    /** Before Android 13 there is no runtime permission; notifications are on unless the user blocked them. */
    fun notificationsGranted(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun screenAccessOn(): Boolean {
        val am = context.getSystemService(AccessibilityManager::class.java) ?: return false
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            it.resolveInfo.serviceInfo.packageName == context.packageName &&
                it.resolveInfo.serviceInfo.name == ScreenReaderService::class.java.name
        }
    }

    fun isDefaultAssistant(): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}

/** Starts the first intent that resolves (e.g. a specific settings page, then a general one). */
fun Context.startFirstAvailable(vararg intents: Intent) {
    for (intent in intents) {
        val started = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (started) return
    }
    AppLog.w("No activity found for ${intents.map { it.action }}")
}
