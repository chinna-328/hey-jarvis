package com.screentalk.ui.overlay

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.screentalk.conversation.Phase

/** Mic, spinner or speaker, depending on what Jarvis is doing. */
@Composable
fun PhaseIcon(phase: Phase, iconSize: Dp, spinnerSize: Dp) {
    when (phase) {
        Phase.THINKING -> CircularProgressIndicator(Modifier.size(spinnerSize), color = LocalContentColor.current, strokeWidth = 2.dp)
        Phase.SPEAKING -> Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(iconSize))
        else -> Icon(Icons.Filled.Mic, null, Modifier.size(iconSize))
    }
}
