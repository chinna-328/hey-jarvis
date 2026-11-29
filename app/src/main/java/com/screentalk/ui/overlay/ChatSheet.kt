package com.screentalk.ui.overlay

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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.conversation.ConversationState
import com.screentalk.conversation.Phase
import com.screentalk.ui.components.EmptyChat
import com.screentalk.ui.components.InputActions
import com.screentalk.ui.components.InputBar
import com.screentalk.ui.components.MessageList
import kotlin.math.roundToInt

/** Chat over any app: a bottom sheet with the conversation. Swipe down, tap outside, ✕ or back to close. */
@Composable
fun ChatSheet(state: ConversationState, input: InputActions, actions: SheetActions) {
    var dragY by remember { mutableFloatStateOf(0f) }
    val shownY by animateFloatAsState(dragY, label = "drag")
    val appear = remember { MutableTransitionState(false) }.apply { targetState = true }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = SCRIM_ALPHA))
                .clickable(remember { MutableInteractionSource() }, null, onClick = actions.onClose)
        )
        AnimatedVisibility(
            appear,
            Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(ENTER_MS)) { it / ENTER_FRACTION } + fadeIn(tween(FADE_MS))
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
                    .fillMaxHeight(SHEET_HEIGHT)
                    .offset { IntOffset(0, shownY.roundToInt()) }
                    .clickable(remember { MutableInteractionSource() }, null) {}
            ) {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    DragHandle(onDrag = { dragY = (dragY + it).coerceAtLeast(0f) }) {
                        if (dragY > CLOSE_DRAG_PX) actions.onClose() else dragY = 0f
                    }
                    SheetHeader(state, actions)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val empty = state.messages.isEmpty() && !(state.phase == Phase.LISTENING && state.transcript.isNotBlank())
                        if (empty) {
                            EmptyChat(
                                stringResource(R.string.sheet_empty_title),
                                stringResource(R.string.sheet_empty_subtitle),
                                stringArrayResource(R.array.screen_suggestions).toList(),
                                input.onSend
                            )
                        } else {
                            MessageList(state, onReadAloud = actions.onReadAloud)
                        }
                    }
                    InputBar(state, input)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DragHandle(onDrag: (Float) -> Unit, onDragStopped: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().draggable(rememberDraggableState(onDrag), Orientation.Vertical, onDragStopped = { onDragStopped() }),
        contentAlignment = Alignment.Center
    ) { BottomSheetDefaults.DragHandle() }
}

@Composable
private fun SheetHeader(state: ConversationState, actions: SheetActions) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.weight(1f))
        state.appName?.takeIf { it.isNotBlank() }?.let { app -> ScreenChip(app, state, actions.onRescan) }
        actions.onOpenHistory?.let { IconButton(onClick = it) { Icon(Icons.Outlined.History, stringResource(R.string.cd_all_chats)) } }
        IconButton(onClick = actions.onClose) { Icon(Icons.Filled.Close, stringResource(R.string.cd_close)) }
    }
}

/** The app the chat is about, with its screenshot; tap to read the screen again. */
@Composable
private fun ScreenChip(app: String, state: ConversationState, onRescan: (() -> Unit)?) {
    AssistChip(
        onClick = { onRescan?.invoke() },
        enabled = onRescan != null,
        label = { Text(app, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp)) },
        leadingIcon = {
            val thumb = state.thumbnail
            if (thumb != null) {
                Image(thumb, null, Modifier.size(14.dp, 22.dp).clip(RoundedCornerShape(2.dp)), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(18.dp))
            }
        },
        trailingIcon = onRescan?.let {
            { Icon(Icons.Filled.Refresh, stringResource(R.string.cd_rescan), Modifier.size(18.dp)) }
        }
    )
}

private const val SCRIM_ALPHA = 0.32f
private const val SHEET_HEIGHT = 0.75f
private const val CLOSE_DRAG_PX = 220f
private const val ENTER_MS = 300
private const val FADE_MS = 200
private const val ENTER_FRACTION = 3
