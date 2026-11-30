package com.screentalk.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAutomation: () -> Unit = {},
    vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }
    val requests = PermissionRequests(
        mic = { single.launch(Manifest.permission.RECORD_AUDIO) },
        contacts = { single.launch(Manifest.permission.READ_CONTACTS) },
        notifications = { if (NEEDS_NOTIFICATION_PERMISSION) single.launch(NOTIFICATIONS) else vm.refresh() }
    )
    val requestWake = {
        multiple.launch(
            listOfNotNull(
                Manifest.permission.RECORD_AUDIO,
                NOTIFICATIONS.takeIf {
                    NEEDS_NOTIFICATION_PERMISSION
                }
            ).toTypedArray()
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp)) {
            item("automation") {
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.AutoAwesome, null) },
                    content = { Text(stringResource(R.string.automation_title)) },
                    supportingContent = { Text(stringResource(R.string.automation_entry_detail)) },
                    modifier = Modifier.clickable(onClick = onAutomation)
                )
            }
            item("provider") { ProviderSection(state, vm) }
            item("wake") { WakeWordSection(state, vm, requestWake) }
            item("voice") { ConversationSection(state, vm) }
            item("language") { LanguageSection(state, vm) }
            item("memory") { MemorySection(state, vm) }
            item("permissions") { PermissionsSection(state, requests) }
            item("privacy") { PrivacySection() }
            item("data") { DataSection(state, vm) }
        }
    }
}

/** POST_NOTIFICATIONS is a runtime permission only from Android 13. */
private val NEEDS_NOTIFICATION_PERMISSION = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@SuppressLint("InlinedApi") // only requested when NEEDS_NOTIFICATION_PERMISSION
private const val NOTIFICATIONS = Manifest.permission.POST_NOTIFICATIONS
