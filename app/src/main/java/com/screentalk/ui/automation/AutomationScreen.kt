package com.screentalk.ui.automation

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.R
import com.screentalk.core.startFirstAvailable
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.ui.settings.Note
import com.screentalk.ui.settings.RadioRow
import com.screentalk.ui.settings.SectionHeader

private const val SHOWN_ACTIVITY = 30

@Composable
private fun whenText(time: Long): String {
    val now = System.currentTimeMillis()
    return if (now - time < DateUtils.MINUTE_IN_MILLIS) {
        stringResource(R.string.time_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
}

/** Settings → Automation. Each permission is asked for only when the feature that needs it is used. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(onBack: () -> Unit, vm: AutomationViewModel = viewModel(factory = AutomationViewModel.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refresh() }
    val requestCallsAndSms = { askPermissions.launch(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)) }
    val req = AutomationRequests(
        callsAndSms = requestCallsAndSms,
        callControl = { askPermissions.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_CONTACTS)) },
        notificationAccess = { context.startFirstAvailable(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        callerId = {
            context.getSystemService(RoleManager::class.java)?.takeIf { it.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) }
                ?.let { askRole.launch(it.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) }
        },
        dnd = { context.startFirstAvailable(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
        calendar = { askPermissions.launch(arrayOf(Manifest.permission.READ_CALENDAR)) },
        bluetooth = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) askPermissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.automation_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp)) {
            item("mode") { ModeSection(state, vm) }
            item("auto-reply") { AutoReplySection(state, vm, req) }
            item("triggers") { TriggersSection(state, vm, req) }
            item("routines") { RoutinesSection(state, vm) }
            item("calls") { CallsSection(state, vm, req) }
            item("confirm") {
                SectionHeader(stringResource(R.string.automation_confirm))
                ConfirmMode.entries.forEach { mode ->
                    RadioRow(
                        label = stringResource(
                            when (mode) {
                                ConfirmMode.COUNTDOWN -> R.string.confirm_mode_countdown
                                ConfirmMode.ASK -> R.string.confirm_mode_ask
                                ConfirmMode.SCREEN -> R.string.confirm_mode_screen
                            }
                        ),
                        selected = state.confirmMode == mode,
                        onClick = {
                            vm.setConfirmMode(mode)
                            if (mode != ConfirmMode.SCREEN && !(state.callsAllowed && state.smsAllowed)) requestCallsAndSms()
                        }
                    )
                }
                Note(stringResource(R.string.automation_confirm_detail))
            }
            item("permissions") { AutomationPermissions(state, req) }
            item("activity-header") {
                SectionHeader(stringResource(R.string.automation_activity))
                if (state.activity.isEmpty()) Note(stringResource(R.string.automation_activity_empty))
            }
            items(state.activity.take(SHOWN_ACTIVITY), key = { "${it.time}-${it.text.hashCode()}" }) { e ->
                ListItem(
                    content = { Text(e.text) },
                    supportingContent = { Text(whenText(e.time)) }
                )
            }
            if (state.activity.isNotEmpty()) {
                item("activity-clear") {
                    TextButton(onClick = vm::clearActivity, modifier = Modifier) {
                        Text(stringResource(R.string.automation_activity_clear))
                    }
                }
            }
        }
    }
}
