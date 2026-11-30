package com.screentalk.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.OfflineBolt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentalk.BuildConfig
import com.screentalk.R
import com.screentalk.ui.components.ProfileAvatar

/** Settings, like ChatGPT's: grouped rows that open a page each, with search at the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpen: (SettingsPage) -> Unit,
    vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    val entries = SettingsPage.entries.map { SettingsEntry(it, stringResource(it.title), stringResource(it.keywords)) }
    val shown = filterSettings(entries, query).map { it.page }.toSet()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                },
                actions = { IconButton(onClick = { about = true }) { Icon(Icons.Outlined.Info, stringResource(R.string.about_title)) } }
            )
        },
        bottomBar = { SearchSettings(query) { query = it } }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom =
                    padding.calculateBottomPadding() + 16.dp
            )
        ) {
            item("account") {
                SettingsGroup(
                    listOfNotNull(
                        row(
                            SettingsPage.ACCOUNT,
                            shown,
                            onOpen,
                            value = state.userName.ifBlank {
                                null
                            }
                        ) { ProfileAvatar(state.userName, size = 28.dp) },
                        row(SettingsPage.PROVIDER, shown, onOpen, value = state.provider.label) { RowIcon(Icons.Outlined.AutoAwesome) }
                    )
                )
            }
            item("automation") {
                SettingsGroup(
                    listOfNotNull(
                        row(SettingsPage.AUTOMATION, shown, onOpen, subtitle = stringResource(R.string.automation_entry_detail)) {
                            RowIcon(Icons.Outlined.Tune)
                        }
                    )
                )
            }
            item("general") {
                SettingsGroup(
                    listOfNotNull(
                        row(SettingsPage.VOICE, shown, onOpen) { RowIcon(Icons.Outlined.GraphicEq) },
                        row(SettingsPage.OFFLINE, shown, onOpen) { RowIcon(Icons.Outlined.OfflineBolt) },
                        row(
                            SettingsPage.WAKE,
                            shown,
                            onOpen,
                            value = state.wakeLabel?.takeIf {
                                state.wakeEnabled
                            }
                        ) { RowIcon(Icons.Outlined.Mic) },
                        row(SettingsPage.MEMORY, shown, onOpen) { RowIcon(Icons.Outlined.Lightbulb) },
                        row(SettingsPage.PERMISSIONS, shown, onOpen) { RowIcon(Icons.Outlined.VerifiedUser) },
                        row(SettingsPage.PRIVACY, shown, onOpen) { RowIcon(Icons.Outlined.Security) },
                        row(SettingsPage.DATA, shown, onOpen) { RowIcon(Icons.Outlined.Inventory2) }
                    )
                )
            }
            if (shown.isEmpty()) item("none") { Note(stringResource(R.string.settings_no_match, query)) }
        }
    }
    if (about) AboutDialog { about = false }
}

/** A row for [page], or null when search hides it. */
private fun row(
    page: SettingsPage,
    shown: Set<SettingsPage>,
    onOpen: (SettingsPage) -> Unit,
    subtitle: String? = null,
    value: String? = null,
    leading: @Composable () -> Unit
): (@Composable () -> Unit)? = if (page !in shown) {
    null
} else {
    { SettingsRow(stringResource(page.title), onClick = { onOpen(page) }, leading = leading, subtitle = subtitle, value = value) }
}

@Composable
private fun RowIcon(icon: ImageVector) = Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)

@Composable
private fun SearchSettings(query: String, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
        TextField(
            value = query,
            onValueChange = onChange,
            placeholder = { Text(stringResource(R.string.settings_search)) },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        onChange("")
                    }) { Icon(Icons.Outlined.Close, stringResource(R.string.cd_clear)) }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(SEARCH_RADIUS),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_title)) },
        text = { Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } }
    )
}

private val SEARCH_RADIUS = 28.dp
