package com.screentalk.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.R
import com.screentalk.ui.components.EmptyChat
import com.screentalk.ui.components.InputActions
import com.screentalk.ui.components.InputBar
import com.screentalk.ui.components.MessageList
import com.screentalk.ui.photo.rememberPhotoPicker

/** One conversation inside the app (new, or continued from history). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onBack: () -> Unit, viewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory)) {
    val state = viewModel.state
    val pickPhoto = rememberPhotoPicker(viewModel::attachPhoto)
    LifecycleResumeEffect(viewModel) {
        viewModel.onVisible()
        onPauseOrDispose { viewModel.onHidden() }
    }
    val title = state.messages.firstOrNull { it.fromUser }?.text ?: stringResource(R.string.home_new_chat)
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                },
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    if (state.messages.isNotEmpty() && viewModel.canDelete) {
                        IconButton(onClick = {
                            viewModel.deleteChat()
                            onBack()
                        }) { Icon(Icons.Outlined.Delete, stringResource(R.string.cd_delete_chat)) }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.messages.isEmpty() && state.transcript.isBlank()) {
                    EmptyChat(
                        stringResource(R.string.chat_empty_title),
                        stringResource(R.string.chat_empty_subtitle),
                        stringArrayResource(R.array.app_suggestions).toList(),
                        viewModel::send
                    )
                } else {
                    MessageList(state, onReadAloud = viewModel::readAloud)
                }
            }
            InputBar(
                state,
                InputActions(viewModel::send, viewModel::micPressed, pickPhoto, viewModel::clearPhoto, viewModel::answerConfirm)
            )
        }
    }
}
