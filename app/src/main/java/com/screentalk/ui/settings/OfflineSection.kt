package com.screentalk.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.screentalk.data.models.ModelState
import kotlin.math.roundToInt

private const val PERCENT = 100

/** What works offline, the on-phone model and offline speech. */
@Composable
internal fun OfflineSection(vm: OfflineViewModel = viewModel(factory = OfflineViewModel.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.offline_intro), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.offline_always),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    SectionHeader(stringResource(R.string.offline_model_title))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.offline_model_detail), style = MaterialTheme.typography.bodyMedium)
        when (val m = state.model) {
            ModelState.Ready -> {
                Text(stringResource(R.string.offline_model_ready), color = MaterialTheme.colorScheme.primary)
                OutlinedButton(onClick = vm::delete) { Text(stringResource(R.string.offline_model_delete, state.sizeMb)) }
            }

            is ModelState.Downloading -> {
                Text(stringResource(R.string.offline_model_downloading, (m.progress * PERCENT).roundToInt()))
                LinearProgressIndicator(progress = { m.progress }, modifier = Modifier.fillMaxWidth())
            }

            else -> {
                if (m is ModelState.Failed) Text(stringResource(R.string.offline_model_failed), color = MaterialTheme.colorScheme.error)
                if (state.needsWifi) Text(stringResource(R.string.offline_model_needs_wifi), color = MaterialTheme.colorScheme.error)
                Button(onClick = vm::download) { Text(stringResource(R.string.offline_model_download, state.sizeMb)) }
            }
        }
    }
    SwitchRow(stringResource(R.string.offline_mobile_data), null, state.allowMobileData, vm::setAllowMobileData)

    SectionHeader(stringResource(R.string.offline_speech_title))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(if (state.offlineSpeech) R.string.offline_speech_available else R.string.offline_speech_unavailable),
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = {
            if (!vm.downloadOfflineSpeech()) {
                context.startFirstAvailable(
                    Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
                    Intent(Settings.ACTION_SETTINGS)
                )
            }
        }) { Text(stringResource(R.string.offline_speech_download)) }
    }
}
