package com.screentalk.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.screentalk.R
import com.screentalk.core.startFirstAvailable

@Composable
internal fun MemorySection(state: SettingsUiState, vm: SettingsViewModel) {
    SectionHeader(stringResource(R.string.settings_memory))
    SwitchRow(
        stringResource(R.string.memory_enable),
        stringResource(R.string.memory_enable_detail),
        state.memoryEnabled,
        vm::setMemoryEnabled
    )
    SwitchRow(
        stringResource(R.string.summarize_chats),
        stringResource(R.string.summarize_chats_detail),
        state.summarizeLongChats,
        vm::setSummarizeLongChats
    )
    if (state.memory.isEmpty()) {
        Note(stringResource(R.string.memory_empty))
    } else {
        state.memory.forEach { fact ->
            ListItem(
                content = { Text(fact) },
                trailingContent = {
                    IconButton(onClick = { vm.forgetFact(fact) }) { Icon(Icons.Outlined.Close, stringResource(R.string.cd_forget)) }
                }
            )
        }
        TextButton(onClick = vm::clearMemory, modifier = Modifier.padding(start = 8.dp)) { Text(stringResource(R.string.memory_clear)) }
    }
}

/** Permission requests the screen launches (they need an activity). */
internal class PermissionRequests(
    val mic: () -> Unit,
    val contacts: () -> Unit,
    val notifications: () -> Unit
)

@Composable
internal fun PermissionsSection(state: SettingsUiState, request: PermissionRequests) {
    val context = LocalContext.current
    val p = state.permissions
    SectionHeader(stringResource(R.string.settings_permissions))
    PermissionRow(
        stringResource(R.string.perm_mic),
        p.mic,
        stringResource(R.string.perm_mic_detail),
        stringResource(R.string.action_allow),
        request.mic
    )
    PermissionRow(
        stringResource(R.string.perm_screen),
        p.screenAccess,
        stringResource(R.string.perm_screen_detail),
        stringResource(R.string.action_open)
    ) { context.startFirstAvailable(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    if (!p.screenAccess) {
        Note(stringResource(R.string.perm_screen_help))
        TextButton(onClick = { openAppInfo(context) }, modifier = Modifier.padding(start = 8.dp)) {
            Text(stringResource(R.string.perm_app_info))
        }
    }
    PermissionRow(
        stringResource(R.string.perm_contacts),
        p.contacts,
        stringResource(R.string.perm_contacts_detail),
        stringResource(R.string.action_allow),
        request.contacts
    )
    PermissionRow(
        stringResource(R.string.perm_notifications),
        p.notifications,
        stringResource(R.string.perm_notifications_detail),
        stringResource(R.string.action_allow),
        request.notifications
    )
    PermissionRow(
        stringResource(R.string.perm_assistant),
        p.defaultAssistant,
        stringResource(R.string.perm_assistant_detail),
        stringResource(R.string.action_open)
    ) {
        context.startFirstAvailable(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }
}

private fun openAppInfo(context: Context) =
    context.startFirstAvailable(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))

@Composable
internal fun DataSection(state: SettingsUiState, vm: SettingsViewModel) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    SectionHeader(stringResource(R.string.settings_data))
    ListItem(
        content = { Text(stringResource(R.string.data_clear_history)) },
        supportingContent = { Text(stringResource(R.string.data_clear_history_detail)) },
        modifier = Modifier.clickable { confirmClear = true }
    )
    Note(stringResource(R.string.data_privacy, state.provider.label))
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.data_clear_title)) },
            text = { Text(stringResource(R.string.data_clear_text)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearHistory()
                    confirmClear = false
                }) { Text(stringResource(R.string.action_delete_all)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}
