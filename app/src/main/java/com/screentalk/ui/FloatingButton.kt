package com.screentalk.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** The floating Jarvis button. Tap = chat, long-press = talk, drag = move. Shows what Jarvis is doing. */
@Composable
fun FloatingButton(
    state: JarvisState,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val listening = state.phase == Phase.LISTENING
    Box(
        Modifier.size(68.dp)
            .semantics { contentDescription = "Jarvis. Tap to chat, long-press to talk." }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { view.performHapticFeedback(HapticFeedbackConstants.CONFIRM); onTap() },
                    onLongPress = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onLongPress() },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { c, d -> c.consume(); onDrag(d.x, d.y) }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (listening) {
            val t = rememberInfiniteTransition(label = "pulse")
            val s by t.animateFloat(1f, 1.25f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "s")
            Box(Modifier.size(52.dp).scale(s + state.level * 0.15f).alpha(0.3f).background(cs.error, CircleShape))
        }
        Surface(
            shape = CircleShape,
            color = if (listening) cs.error else cs.primary,
            contentColor = if (listening) cs.onError else cs.onPrimary,
            shadowElevation = 6.dp,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when (state.phase) {
                    Phase.THINKING -> CircularProgressIndicator(Modifier.size(22.dp), color = cs.onPrimary, strokeWidth = 2.5.dp)
                    Phase.SPEAKING -> Icon(Icons.AutoMirrored.Filled.VolumeUp, null)
                    else -> Icon(Icons.Filled.Mic, null)
                }
            }
        }
    }
}
