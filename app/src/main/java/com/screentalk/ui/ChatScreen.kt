package com.screentalk.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.screentalk.ChatController

private val APP_SUGGESTIONS = listOf("What's the weather today?", "Explain something simply", "Help me write a message")

/** One conversation inside the app (new, or continued from history). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(controller: ChatController, onBack: () -> Unit, onDelete: (() -> Unit)?) {
    val state = controller.state
    val ctx = LocalContext.current
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { PhotoPickerActivity.loadJpeg(ctx, it) }?.let { controller.attachPhoto(it) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) cameraUri?.let { PhotoPickerActivity.loadJpeg(ctx, it) }?.let { controller.attachPhoto(it) }
    }
    val title = state.messages.firstOrNull { it.fromUser }?.text ?: "New chat"
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete chat") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.messages.isEmpty() && state.transcript.isBlank())
                    EmptyChat("Ask Jarvis anything", "Type or tap the mic.", APP_SUGGESTIONS) { controller.send(it) }
                else MessageList(state, onReadAloud = { controller.readAloud(it) })
            }
            InputBar(
                state, onSend = { controller.send(it) }, onMic = { controller.micPressed() },
                onPickPhoto = { useCamera ->
                    if (useCamera) { cameraUri = PhotoPickerActivity.cameraFile(ctx); camera.launch(cameraUri!!) }
                    else gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onClearPhoto = { controller.clearPhoto() },
            )
        }
    }
}
