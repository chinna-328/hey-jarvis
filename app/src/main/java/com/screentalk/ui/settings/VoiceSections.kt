package com.screentalk.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.screentalk.R
import com.screentalk.data.settings.Languages
import com.screentalk.data.settings.SettingsRepository
import kotlin.math.roundToInt

private val VOICE_SCALE_RANGE = 0.6f..1.8f
private val PITCH_RANGE = 0.6f..1.6f
private const val RATE_STEPS = 11
private const val PITCH_STEPS = 9

@Composable
internal fun ConversationSection(state: SettingsUiState, vm: SettingsViewModel) {
    SectionHeader(stringResource(R.string.settings_voice))
    val minSec = SettingsRepository.MIN_SILENCE_MS / MS_PER_S
    val maxSec = SettingsRepository.MAX_SILENCE_MS / MS_PER_S
    SliderRow(
        stringResource(R.string.voice_silence),
        stringResource(R.string.seconds_short, state.silenceSec.roundToInt()),
        state.silenceSec,
        minSec..maxSec,
        (maxSec - minSec).toInt() - 1,
        onChange = vm::setSilence,
        onDone = vm::commitSilence
    )
    SwitchRow(
        stringResource(R.string.voice_smart_end),
        stringResource(R.string.voice_smart_end_detail),
        state.smartEndpoint,
        vm::setSmartEndpoint
    )
    SwitchRow(stringResource(R.string.voice_speak), null, state.speakAnswers, vm::setSpeakAnswers)
    SwitchRow(
        stringResource(R.string.voice_keep_listening),
        stringResource(R.string.voice_keep_listening_detail),
        state.keepListening,
        vm::setKeepListening
    )
    SwitchRow(stringResource(R.string.voice_card), stringResource(R.string.voice_card_detail), state.voiceCard, vm::setVoiceCard)
    SwitchRow(stringResource(R.string.voice_web), stringResource(R.string.voice_web_detail), state.webSearch, vm::setWebSearch)
    SwitchRow(stringResource(R.string.voice_barge_in), stringResource(R.string.voice_barge_in_detail), state.bargeIn, vm::setBargeIn)
}

@Composable
internal fun LanguageSection(state: SettingsUiState, vm: SettingsViewModel) {
    var pickLanguage by rememberSaveable { mutableStateOf(false) }
    var pickVoice by rememberSaveable { mutableStateOf(false) }
    SectionHeader(stringResource(R.string.settings_language))
    ListItem(
        content = { Text(stringResource(R.string.language)) },
        supportingContent = { Text(languageLabel(state.language)) },
        modifier = Modifier.clickable { pickLanguage = true }
    )
    ListItem(
        content = { Text(stringResource(R.string.voice)) },
        supportingContent = {
            Text(
                if (state.voices.isEmpty()) {
                    stringResource(R.string.voice_default_install_more)
                } else {
                    voiceLabel(state.voices.firstOrNull { it.name == state.voice } ?: VoiceOption(null))
                }
            )
        },
        modifier = Modifier.clickable { if (state.voices.isNotEmpty()) pickVoice = true }
    )
    SliderRow(
        stringResource(R.string.voice_rate),
        stringResource(R.string.times, state.rate),
        state.rate,
        VOICE_SCALE_RANGE,
        RATE_STEPS,
        onChange = vm::setRate,
        onDone = vm::commitRate
    )
    SliderRow(
        stringResource(R.string.voice_pitch),
        stringResource(R.string.decimal, state.pitch),
        state.pitch,
        PITCH_RANGE,
        PITCH_STEPS,
        onChange = vm::setPitch,
        onDone = vm::commitPitch
    )
    if (pickLanguage) {
        LanguageDialog(state.language, onPick = {
            vm.setLanguage(it)
            pickLanguage = false
        }, onDismiss = { pickLanguage = false })
    }
    if (pickVoice) VoiceDialog(state, vm, onDismiss = { pickVoice = false })
}

@Composable
private fun languageLabel(tag: String): String =
    if (tag == Languages.AUTO) stringResource(R.string.language_auto) else Languages.ALL.firstOrNull { it.tag == tag }?.label ?: tag

@Composable
private fun voiceLabel(v: VoiceOption): String {
    if (v.name == null) return stringResource(R.string.voice_default)
    val kind = stringResource(
        when (v.gender) {
            Gender.FEMALE -> R.string.voice_female
            Gender.MALE -> R.string.voice_male
            Gender.UNKNOWN -> R.string.voice_generic
        },
        v.number
    )
    return stringResource(if (v.online) R.string.voice_online else R.string.voice_offline, kind)
}

@Composable
private fun LanguageDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Languages.ALL.forEach { l -> RadioRow(languageLabel(l.tag), current == l.tag, onClick = { onPick(l.tag) }) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
    )
}

@Composable
private fun VoiceDialog(state: SettingsUiState, vm: SettingsViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.voice)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (listOf(VoiceOption(null)) + state.voices).forEach { v ->
                    RadioRow(voiceLabel(v), state.voice == v.name, onClick = { vm.selectVoice(v.name) }) {
                        IconButton(onClick = { vm.previewVoice(v.name) }) {
                            Icon(Icons.Outlined.PlayArrow, stringResource(R.string.cd_preview))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } }
    )
}

private const val MS_PER_S = 1000f
