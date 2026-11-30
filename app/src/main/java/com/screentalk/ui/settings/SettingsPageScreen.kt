package com.screentalk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.R
import com.screentalk.ui.components.ProfileAvatar

/** One Settings page ([SettingsPage]), built from the existing sections. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPageScreen(page: SettingsPage, onBack: () -> Unit, vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val requests = rememberSettingsRequests(vm)
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(page.title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp)) {
            item(page.route) {
                when (page) {
                    SettingsPage.ACCOUNT -> AccountSection(state.userName, vm::setUserName)

                    SettingsPage.PROVIDER -> ProviderSection(state, vm)

                    SettingsPage.VOICE -> {
                        LanguageSection(state, vm)
                        ConversationSection(state, vm)
                    }

                    SettingsPage.OFFLINE -> OfflineSection()

                    SettingsPage.WAKE -> WakeWordSection(state, vm, requests.wake)

                    SettingsPage.MEMORY -> MemorySection(state, vm)

                    SettingsPage.PERMISSIONS -> PermissionsSection(state, requests.permissions)

                    SettingsPage.PRIVACY -> PrivacySection()

                    SettingsPage.DATA -> DataSection(state, vm)

                    SettingsPage.AUTOMATION -> Unit // its own screen (Routes.AUTOMATION)
                }
            }
        }
    }
}

@Composable
private fun AccountSection(name: String, onChange: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        ProfileAvatar(name, size = 96.dp)
        OutlinedTextField(
            value = name,
            onValueChange = onChange,
            label = { Text(stringResource(R.string.account_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Note(stringResource(R.string.account_detail))
    }
}
