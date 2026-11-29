package com.screentalk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.data.settings.WakeWord
import kotlin.math.roundToInt

private const val PERCENT = 100
private val SENSITIVITY_RANGE = 0.3f..0.8f

@Composable
internal fun WakeWordSection(state: SettingsUiState, vm: SettingsViewModel, requestWakePermissions: () -> Unit) {
    SectionHeader(stringResource(R.string.settings_wake))
    SwitchRow(stringResource(R.string.wake_enable), stringResource(R.string.wake_enable_detail), state.wakeEnabled) { on ->
        vm.setWakeEnabled(on)
        if (on) requestWakePermissions()
    }
    if (state.wakeEnabled) {
        val label = state.wakeLabel ?: stringResource(R.string.wake_label_fallback)
        Note(
            if (state.wakeRunning) stringResource(R.string.wake_notif_title, label) else stringResource(R.string.wake_not_listening),
            color = MaterialTheme.colorScheme.primary
        )
    }
    Column(Modifier.padding(top = 8.dp)) {
        WakeWord.entries.forEach { w ->
            RadioRow(
                label = if (w == WakeWord.CUSTOM) stringResource(R.string.wake_custom) else w.label,
                selected = state.wakeWord == w,
                onClick = { vm.selectWakeWord(w) }
            )
        }
    }
    if (state.wakeWord == WakeWord.CUSTOM) {
        CustomPhrase(state, vm)
    } else {
        SliderRow(
            stringResource(R.string.wake_sensitivity),
            stringResource(R.string.percent, (state.sensitivity * PERCENT).roundToInt()),
            state.sensitivity,
            SENSITIVITY_RANGE,
            0,
            onChange = vm::setSensitivity,
            onDone = vm::commitSensitivity
        )
        Note(stringResource(R.string.wake_sensitivity_detail))
    }
}

@Composable
private fun CustomPhrase(state: SettingsUiState, vm: SettingsViewModel) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.customPhrase,
            onValueChange = vm::setCustomPhrase,
            label = { Text(stringResource(R.string.wake_custom_label)) },
            placeholder = { Text(stringResource(R.string.wake_custom_placeholder)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            isError = state.unknownWords.isNotEmpty(),
            supportingText = {
                Text(
                    if (state.unknownWords.isNotEmpty()) {
                        stringResource(R.string.wake_unknown_words, state.unknownWords.joinToString())
                    } else {
                        stringResource(R.string.wake_custom_tip)
                    }
                )
            }
        )
        val model = state.speechModel
        val progress = model.progress
        when {
            model.ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.wake_model_ready), style = MaterialTheme.typography.bodyMedium)
            }

            progress != null -> Column {
                Text(
                    stringResource(R.string.wake_model_downloading, (progress * PERCENT).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }

            else -> Column {
                Text(
                    stringResource(R.string.wake_model_needed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (model.failed) {
                    Text(
                        stringResource(R.string.wake_model_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = vm::downloadSpeechModel) { Text(stringResource(R.string.wake_model_download)) }
            }
        }
    }
}
