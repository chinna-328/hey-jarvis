package com.screentalk.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.ui.home.SetupStep

/** "Finish setup: add an API key · allow the microphone…", opening Settings. */
@Composable
fun SetupCard(missing: List<SetupStep>, onSettings: () -> Unit) {
    val labels = missing.map {
        stringResource(
            when (it) {
                SetupStep.API_KEY -> R.string.setup_api_key
                SetupStep.MICROPHONE -> R.string.setup_microphone
                SetupStep.SCREEN_ACCESS -> R.string.setup_screen_access
            }
        )
    }
    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp).clickable(onClick = onSettings)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    labels.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onSettings) { Text(stringResource(R.string.settings_title)) }
        }
    }
}
