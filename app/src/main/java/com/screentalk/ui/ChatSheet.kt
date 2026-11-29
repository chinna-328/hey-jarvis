package com.screentalk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val SCREEN_SUGGESTIONS = listOf("Summarize this screen", "Explain this", "What should I do here?")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/** Chat over any app: a bottom sheet with the conversation. Swipe down, tap outside, ✕ or back to close. */
@Composable
fun ChatSheet(
    state: JarvisState,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onClose: () -> Unit,
    onRescan: (() -> Unit)?,
    onOpenHistory: (() -> Unit)?,
    onPickPhoto: ((camera: Boolean) -> Unit)? = null,
    onClearPhoto: () -> Unit = {},
    onReadAloud: (String) -> Unit = {},
) {
    var dragY by remember { mutableFloatStateOf(0f) }
    val shownY by animateFloatAsState(dragY, label = "drag")
    val appear = remember { MutableTransitionState(false) }.apply { targetState = true }
    val cs = MaterialTheme.colorScheme

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClose)
        )
        AnimatedVisibility(
            appear, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(300)) { it / 3 } + fadeIn(tween(200)),
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = cs.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.75f).offset { IntOffset(0, shownY.roundToInt()) }
                    .clickable(remember { MutableInteractionSource() }, null) {},
            ) {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    Box(
                        Modifier.fillMaxWidth().draggable(
                            rememberDraggableState { dragY = (dragY + it).coerceAtLeast(0f) },
                            Orientation.Vertical,
                            onDragStopped = { if (dragY > 220f) onClose() else dragY = 0f },
                        ),
                        contentAlignment = Alignment.Center,
                    ) { BottomSheetDefaults.DragHandle() }

                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Jarvis", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.weight(1f))
                        state.appName?.takeIf { it.isNotBlank() }?.let { app ->
                            AssistChip(
                                onClick = { onRescan?.invoke() },
                                enabled = onRescan != null,
                                label = { Text(app, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp)) },
                                leadingIcon = {
                                    val thumb = state.thumbnail
                                    if (thumb != null) Image(thumb, null, Modifier.size(14.dp, 22.dp).clip(RoundedCornerShape(2.dp)), contentScale = ContentScale.Crop)
                                    else Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(18.dp))
                                },
                                trailingIcon = if (onRescan != null) { { Icon(Icons.Filled.Refresh, "Read the screen again", Modifier.size(18.dp)) } } else null,
                            )
                        }
                        if (onOpenHistory != null) IconButton(onClick = onOpenHistory) { Icon(Icons.Outlined.History, "All chats") }
                        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
                    }

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val empty = state.messages.isEmpty() && !(state.phase == Phase.LISTENING && state.transcript.isNotBlank())
                        if (empty) EmptyChat("How can I help?", "Ask anything. I can also see what's on your screen.", SCREEN_SUGGESTIONS, onSend)
                        else MessageList(state, onReadAloud = onReadAloud)
                    }
                    InputBar(state, onSend, onMic, onPickPhoto = onPickPhoto, onClearPhoto = onClearPhoto)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
