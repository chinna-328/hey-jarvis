package com.screentalk.ui.automation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.automation.Routine
import com.screentalk.ui.settings.Note
import com.screentalk.ui.settings.SectionHeader
import com.screentalk.ui.settings.SwitchRow
import java.util.UUID

private val PICKER_MAX_HEIGHT = 360.dp
private const val MIN_STEP_LINES = 4

@Composable
internal fun TriggersSection(state: AutomationUiState, vm: AutomationViewModel, req: AutomationRequests) {
    var picking by rememberSaveable { mutableStateOf(false) }
    SectionHeader(stringResource(R.string.automation_triggers))
    ListItem(
        content = { Text(stringResource(R.string.trigger_car)) },
        supportingContent = {
            Text(state.carName?.let { stringResource(R.string.trigger_car_set, it) } ?: stringResource(R.string.trigger_car_none))
        },
        modifier = Modifier.clickable {
            if (!state.bluetoothAllowed) req.bluetooth()
            vm.loadPairedDevices()
            picking = true
        }
    )
    SwitchRow(stringResource(R.string.trigger_calendar), stringResource(R.string.trigger_calendar_detail), state.calendarMeetings) {
        vm.setCalendarMeetings(it)
        if (it && !state.calendarAllowed) req.calendar()
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.trigger_car)) },
            text = {
                if (state.pairedDevices.isEmpty()) {
                    Text(stringResource(R.string.trigger_car_empty))
                } else {
                    LazyColumn(Modifier.heightIn(max = PICKER_MAX_HEIGHT)) {
                        items(state.pairedDevices, key = { it.second }) { d ->
                            ListItem(
                                content = { Text(d.first) },
                                modifier = Modifier.clickable {
                                    vm.setCar(d)
                                    picking = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) } },
            dismissButton = {
                if (state.carName != null) {
                    TextButton(onClick = {
                        vm.setCar(null)
                        picking = false
                    }) { Text(stringResource(R.string.trigger_car_remove)) }
                }
            }
        )
    }
}

@Composable
internal fun RoutinesSection(state: AutomationUiState, vm: AutomationViewModel) {
    var editing by remember { mutableStateOf<Routine?>(null) }
    SectionHeader(stringResource(R.string.automation_routines))
    Note(stringResource(R.string.routines_detail))
    state.routines.forEach { r ->
        ListItem(
            content = { Text("“${r.phrase}”") },
            supportingContent = { Text(r.steps.joinToString(" · ")) },
            trailingContent = {
                IconButton(onClick = { vm.deleteRoutine(r.id) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
            },
            modifier = Modifier.clickable { editing = r }
        )
    }
    ListItem(
        leadingContent = { Icon(Icons.Outlined.Add, null) },
        content = { Text(stringResource(R.string.routines_add)) },
        modifier = Modifier.clickable { editing = Routine(UUID.randomUUID().toString(), "", emptyList()) }
    )
    editing?.let { r ->
        RoutineEditor(r, onSave = {
            vm.saveRoutine(it)
            editing = null
        }, onDismiss = { editing = null })
    }
}

@Composable
private fun RoutineEditor(routine: Routine, onSave: (Routine) -> Unit, onDismiss: () -> Unit) {
    var phrase by remember { mutableStateOf(routine.phrase) }
    var steps by remember { mutableStateOf(routine.steps.joinToString("\n")) }
    val stepList = steps.lines().map { it.trim() }.filter { it.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.routines_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text(stringResource(R.string.routines_phrase)) },
                    placeholder = { Text(stringResource(R.string.routines_phrase_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = steps,
                    onValueChange = { steps = it },
                    label = { Text(stringResource(R.string.routines_steps)) },
                    placeholder = { Text(stringResource(R.string.routines_steps_hint)) },
                    minLines = MIN_STEP_LINES,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = phrase.isNotBlank() && stepList.isNotEmpty(),
                onClick = { onSave(routine.copy(phrase = phrase.trim(), steps = stepList)) }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
