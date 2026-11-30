package com.screentalk.ui.drawer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.data.chat.ChatSummary
import com.screentalk.ui.components.ProfileAvatar
import com.screentalk.ui.home.HomeUiState

/**
 * The side menu, like ChatGPT's: name and search at the top, a few places, your recent chats,
 * then a Chat button and your profile at the bottom.
 */
@Composable
fun JarvisDrawer(state: HomeUiState, query: String, onQuery: (String) -> Unit, actions: DrawerActions) {
    var searching by rememberSaveable { mutableStateOf(false) }
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, drawerShape = RoundedCornerShape(0.dp)) {
        Column(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding()) {
            Header(searching, query, onQuery, onSearch = { searching = it })
            val chats = if (searching && query.isNotBlank()) state.groups.flatMap { it.second } else state.recent
            LazyColumn(Modifier.weight(1f)) {
                if (!searching) {
                    item("places") { Places(actions) }
                    item("divider") { HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) }
                }
                items(chats, key = { it.id }) { c -> ChatTitle(c) { actions.onOpenChat(c.id) } }
                if (!searching && state.hasChats) {
                    item("all") {
                        Text(
                            stringResource(R.string.drawer_see_all),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable(
                                onClick = actions.onSeeAll
                            ).padding(horizontal = 28.dp, vertical = 14.dp)
                        )
                    }
                }
                if (searching && state.noResults) item("none") { Hint(stringResource(R.string.home_no_results, query)) }
                if (!state.hasChats && !searching) item("empty") { Hint(stringResource(R.string.drawer_no_chats)) }
            }
            BottomBar(state.profileName, actions)
        }
    }
}

@Composable
private fun Header(searching: Boolean, query: String, onQuery: (String) -> Unit, onSearch: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.home_search)) },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.weight(1f).focusRequester(focus)
            )
            Spacer(Modifier.width(8.dp))
            RoundButton(Icons.Outlined.Close, stringResource(R.string.cd_close)) {
                onQuery("")
                onSearch(false)
            }
        } else {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            RoundButton(Icons.Outlined.Search, stringResource(R.string.home_search)) { onSearch(true) }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) { Icon(icon, description) }
}

@Composable
private fun Places(actions: DrawerActions) {
    Column(Modifier.padding(top = 8.dp)) {
        Place(Icons.Outlined.Tune, stringResource(R.string.automation_title), actions.onAutomation)
        Place(Icons.AutoMirrored.Outlined.EventNote, stringResource(R.string.automation_routines), actions.onAutomation)
        Place(Icons.Outlined.Lightbulb, stringResource(R.string.settings_memory), actions.onMemory)
        Place(Icons.Outlined.History, stringResource(R.string.automation_activity), actions.onAutomation)
    }
}

@Composable
private fun Place(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ChatTitle(c: ChatSummary, onClick: () -> Unit) {
    Text(
        c.title,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 14.dp)
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp)
    )
}

@Composable
private fun BottomBar(name: String, actions: DrawerActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Button(
            onClick = actions.onNewChat,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding
        ) {
            Icon(Icons.Outlined.EditNote, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.drawer_chat), style = MaterialTheme.typography.titleMedium)
        }
        IconButton(onClick = actions.onProfile, modifier = Modifier.size(56.dp)) {
            ProfileAvatar(name, size = 44.dp)
        }
    }
}
