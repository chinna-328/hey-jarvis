package com.screentalk.core

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build

/**
 * [PackageManager] calls that work on every supported Android version: API 33 replaced the
 * `Int` flag overloads with typed flags, and calling the new ones on older phones crashes.
 */
fun PackageManager.activitiesFor(intent: Intent): List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
} else {
    @Suppress("DEPRECATION")
    queryIntentActivities(intent, 0)
}

fun PackageManager.servicesFor(intent: Intent): List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
} else {
    @Suppress("DEPRECATION")
    queryIntentServices(intent, 0)
}

/** The installed app's info, or null if [pkg] isn't installed (or isn't visible to Jarvis). */
fun PackageManager.appInfoOrNull(pkg: String): ApplicationInfo? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        getApplicationInfo(pkg, 0)
    }
} catch (_: PackageManager.NameNotFoundException) {
    null
}

fun PackageManager.isInstalled(pkg: String): Boolean = appInfoOrNull(pkg) != null
