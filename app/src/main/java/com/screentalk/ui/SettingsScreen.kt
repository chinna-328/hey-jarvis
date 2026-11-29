package com.screentalk.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.screentalk.Provider
import com.screentalk.SettingsStore
import com.screentalk.WakeWord
import com.screentalk.accessibilityOn
import com.screentalk.data.ChatStore
import com.screentalk.data.MemoryStore
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import com.screentalk.isAssistant
import com.screentalk.llm.ScreenSnapshot
import com.screentalk.llm.errorDetail
import com.screentalk.llm.friendlyError
import com.screentalk.micGranted
import com.screentalk.openFirst
import com.screentalk.wake.VoskModel
import com.screentalk.wake.WakeWordService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    tick: Int,
    onBack: () -> Unit,
    requestMic: () -> Unit,
    requestNotifications: () -> Unit,
    requestWakePermissions: () -> Unit,
    requestContacts: () -> Unit,
    voicesFor: (String) -> List<android.speech.tts.Voice>,
    previewVoice: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val store = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()

    var provider by remember { mutableStateOf(store.provider) }
    var key by remember(provider) { mutableStateOf(store.key(provider)) }
    var model by remember(provider) { mutableStateOf(store.model(provider)) }
    var showKey by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }

    var wakeOn by remember { mutableStateOf(store.wakeEnabled) }
    var wakeWord by remember { mutableStateOf(store.wakeWord) }
    var phrase by remember { mutableStateOf(store.customPhrase) }
    var sensitivity by remember { mutableFloatStateOf(1.1f - store.wakeThreshold) }
    var voskReady by remember { mutableStateOf(VoskModel.isReady(ctx)) }
    var download by remember { mutableStateOf<Float?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }

    var speak by remember { mutableStateOf(store.speakAnswers) }
    var keepListening by remember { mutableStateOf(store.keepListening) }
    var showIndicator by remember { mutableStateOf(store.showVoiceHud) }
    var web by remember { mutableStateOf(store.webSearch) }
    var silenceSec by remember { mutableFloatStateOf(store.silenceMs / 1000f) }
    var confirmClear by remember { mutableStateOf(false) }
    var bargeIn by remember { mutableStateOf(store.bargeIn) }
    var language by remember { mutableStateOf(store.language) }
    var voiceName by remember { mutableStateOf(store.ttsVoice) }
    var rate by remember { mutableFloatStateOf(store.speechRate) }
    var pitch by remember { mutableFloatStateOf(store.speechPitch) }
    var pickLanguage by remember { mutableStateOf(false) }
    var pickVoice by remember { mutableStateOf(false) }
    var memoryOn by remember { mutableStateOf(store.memoryEnabled) }
    val memory by MemoryStore.facts.collectAsState()
    val contacts = remember(tick) {
        ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    LaunchedEffect(Unit) { MemoryStore.init(ctx) }

    val mic = remember(tick) { ctx.micGranted() }
    val a11y = remember(tick) { ctx.accessibilityOn() }
    val assistant = remember(tick) { ctx.isAssistant() }
    val notifs = remember(tick) {
        ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    var wakeRunning by remember { mutableStateOf(WakeWordService.isRunning) }
    LaunchedEffect(tick, wakeOn, wakeWord) { repeat(10) { wakeRunning = WakeWordService.isRunning; delay(300) } }

    fun restartWake() {
        if (store.wakeEnabled && WakeWordService.isRunning) { WakeWordService.stop(ctx); WakeWordService.start(ctx) }
    }
    // Apply a typed custom phrase a moment after typing stops.
    LaunchedEffect(phrase) {
        delay(1200)
        if (SettingsStore.normalizePhrase(phrase) != store.customPhrase) {
            store.customPhrase = phrase
            if (wakeWord == WakeWord.CUSTOM) restartWake()
        }
    }
    val unknown = remember(phrase, voskReady) { if (voskReady) VoskModel.unknownWords(ctx, SettingsStore.normalizePhrase(phrase)) else emptyList() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp)) {
            // ---- AI provider
            item {
                Section("AI provider", divider = false)
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        Provider.entries.forEachIndexed { i, p ->
                            SegmentedButton(
                                selected = provider == p,
                                onClick = { provider = p; store.provider = p; test = null },
                                shape = SegmentedButtonDefaults.itemShape(i, Provider.entries.size),
                                label = { Text(p.label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it; store.setKey(provider, it); test = null },
                        label = { Text("${provider.label} API key") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showKey) "Hide key" else "Show key")
                            }
                        },
                        supportingText = { Text("${provider.keyHint}: ${provider.keyUrl}") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it; store.setModel(provider, it) },
                        label = { Text("Model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(enabled = !testing, onClick = {
                            testing = true
                            test = true to "Testing…"
                            scope.launch {
                                val k = store.activeKey()
                                val info = "Key ${SettingsStore.fingerprint(k)} · model ${store.activeModel()}"
                                val hint = keyShapeHint(provider, k)
                                test = try {
                                    val llm = store.newProvider()
                                    if (llm == null) false to "Enter an API key first."
                                    else true to llm.answer(ScreenSnapshot.NONE, emptyList(), "Reply with just: Connected.").text
                                } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                                    false to "${friendlyError(e)}\n${errorDetail(e)}\n$info" + (hint?.let { "\n$it" } ?: "")
                                }
                                testing = false
                            }
                        }) { Text(if (testing) "Testing…" else "Test connection") }
                    }
                    test?.let { (ok, msg) ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall.copy(fontFamily = if (ok) FontFamily.Default else FontFamily.Monospace),
                                modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }

            // ---- Wake word
            item {
                Section("Wake word")
                SwitchRow("Listen for a wake word", "Say it any time to talk to Jarvis hands-free. Works offline.", wakeOn) { on ->
                    wakeOn = on; store.wakeEnabled = on
                    if (on) requestWakePermissions() else WakeWordService.stop(ctx)
                }
                if (wakeOn) {
                    Text(
                        if (wakeRunning) "Listening for “${store.wakeLabel}”" else "Not listening yet",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                Column(Modifier.padding(top = 8.dp)) {
                    WakeWord.entries.forEach { w ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = wakeWord == w, onClick = {
                                wakeWord = w; store.wakeWord = w; restartWake()
                            }).padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = wakeWord == w, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(if (w == WakeWord.CUSTOM) "Custom name…" else w.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (wakeWord == WakeWord.CUSTOM) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = phrase, onValueChange = { phrase = it },
                            label = { Text("Your wake word") }, placeholder = { Text("e.g. hey friday") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            isError = unknown.isNotEmpty(),
                            supportingText = {
                                Text(
                                    if (unknown.isNotEmpty()) "Not in the offline dictionary: ${unknown.joinToString()}. Try other words."
                                    else "Two or three English words work best, like “hey friday” or “ok computer”."
                                )
                            },
                        )
                        when {
                            voskReady -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Speech model ready", style = MaterialTheme.typography.bodyMedium)
                            }
                            download != null -> Column {
                                Text("Downloading speech model… ${((download ?: 0f) * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(progress = { download ?: 0f }, modifier = Modifier.fillMaxWidth())
                            }
                            else -> Column {
                                Text("Custom names need a one-time offline speech model (about 40 MB).",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                downloadError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                Spacer(Modifier.height(6.dp))
                                OutlinedButton(onClick = {
                                    downloadError = null
                                    download = 0f
                                    scope.launch {
                                        try {
                                            VoskModel.download(ctx) { p -> scope.launch { download = p } }
                                            voskReady = true
                                            restartWake()
                                        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                                            downloadError = "Download failed: ${e.message}"
                                        }
                                        download = null
                                    }
                                }) { Text("Download (40 MB)") }
                            }
                        }
                    }
                } else {
                    SliderRow("Sensitivity", "${(sensitivity * 100).toInt()}%", sensitivity, 0.3f..0.8f, 0,
                        onChange = { sensitivity = it }) { store.wakeThreshold = 1.1f - sensitivity; restartWake() }
                    Text("Higher hears you more easily but may wake up by mistake.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp))
                }
            }

            // ---- Voice
            item {
                Section("Voice")
                SliderRow("Send after silence", "${silenceSec.toInt()} s", silenceSec, 2f..10f, 7,
                    onChange = { silenceSec = it }) { store.silenceMs = (silenceSec * 1000).toLong() }
                SwitchRow("Speak answers", null, speak) { speak = it; store.speakAnswers = it }
                SwitchRow("Keep listening after answers", "Ask follow-ups without the wake word.", keepListening) {
                    keepListening = it; store.keepListening = it
                }
                SwitchRow("Show voice card", "A small card with what you said while talking by voice.", showIndicator) {
                    showIndicator = it; store.showVoiceHud = it
                }
                SwitchRow("Live web search", "For weather, news, prices and scores.", web) { web = it; store.webSearch = it }
                SwitchRow("Interrupt by talking", "Start speaking while Jarvis talks and it stops to listen. Best with headphones.", bargeIn) {
                    bargeIn = it; store.bargeIn = it
                }
            }

            // ---- Language & voice
            item {
                Section("Language & voice")
                val langLabel = SettingsStore.LANGUAGES.firstOrNull { it.tag == language }?.label ?: language
                ListItem(
                    headlineContent = { Text("Language") },
                    supportingContent = { Text(langLabel) },
                    modifier = Modifier.clickable { pickLanguage = true },
                )
                val voices = remember(language, tick) { voicesFor(store.localeTag()) }
                val voiceLabel = voices.indexOfFirst { it.name == voiceName }.let { i ->
                    if (i < 0) "Default voice" else voiceTitle(voices[i], i)
                }
                ListItem(
                    headlineContent = { Text("Voice") },
                    supportingContent = { Text(if (voices.isEmpty()) "Default voice (install more voices in Android TTS settings)" else voiceLabel) },
                    modifier = Modifier.clickable { if (voices.isNotEmpty()) pickVoice = true },
                )
                SliderRow("Speaking speed", "%.1f×".format(rate), rate, 0.6f..1.8f, 11,
                    onChange = { rate = it }) { store.speechRate = rate; previewVoice(sampleText(language)) }
                SliderRow("Pitch", "%.1f".format(pitch), pitch, 0.6f..1.6f, 9,
                    onChange = { pitch = it }) { store.speechPitch = pitch; previewVoice(sampleText(language)) }
            }

            // ---- Memory
            item {
                Section("Memory")
                SwitchRow("Remember things about me", "Say “remember that…”. Jarvis uses these facts in every chat.", memoryOn) {
                    memoryOn = it; store.memoryEnabled = it
                }
                if (memory.isEmpty()) {
                    Text("Nothing remembered yet.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                } else {
                    memory.forEach { fact ->
                        ListItem(
                            headlineContent = { Text(fact) },
                            trailingContent = {
                                IconButton(onClick = { MemoryStore.remove(fact) }) { Icon(Icons.Outlined.Close, "Forget this") }
                            },
                        )
                    }
                    TextButton(onClick = { MemoryStore.clear() }, modifier = Modifier.padding(start = 8.dp)) { Text("Clear memory") }
                }
            }

            // ---- Permissions
            item {
                Section("Permissions")
                PermissionRow("Microphone", mic, "Needed to hear you", "Allow", requestMic)
                PermissionRow("Screen access", a11y, "Lets Jarvis see the screen and show its button over apps", "Open") {
                    ctx.openFirst(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                if (!a11y) {
                    Text(
                        "In Accessibility, open Installed apps → Jarvis → turn it on. If it's greyed out, open App info → ⋮ → Allow restricted settings.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    TextButton(onClick = {
                        ctx.openFirst(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    }, modifier = Modifier.padding(start = 8.dp)) { Text("App info") }
                }
                PermissionRow("Contacts", contacts, "So Jarvis can call or message people by name", "Allow", requestContacts)
                PermissionRow("Notifications", notifs, "Shows that the wake word is listening", "Allow", requestNotifications)
                PermissionRow("Default assistant (optional)", assistant, "Long-press home to open Jarvis", "Open") {
                    ctx.openFirst(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                }
            }

            // ---- Data
            item {
                Section("Data & privacy")
                ListItem(
                    headlineContent = { Text("Clear chat history") },
                    supportingContent = { Text("Delete all saved chats from this phone") },
                    modifier = Modifier.clickable { confirmClear = true },
                )
                Text(
                    "The screen is read only when you call Jarvis; its text and a screenshot go with your question to ${provider.label}. " +
                        "Chats are saved only on this phone, without screen contents. API keys are encrypted.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (pickLanguage) {
        AlertDialog(
            onDismissRequest = { pickLanguage = false },
            title = { Text("Language") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingsStore.LANGUAGES.forEach { l ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = language == l.tag, onClick = {
                                language = l.tag; store.language = l.tag; voiceName = null; pickLanguage = false
                            }).padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = language == l.tag, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(l.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickLanguage = false }) { Text("Close") } },
        )
    }

    if (pickVoice) {
        val voices = voicesFor(store.localeTag())
        AlertDialog(
            onDismissRequest = { pickVoice = false },
            title = { Text("Voice") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    (listOf<android.speech.tts.Voice?>(null) + voices).forEachIndexed { i, v ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = voiceName == v?.name, onClick = {
                                voiceName = v?.name; store.ttsVoice = v?.name; previewVoice(sampleText(language))
                            }).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = voiceName == v?.name, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(if (v == null) "Default voice" else voiceTitle(v, i - 1), modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                val prev = store.ttsVoice
                                store.ttsVoice = v?.name; previewVoice(sampleText(language)); store.ttsVoice = prev
                            }) { Icon(Icons.Outlined.PlayArrow, "Preview") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickVoice = false }) { Text("Done") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear chat history?") },
            text = { Text("All saved chats will be deleted. This can't be undone.") },
            confirmButton = { TextButton(onClick = { ChatStore.deleteAll(); confirmClear = false }) { Text("Delete all") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

private fun voiceTitle(v: android.speech.tts.Voice, i: Int): String {
    val gender = when {
        v.name.contains("female", true) -> "Female "
        v.name.contains("male", true) -> "Male "
        else -> "Voice "
    }
    return gender + (i + 1) + if (v.isNetworkConnectionRequired) " · online" else " · offline"
}

private fun sampleText(tag: String) = when (tag.substringBefore('-')) {
    "hi" -> "नमस्ते, मैं जार्विस हूँ।"
    "te" -> "నమస్తే, నేను జార్విస్."
    "ta" -> "வணக்கம், நான் ஜார்விஸ்."
    "kn" -> "ನಮಸ್ಕಾರ, ನಾನು ಜಾರ್ವಿಸ್."
    "ml" -> "നമസ്കാരം, ഞാൻ ജാർവിസ്."
    "mr" -> "नमस्कार, मी जार्विस आहे."
    "bn" -> "নমস্কার, আমি জার্ভিস।"
    "gu" -> "નમસ્તે, હું જાર્વિસ છું."
    else -> "Hi, I'm Jarvis. How can I help?"
}

private fun keyShapeHint(p: Provider, key: String): String? = when {
    key.isEmpty() -> null
    p == Provider.CLAUDE && !key.startsWith("sk-ant-") -> "This doesn't look like a Claude key (they start with sk-ant-)."
    p == Provider.OPENAI && key.startsWith("sk-ant-") -> "This is a Claude key. ChatGPT keys come from platform.openai.com/api-keys."
    p == Provider.OPENAI && !key.startsWith("sk-") -> "This doesn't look like an OpenAI key (they start with sk-)."
    p == Provider.GEMINI && key.startsWith("sk-") -> "This looks like a Claude/OpenAI key, not a Gemini key."
    else -> null
}

@Composable
private fun Section(title: String, divider: Boolean = true) {
    Column {
        if (divider) HorizontalDivider(Modifier.padding(top = 16.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
private fun SliderRow(
    title: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, steps: Int,
    onChange: (Float) -> Unit, onDone: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = current, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range, steps = steps)
    }
}

@Composable
private fun PermissionRow(title: String, ok: Boolean, detail: String, action: String, onAction: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(if (ok) "Allowed" else detail) },
        trailingContent = {
            if (ok) Icon(Icons.Outlined.CheckCircle, "Allowed", tint = MaterialTheme.colorScheme.primary)
            else OutlinedButton(onClick = onAction) { Text(action) }
        },
    )
}
