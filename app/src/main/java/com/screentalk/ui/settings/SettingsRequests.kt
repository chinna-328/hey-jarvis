package com.screentalk.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

/** Permission prompts the settings pages use; each refreshes [vm] when answered. */
internal class SettingsRequests(val permissions: PermissionRequests, val wake: () -> Unit)

@Composable
internal fun rememberSettingsRequests(vm: SettingsViewModel): SettingsRequests {
    val single = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }
    return SettingsRequests(
        permissions = PermissionRequests(
            mic = { single.launch(Manifest.permission.RECORD_AUDIO) },
            contacts = { single.launch(Manifest.permission.READ_CONTACTS) },
            notifications = { if (NEEDS_NOTIFICATION_PERMISSION) single.launch(NOTIFICATIONS) else vm.refresh() }
        ),
        wake = {
            multiple.launch(
                listOfNotNull(
                    Manifest.permission.RECORD_AUDIO,
                    NOTIFICATIONS.takeIf {
                        NEEDS_NOTIFICATION_PERMISSION
                    }
                ).toTypedArray()
            )
        }
    )
}

/** POST_NOTIFICATIONS is a runtime permission only from Android 13. */
private val NEEDS_NOTIFICATION_PERMISSION = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@SuppressLint("InlinedApi") // only requested when NEEDS_NOTIFICATION_PERMISSION
private const val NOTIFICATIONS = Manifest.permission.POST_NOTIFICATIONS
