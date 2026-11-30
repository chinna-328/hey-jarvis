package com.screentalk.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.MainActivity
import com.screentalk.R
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.ui.lock.AppLock

private val PICKER_MAX_HEIGHT = 420.dp

@Composable
internal fun PrivacySection(vm: PrivacyViewModel = viewModel(factory = PrivacyViewModel.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    var picking by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }

    SectionHeader(stringResource(R.string.settings_privacy))
    SwitchRow(
        stringResource(R.string.privacy_lock),
        stringResource(if (state.lockAvailable) R.string.privacy_lock_detail else R.string.privacy_lock_unavailable),
        state.appLock && state.lockAvailable
    ) { on ->
        when {
            !on -> vm.setAppLock(false)

            // Confirm it works before turning it on, so nobody locks themselves out.
            state.lockAvailable && activity != null -> AppLock.prompt(activity) { ok ->
                if (ok) {
                    vm.setAppLock(true)
                    (activity as? MainActivity)?.markUnlocked()
                }
            }
        }
    }
    ListItem(
        content = { Text(stringResource(R.string.privacy_apps)) },
        supportingContent = {
            val extra = state.privateApps.size
            Text(
                if (extra == 0) {
                    stringResource(R.string.privacy_apps_detail)
                } else {
                    pluralStringResource(R.plurals.privacy_apps_extra, extra, extra)
                }
            )
        },
        modifier = Modifier.clickable {
            vm.loadApps()
            picking = true
        }
    )
    Note(stringResource(R.string.privacy_masking))

    Text(
        stringResource(R.string.privacy_retention),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
    )
    SettingsRepository.RETENTION_CHOICES.forEach { days ->
        RadioRow(
            label = if (days ==
                0
            ) {
                stringResource(R.string.privacy_retention_never)
            } else {
                pluralStringResource(R.plurals.privacy_retention_days, days, days)
            },
            selected = state.retentionDays == days,
            onClick = { vm.setRetention(days) }
        )
    }
    Note(stringResource(R.string.privacy_retention_detail))

    if (picking) AppPicker(state, onToggle = vm::togglePrivateApp, onDismiss = { picking = false })
}

@Composable
private fun AppPicker(state: PrivacyUiState, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.privacy_apps)) },
        text = {
            val apps = state.apps
            if (apps == null) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyColumn(Modifier.heightIn(max = PICKER_MAX_HEIGHT)) {
                    items(apps, key = { it.pkg }) { a ->
                        val checked = a.builtIn || a.pkg in state.privateApps
                        ListItem(
                            content = { Text(a.label) },
                            supportingContent = if (a.builtIn) {
                                { Text(stringResource(R.string.privacy_apps_builtin)) }
                            } else {
                                null
                            },
                            trailingContent = {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = if (a.builtIn) {
                                        null
                                    } else {
                                        { _ ->
                                            onToggle(a.pkg)
                                        }
                                    },
                                    enabled = !a.builtIn
                                )
                            },
                            modifier = Modifier.clickable(enabled = !a.builtIn) { onToggle(a.pkg) }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } }
    )
}
