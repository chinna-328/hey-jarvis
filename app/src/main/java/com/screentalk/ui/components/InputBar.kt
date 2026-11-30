package com.screentalk.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.conversation.ConversationState
import com.screentalk.conversation.Phase

/** Text field with photo, mic and send. While listening, the mic button sends right away. */
@Composable
fun InputBar(state: ConversationState, actions: InputActions, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    val listening = state.phase == Phase.LISTENING
    val photo = state.pendingPhoto
    val canSend = text.isNotBlank() || photo != null
    val send = {
        if (canSend) {
            actions.onSend(text)
            text = ""
        }
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        state.confirm?.let { ConfirmBar(it, actions.onConfirm, Modifier.padding(bottom = 8.dp)) }
        if (photo != null) PendingPhoto(photo, actions.onClearPhoto)
        if (state.hint.isNotBlank() && !listening) {
            Text(
                state.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            actions.onPickPhoto?.let { AttachButton(it) }
            TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = {
                    Text(
                        stringResource(
                            when {
                                listening -> R.string.phase_listening
                                photo != null -> R.string.input_hint_photo
                                else -> R.string.input_hint
                            }
                        )
                    )
                },
                maxLines = 4,
                shape = RoundedCornerShape(28.dp),
                colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            if (canSend) {
                FilledIconButton(onClick = send, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.cd_send))
                }
            } else {
                MicButton(listening, actions.onMic)
            }
        }
    }
}

@Composable
private fun PendingPhoto(photo: androidx.compose.ui.graphics.ImageBitmap, onClear: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.padding(start = 8.dp, bottom = 8.dp)) {
        Image(
            photo,
            stringResource(R.string.cd_photo_to_send),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
        )
        Surface(
            shape = CircleShape,
            color = cs.inverseSurface,
            contentColor = cs.inverseOnSurface,
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp).clickable(onClick = onClear)
        ) { Icon(Icons.Filled.Close, stringResource(R.string.cd_remove_photo), Modifier.padding(3.dp)) }
    }
}

@Composable
private fun AttachButton(onPick: (camera: Boolean) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.AddPhotoAlternate, stringResource(R.string.cd_add_photo)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.photo_take)) },
                leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) },
                onClick = {
                    open = false
                    onPick(true)
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.photo_gallery)) },
                leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) },
                onClick = {
                    open = false
                    onPick(false)
                }
            )
        }
    }
}

@Composable
private fun MicButton(listening: Boolean, onMic: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    FilledIconButton(
        onClick = onMic,
        modifier = Modifier.size(52.dp),
        colors = if (listening) {
            IconButtonDefaults.filledIconButtonColors(containerColor = cs.error, contentColor = cs.onError)
        } else {
            IconButtonDefaults.filledIconButtonColors()
        }
    ) {
        Icon(
            if (listening) Icons.Filled.ArrowUpward else Icons.Filled.Mic,
            stringResource(if (listening) R.string.cd_send_now else R.string.cd_talk)
        )
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
)
