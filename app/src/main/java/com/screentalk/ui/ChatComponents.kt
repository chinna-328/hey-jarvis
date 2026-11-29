package com.screentalk.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

fun phaseLabel(p: Phase) = when (p) {
    Phase.IDLE -> "Jarvis"
    Phase.LISTENING -> "Listening…"
    Phase.THINKING -> "Thinking…"
    Phase.SPEAKING -> "Speaking"
}

/** The conversation: user bubbles on the right, Jarvis on the left, live transcript and typing dots. */
@Composable
fun MessageList(state: JarvisState, modifier: Modifier = Modifier, onReadAloud: (String) -> Unit = {}) {
    val list = rememberLazyListState()
    val live = state.phase == Phase.LISTENING && state.transcript.isNotBlank()
    val thinking = state.phase == Phase.THINKING
    LaunchedEffect(state.messages.size, live, thinking) {
        val last = state.messages.size + (if (live) 1 else 0) + (if (thinking) 1 else 0) - 1
        if (last >= 0) list.animateScrollToItem(last)
    }
    LazyColumn(
        state = list,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(state.messages, key = { it.id }) { m ->
            if (m.fromUser) UserBubble(m.text, image = m.image) else AssistantBubble(m, onReadAloud)
        }
        if (live) item("live") { UserBubble(state.transcript, live = true) }
        if (thinking && state.messages.none { it.streaming }) item("thinking") { TypingDots() }
    }
}

@Composable
fun UserBubble(text: String, live: Boolean = false, image: ImageBitmap? = null) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (image != null) {
            Image(
                image, "Attached photo", contentScale = ContentScale.Crop,
                modifier = Modifier.padding(bottom = 4.dp).size(180.dp).clip(RoundedCornerShape(16.dp)),
            )
        }
        MessageMenuBox(text, onReadAloud = null) { mod ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                modifier = mod.widthIn(max = 300.dp).alpha(if (live) 0.6f else 1f),
            ) {
                Text(
                    text, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** Long-press a message for Copy, Share and (for replies) Read aloud. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageMenuBox(text: String, onReadAloud: ((String) -> Unit)?, content: @Composable (Modifier) -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    Box {
        content(Modifier.combinedClickable(onClick = {}, onLongClick = {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); open = true
        }))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = {
                open = false
                ctx.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("Jarvis", text))
            })
            DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = {
                open = false
                ctx.startActivity(
                    android.content.Intent.createChooser(
                        android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, text), "Share",
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            })
            if (onReadAloud != null) {
                DropdownMenuItem(text = { Text("Read aloud") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.VolumeUp, null) },
                    onClick = { open = false; onReadAloud(text) })
            }
        }
    }
}

@Composable
fun AssistantBubble(m: UiMessage, onReadAloud: (String) -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(end = 40.dp)) {
        MessageMenuBox(m.text, onReadAloud = if (m.streaming) null else onReadAloud) { mod ->
            Surface(
                color = if (m.isError) cs.errorContainer else cs.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp),
                modifier = mod,
            ) {
                Text(
                    if (m.streaming) m.text + " ▍" else m.text, style = MaterialTheme.typography.bodyLarge,
                    color = if (m.isError) cs.onErrorContainer else cs.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        m.notes.forEach { note ->
            Row(Modifier.padding(start = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = cs.primary)
                Spacer(Modifier.width(6.dp))
                Text(note, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
        }
        if (m.usedWeb) {
            Row(Modifier.padding(start = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Public, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text("From the web", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { i ->
                val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(500, delayMillis = i * 150), RepeatMode.Reverse), label = "d$i")
                Box(Modifier.size(7.dp).alpha(a).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
            }
        }
    }
}

/** Empty conversation: a short greeting and tappable suggestions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmptyChat(title: String, subtitle: String, suggestions: List<String>, onSend: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            suggestions.forEach { s -> AssistChip(onClick = { onSend(s) }, label = { Text(s) }) }
        }
    }
}

/** Text field with mic/send. While listening, the button sends right away. */
@Composable
fun InputBar(
    state: JarvisState, onSend: (String) -> Unit, onMic: () -> Unit, modifier: Modifier = Modifier,
    onPickPhoto: ((camera: Boolean) -> Unit)? = null, onClearPhoto: () -> Unit = {},
) {
    var text by remember { mutableStateOf("") }
    var attachMenu by remember { mutableStateOf(false) }
    val listening = state.phase == Phase.LISTENING
    val cs = MaterialTheme.colorScheme
    val photo = state.pendingPhoto
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (photo != null) {
            Box(Modifier.padding(start = 8.dp, bottom = 8.dp)) {
                Image(photo, "Photo to send", contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)))
                Surface(shape = CircleShape, color = cs.inverseSurface, contentColor = cs.inverseOnSurface,
                    modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp).clickable(onClick = onClearPhoto)) {
                    Icon(Icons.Filled.Close, "Remove photo", Modifier.padding(3.dp))
                }
            }
        }
        if (state.hint.isNotBlank() && !listening) {
            Text(
                state.hint, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onPickPhoto != null) {
                Box {
                    IconButton(onClick = { attachMenu = true }) { Icon(Icons.Outlined.AddPhotoAlternate, "Add a photo") }
                    DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                        DropdownMenuItem(text = { Text("Take photo") }, leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) },
                            onClick = { attachMenu = false; onPickPhoto(true) })
                        DropdownMenuItem(text = { Text("Choose from gallery") }, leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) },
                            onClick = { attachMenu = false; onPickPhoto(false) })
                    }
                }
            }
            TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(if (listening) "Listening…" else if (photo != null) "Ask about this photo" else "Message Jarvis") },
                maxLines = 4,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedContainerColor = cs.surfaceContainerHighest, unfocusedContainerColor = cs.surfaceContainerHighest,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank() || photo != null) { onSend(text); text = "" } }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            if (text.isNotBlank() || photo != null) {
                FilledIconButton(onClick = { onSend(text); text = "" }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send")
                }
            } else {
                FilledIconButton(
                    onClick = onMic,
                    modifier = Modifier.size(52.dp),
                    colors = if (listening) IconButtonDefaults.filledIconButtonColors(containerColor = cs.error, contentColor = cs.onError)
                    else IconButtonDefaults.filledIconButtonColors(),
                ) {
                    Icon(if (listening) Icons.Filled.ArrowUpward else Icons.Filled.Mic, if (listening) "Send now" else "Talk")
                }
            }
        }
    }
}

/** The spoken answer: words already said in full colour, the rest dimmed. */
@Composable
fun spokenText(text: String, until: Int): AnnotatedString {
    val cs = MaterialTheme.colorScheme
    return buildAnnotatedString {
        append(text)
        val done = until.coerceIn(0, text.length)
        addStyle(SpanStyle(color = cs.onSurface), 0, done)
        addStyle(SpanStyle(color = cs.onSurfaceVariant.copy(alpha = 0.7f)), done, text.length)
    }
}
