package com.screentalk.ui.automation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.screentalk.R
import com.screentalk.automation.Audience
import com.screentalk.automation.Mode
import com.screentalk.automation.ModeNotifier
import com.screentalk.ui.settings.Note
import com.screentalk.ui.settings.PermissionRow
import com.screentalk.ui.settings.RadioRow
import com.screentalk.ui.settings.SectionHeader
import com.screentalk.ui.settings.SwitchRow

@Composable
internal fun ModeSection(state: AutomationUiState, vm: AutomationViewModel) {
    SectionHeader(stringResource(R.string.automation_mode), divider = false)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Mode.entries.forEach { m ->
            FilterChip(selected = state.mode == m, onClick = { vm.setMode(m) }, label = { Text(stringResource(ModeNotifier.modeName(m))) })
        }
    }
    Note(stringResource(R.string.automation_mode_detail))
}

@Composable
internal fun AutoReplySection(state: AutomationUiState, vm: AutomationViewModel, req: AutomationRequests) {
    SectionHeader(stringResource(R.string.automation_auto_reply))
    SwitchRow(stringResource(R.string.auto_reply_messages), stringResource(R.string.auto_reply_messages_detail), state.autoReplyMessages) {
        vm.setAutoReplyMessages(it)
        if (it && !state.notificationAccess) req.notificationAccess()
    }
    SwitchRow(stringResource(R.string.auto_reply_calls), stringResource(R.string.auto_reply_calls_detail), state.autoReplyCalls) {
        vm.setAutoReplyCalls(it)
        if (it && !state.callerIdRole) req.callerId()
        if (it && !state.smsAllowed) req.callsAndSms()
    }
    Note(stringResource(R.string.auto_reply_who))
    Audience.entries.forEach { a ->
        RadioRow(
            label = stringResource(
                when (a) {
                    Audience.EVERYONE -> R.string.audience_everyone
                    Audience.UNKNOWN_ONLY -> R.string.audience_unknown
                    Audience.EXCEPT_STARRED -> R.string.audience_except_starred
                }
            ),
            selected = state.audience == a,
            onClick = { vm.setAudience(a) }
        )
    }
    ReplyField(stringResource(R.string.auto_reply_message_text), state.messageReply, state.defaultMessageReply, vm::setMessageReply)
    ReplyField(stringResource(R.string.auto_reply_call_text), state.callReply, state.defaultCallReply, vm::setCallReply)
    Note(stringResource(R.string.auto_reply_template_tip))
}

@Composable
private fun ReplyField(label: String, value: String, default: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(default) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
internal fun CallsSection(state: AutomationUiState, vm: AutomationViewModel, req: AutomationRequests) {
    SectionHeader(stringResource(R.string.automation_calls))
    SwitchRow(stringResource(R.string.announce_calls), stringResource(R.string.announce_calls_detail), state.announceCalls) {
        vm.setAnnounceCalls(it)
        if (it && !(state.answerAllowed && state.contactsAllowed)) req.callControl()
        if (it && !state.notificationAccess) req.notificationAccess()
    }
}

@Composable
internal fun AutomationPermissions(state: AutomationUiState, req: AutomationRequests) {
    SectionHeader(stringResource(R.string.automation_permissions))
    val allow = stringResource(R.string.action_allow)
    val open = stringResource(R.string.action_open)
    PermissionRow(
        stringResource(R.string.perm_calls_sms),
        state.callsAllowed && state.smsAllowed,
        stringResource(R.string.perm_calls_sms_detail),
        allow,
        req.callsAndSms
    )
    PermissionRow(
        stringResource(R.string.perm_notification_access),
        state.notificationAccess,
        stringResource(R.string.perm_notification_access_detail),
        open,
        req.notificationAccess
    )
    PermissionRow(
        stringResource(R.string.perm_caller_id),
        state.callerIdRole,
        stringResource(R.string.perm_caller_id_detail),
        allow,
        req.callerId
    )
    PermissionRow(
        stringResource(R.string.perm_call_control),
        state.answerAllowed && state.contactsAllowed,
        stringResource(R.string.perm_call_control_detail),
        allow,
        req.callControl
    )
    PermissionRow(stringResource(R.string.perm_dnd), state.dndAccess, stringResource(R.string.perm_dnd_detail), open, req.dnd)
}
