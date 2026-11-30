package com.screentalk.ui.overlay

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.conversation.ConversationState
import com.screentalk.conversation.Phase
import com.screentalk.ui.components.ConfirmBar
import com.screentalk.ui.components.phaseLabel
import com.screentalk.ui.components.spokenText

/** Small card shown while talking by voice (wake word / long-press). Tap it to open the chat. */
@Composable
fun VoiceCard(state: ConversationState, onExpand: () -> Unit, onClose: () -> Unit, onConfirm: (Boolean) -> Unit = {}) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = state.hudVisible
    val cs = MaterialTheme.colorScheme
    val listening = state.phase == Phase.LISTENING
    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(tween(FADE_MS)) + slideInVertically(tween(SLIDE_MS)) { it / SLIDE_FRACTION },
        exit = fadeOut(tween(FADE_MS)) + slideOutVertically(tween(SLIDE_MS)) { it / SLIDE_FRACTION }
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerHigh,
            shadowElevation = 8.dp,
            modifier = Modifier.navigationBarsPadding().padding(16.dp).widthIn(max = 520.dp).fillMaxWidth().clickable(onClick = onExpand)
        ) {
            Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
                Surface(
                    shape = CircleShape,
                    color = if (listening) cs.error else cs.primary,
                    contentColor = if (listening) cs.onError else cs.onPrimary,
                    modifier = Modifier.size(40.dp)
                ) { Box(contentAlignment = Alignment.Center) { PhaseIcon(state.phase, iconSize = 20.dp, spinnerSize = 18.dp) } }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Text(
                        if (state.agentStep != null) stringResource(R.string.agent_working) else phaseLabel(state.phase),
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.primary
                    )
                    CardBody(state)
                    state.confirm?.let { ConfirmBar(it, onConfirm, Modifier.padding(top = 8.dp)) }
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.cd_close), tint = cs.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun CardBody(state: ConversationState) {
    val cs = MaterialTheme.colorScheme
    state.agentStep?.let { step ->
        Text(step, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        return
    }
    if (state.phase == Phase.SPEAKING) {
        Text(
            spokenText(state.speaking, state.spokenUntil),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        return
    }
    val waiting = state.phase == Phase.LISTENING && state.transcript.isBlank()
    val body = when (state.phase) {
        Phase.LISTENING -> state.transcript.ifBlank { stringResource(R.string.voice_listening_prompt) }
        Phase.THINKING -> state.messages.lastOrNull { it.fromUser }?.text.orEmpty()
        else -> state.hint.ifBlank { state.messages.lastOrNull()?.text.orEmpty() }
    }
    Text(
        body,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        color = if (waiting) cs.onSurfaceVariant else cs.onSurface
    )
}

private const val FADE_MS = 200
private const val SLIDE_MS = 250
private const val SLIDE_FRACTION = 3
