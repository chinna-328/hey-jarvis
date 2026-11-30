package com.screentalk.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.conversation.ConversationState
import com.screentalk.conversation.Phase
import com.screentalk.conversation.UiMessage

private val UserShape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
private val AssistantShape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
private const val LIVE_ALPHA = 0.6f
private const val STREAMING_CURSOR = " ▍"

/** Title for the current [phase] ("Listening…", "Thinking…"). */
@Composable
fun phaseLabel(phase: Phase): String = stringResource(
    when (phase) {
        Phase.IDLE -> R.string.app_name
        Phase.LISTENING -> R.string.phase_listening
        Phase.THINKING -> R.string.phase_thinking
        Phase.SPEAKING -> R.string.phase_speaking
    }
)

/** The conversation: user bubbles on the right, Jarvis on the left, live transcript and typing dots. */
@Composable
fun MessageList(state: ConversationState, modifier: Modifier = Modifier, onReadAloud: (String) -> Unit = {}) {
    val list = rememberLazyListState()
    val live = state.phase == Phase.LISTENING && state.transcript.isNotBlank()
    val thinking = state.phase == Phase.THINKING && state.messages.none { it.streaming }
    LaunchedEffect(state.messages.size, live, thinking) {
        val last = state.messages.size + (if (live) 1 else 0) + (if (thinking) 1 else 0) - 1
        if (last >= 0) list.animateScrollToItem(last)
    }
    LazyColumn(
        state = list,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(state.messages, key = { _, m -> m.id }) { i, m ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (i > 0 && i == state.foldedCount) FoldedMarker()
                if (m.fromUser) UserBubble(m.text, image = m.image) else AssistantBubble(m, onReadAloud)
            }
        }
        if (live) item("live") { UserBubble(state.transcript, live = true) }
        if (thinking) item("thinking") { TypingDots() }
    }
}

/** Marks where the summarized part of a long chat ends (older messages go to the AI as a summary). */
@Composable
private fun FoldedMarker() {
    Text(
        stringResource(R.string.chat_folded),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        textAlign = TextAlign.Center
    )
}

@Composable
fun UserBubble(text: String, live: Boolean = false, image: ImageBitmap? = null) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (image != null) {
            Image(
                image,
                stringResource(R.string.cd_attached_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(bottom = 4.dp).size(180.dp).clip(RoundedCornerShape(16.dp))
            )
        }
        MessageMenuBox(text, onReadAloud = null) { menu ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = UserShape,
                modifier = menu.widthIn(max = 300.dp).alpha(if (live) LIVE_ALPHA else 1f)
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
fun AssistantBubble(m: UiMessage, onReadAloud: (String) -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(end = 40.dp)) {
        MessageMenuBox(m.text, onReadAloud = if (m.streaming) null else onReadAloud) { menu ->
            Surface(color = if (m.isError) cs.errorContainer else cs.surfaceContainerHigh, shape = AssistantShape, modifier = menu) {
                Text(
                    if (m.streaming) m.text + STREAMING_CURSOR else m.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (m.isError) cs.onErrorContainer else cs.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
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
        if (m.onDevice) {
            Row(Modifier.padding(start = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.on_your_phone), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        if (m.usedWeb) {
            Row(Modifier.padding(start = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Public, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.from_the_web), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = AssistantShape) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(DOTS) { i ->
                val a by t.animateFloat(
                    DOT_MIN_ALPHA,
                    1f,
                    infiniteRepeatable(tween(DOT_MS, delayMillis = i * DOT_STAGGER_MS), RepeatMode.Reverse),
                    label = "d$i"
                )
                Box(Modifier.size(7.dp).alpha(a).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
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
        addStyle(SpanStyle(color = cs.onSurfaceVariant.copy(alpha = UNSPOKEN_ALPHA)), done, text.length)
    }
}

private const val DOTS = 3
private const val DOT_MS = 500
private const val DOT_STAGGER_MS = 150
private const val DOT_MIN_ALPHA = 0.25f
private const val UNSPOKEN_ALPHA = 0.7f
