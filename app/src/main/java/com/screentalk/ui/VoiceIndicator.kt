package com.screentalk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Small card shown while talking by voice (wake word / long-press). Tap it to open the chat. */
@Composable
fun VoiceIndicator(state: JarvisState, onExpand: () -> Unit, onClose: () -> Unit) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = state.hudVisible
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(tween(200)) + slideInVertically(tween(250)) { it / 3 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(250)) { it / 3 },
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerHigh,
            shadowElevation = 8.dp,
            modifier = Modifier.navigationBarsPadding().padding(16.dp).widthIn(max = 520.dp).fillMaxWidth()
                .clickable(onClick = onExpand),
        ) {
            Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
                Surface(shape = CircleShape, color = if (state.phase == Phase.LISTENING) cs.error else cs.primary,
                    contentColor = if (state.phase == Phase.LISTENING) cs.onError else cs.onPrimary, modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        when (state.phase) {
                            Phase.THINKING -> CircularProgressIndicator(Modifier.size(18.dp), color = cs.onPrimary, strokeWidth = 2.dp)
                            Phase.SPEAKING -> Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(20.dp))
                            else -> Icon(Icons.Filled.Mic, null, Modifier.size(20.dp))
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Text(phaseLabel(state.phase), style = MaterialTheme.typography.labelLarge, color = cs.primary)
                    val body = when (state.phase) {
                        Phase.LISTENING -> state.transcript.ifBlank { "Go ahead, I'm listening" }
                        Phase.THINKING -> state.messages.lastOrNull { it.fromUser }?.text.orEmpty()
                        Phase.SPEAKING -> null
                        Phase.IDLE -> state.hint.ifBlank { state.messages.lastOrNull()?.text.orEmpty() }
                    }
                    if (body != null) {
                        Text(body, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            color = if (state.phase == Phase.LISTENING && state.transcript.isBlank()) cs.onSurfaceVariant else cs.onSurface)
                    } else {
                        Text(spokenText(state.speaking, state.spokenUntil), style = MaterialTheme.typography.bodyLarge,
                            maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = cs.onSurfaceVariant) }
            }
        }
    }
}
