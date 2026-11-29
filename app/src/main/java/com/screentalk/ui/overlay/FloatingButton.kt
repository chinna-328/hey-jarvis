package com.screentalk.ui.overlay

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.conversation.ConversationState
import com.screentalk.conversation.Phase

/** The floating Jarvis button. Tap = chat, long-press = talk, drag = move. Shows what Jarvis is doing. */
@Composable
fun FloatingButton(
    state: ConversationState,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val listening = state.phase == Phase.LISTENING
    val description = stringResource(R.string.cd_floating_button)
    Box(
        Modifier.size(68.dp)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onTap()
                    },
                    onLongPress = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onLongPress()
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (listening) {
            val t = rememberInfiniteTransition(label = "pulse")
            val s by t.animateFloat(1f, PULSE_MAX, infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse), label = "s")
            Box(Modifier.size(52.dp).scale(s + state.level * LEVEL_SCALE).alpha(PULSE_ALPHA).background(cs.error, CircleShape))
        }
        Surface(
            shape = CircleShape,
            color = if (listening) cs.error else cs.primary,
            contentColor = if (listening) cs.onError else cs.onPrimary,
            shadowElevation = 6.dp,
            modifier = Modifier.size(52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) { PhaseIcon(state.phase, iconSize = 24.dp, spinnerSize = 22.dp) }
        }
    }
}

private const val PULSE_MAX = 1.25f
private const val PULSE_MS = 800
private const val PULSE_ALPHA = 0.3f
private const val LEVEL_SCALE = 0.15f
