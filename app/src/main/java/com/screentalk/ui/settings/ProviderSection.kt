package com.screentalk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.data.settings.Provider
import kotlinx.coroutines.flow.drop

@Composable
internal fun ProviderSection(state: SettingsUiState, vm: SettingsViewModel) {
    var showKey by rememberSaveable { mutableStateOf(false) }
    SectionHeader(stringResource(R.string.settings_ai), divider = false)
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Provider.entries.forEachIndexed { i, p ->
                SegmentedButton(
                    selected = state.provider == p,
                    onClick = { vm.selectProvider(p) },
                    shape = SegmentedButtonDefaults.itemShape(i, Provider.entries.size),
                    label = { Text(p.label) }
                )
            }
        }
        val keyField = remember(state.provider) { TextFieldState(state.apiKey) }
        LaunchedEffect(keyField) { snapshotFlow { keyField.text.toString() }.drop(1).collect(vm::setApiKey) }
        OutlinedSecureTextField(
            state = keyField,
            label = { Text(stringResource(R.string.settings_api_key, state.provider.label)) },
            textObfuscationMode = if (showKey) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = if (showKey) KeyboardType.PasswordVisible else KeyboardType.Password
            ),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        stringResource(if (showKey) R.string.cd_hide_key else R.string.cd_show_key)
                    )
                }
            },
            supportingText = { Text(stringResource(R.string.settings_get_key, state.provider.keyUrl)) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.model,
            onValueChange = vm::setModel,
            label = { Text(stringResource(R.string.settings_model)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        SwitchRow(
            stringResource(R.string.fast_replies),
            stringResource(R.string.fast_replies_detail),
            state.fastReplies,
            vm::setFastReplies
        )
        val testing = state.keyTest?.running == true
        Button(enabled = !testing, onClick = vm::testConnection) {
            Text(stringResource(if (testing) R.string.test_running else R.string.test_connection))
        }
        state.keyTest?.takeIf { !it.running }?.let { TestResult(it) }
    }
}

@Composable
private fun TestResult(result: KeyTest) {
    val cs = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = if (result.ok) cs.secondaryContainer else cs.errorContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(result.message, style = MaterialTheme.typography.bodyMedium)
            if (result.detail.isNotBlank()) {
                Text(result.detail, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            }
        }
    }
}
