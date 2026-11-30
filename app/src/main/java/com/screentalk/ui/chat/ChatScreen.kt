package com.screentalk.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.R
import com.screentalk.ui.components.EmptyChat
import com.screentalk.ui.components.InputActions
import com.screentalk.ui.components.InputBar
import com.screentalk.ui.components.MessageList
import com.screentalk.ui.components.SetupCard
import com.screentalk.ui.drawer.DrawerActions
import com.screentalk.ui.drawer.JarvisDrawer
import com.screentalk.ui.home.HomeViewModel
import com.screentalk.ui.photo.rememberPhotoPicker
import kotlinx.coroutines.launch

/**
 * The app's main screen, like ChatGPT: a chat (new, or from history) with ☰ for the side menu
 * ([JarvisDrawer]) and a new-chat button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    nav: DrawerActions,
    viewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory),
    home: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state = viewModel.state
    val homeState by home.uiState.collectAsStateWithLifecycle()
    val query by home.query.collectAsStateWithLifecycle()
    val pickPhoto = rememberPhotoPicker(viewModel::attachPhoto)
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(viewModel) {
        viewModel.onVisible()
        home.refresh()
        onPauseOrDispose { viewModel.onHidden() }
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    // Every menu action closes the menu first.
    fun closing(action: () -> Unit) = {
        scope.launch { drawer.close() }
        action()
    }
    val menu = DrawerActions(
        onNewChat = closing(nav.onNewChat),
        onOpenChat = { id -> closing { nav.onOpenChat(id) }() },
        onSeeAll = closing(nav.onSeeAll),
        onAutomation = closing(nav.onAutomation),
        onMemory = closing(nav.onMemory),
        onProfile = closing(nav.onProfile)
    )

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = { JarvisDrawer(homeState, query, home::onQueryChange, menu) }
    ) {
        Scaffold(
            topBar = {
                ChatTopBar(
                    title = state.messages.firstOrNull { it.fromUser }?.text ?: stringResource(R.string.app_name),
                    canDelete = state.messages.isNotEmpty() && viewModel.canDelete,
                    onMenu = { scope.launch { drawer.open() } },
                    onNewChat = nav.onNewChat,
                    onDelete = {
                        viewModel.deleteChat()
                        nav.onNewChat()
                    }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state.messages.isEmpty() && state.transcript.isBlank()) {
                        Column {
                            if (homeState.setupMissing.isNotEmpty()) SetupCard(homeState.setupMissing, nav.onProfile)
                            EmptyChat(
                                stringResource(R.string.chat_empty_title),
                                stringResource(R.string.chat_empty_subtitle),
                                stringArrayResource(R.array.app_suggestions).toList(),
                                viewModel::send
                            )
                        }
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(title: String, canDelete: Boolean, onMenu: () -> Unit, onNewChat: () -> Unit, onDelete: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    TopAppBar(
        navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, stringResource(R.string.cd_menu)) } },
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            IconButton(onClick = onNewChat) { Icon(Icons.Outlined.EditNote, stringResource(R.string.home_new_chat)) }
            if (canDelete) {
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.cd_more)) }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cd_delete_chat)) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                            onClick = {
                                more = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    )
}
