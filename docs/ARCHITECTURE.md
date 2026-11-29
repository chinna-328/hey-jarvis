# Architecture

Jarvis follows Android's [app architecture guide](https://developer.android.com/topic/architecture):
a **UI layer** (Compose screens + ViewModels) on top of a **data layer** (repositories), with the
conversation logic in plain, testable Kotlin and Android APIs kept behind small interfaces.

```
                 ┌──────────────────────── Entry points (Android components) ─────────────────────────┐
                 │ MainActivity      ScreenReaderService      AssistSession      WakeWordService        │
                 │ (in-app UI)       (overlays over apps)     (assistant mode)   (offline wake word)    │
                 └──────┬───────────────────┬──────────────────────┬──────────────────┬───────────────┘
                        │                   │                      │                  │
             ui/* ViewModels         overlay/OverlayWindows        │                  │ onWakeWord()
                        │                   │                      │                  │
                        └───────────► conversation/ConversationController ◄───────────┘
                                     │          │            │            │
                          voice/SpeechPort  llm/ProviderSource  actions/ActionExecutor  data/* repositories
                          (VoiceIO)         (Claude/Gemini/OpenAI) (PhoneActions)       (settings, chats, memory)
```

## Packages

| Package | Responsibility |
|---|---|
| `di` | `AppContainer`: manual dependency injection, one instance per process (created by `JarvisApplication`). |
| `core` | Cross-cutting helpers: `AppLog`, `StringResolver` (localized text outside the UI), `SystemStatus`, API-level compat. |
| `data.settings` | `SettingsRepository` (SharedPreferences; API keys encrypted via `SecretStore`/Keystore) and settings models. |
| `data.chat` | `ChatRepository`: chat history as JSON files, search, attached photos. Exposes `StateFlow<List<ChatSummary>>`. |
| `data.memory` | `MemoryRepository`: facts the user asked Jarvis to remember. |
| `llm` | `LlmProvider` and the three provider implementations, prompts, answer cleanup, error mapping. `LlmProviderFactory` picks and caches the provider for the current settings. |
| `conversation` | `ConversationController`: the listen → stream → speak → act loop. `ConversationState` is the observable UI state. No Android framework calls; fully unit-tested with fakes. |
| `voice` | `VoiceIO` implements `SpeechPort`: `SpeechInput` (recognizer sessions chained across pauses by `Endpointer`), `SpeechOutput` (TTS sentence queue), `BargeIn` (interrupt by talking). |
| `wake` | Offline wake word: `WakeWordService` (foreground service), `WakeListener` (mic loop), `WakeHolds` (pause reasons), openWakeWord (ONNX) and Vosk detectors. |
| `capture` | Reading the screen through the accessibility service: text tree, screenshot, JPEG encoding. |
| `actions` | `ActionParser` (the model's `<action>{json}</action>` tags) and `PhoneActions` (runs them with intents). |
| `overlay` | Compose in service windows (`ComposeWindow`, `OverlayOwner`) and `OverlayWindows` (bubble, voice card, chat sheet). |
| `assistant` | Default-assistant integration (`VoiceInteractionService` and session). |
| `ui.*` | Compose screens: `home`, `chat`, `settings` (each with its ViewModel), `overlay` (bubble/card/sheet), `components`, `navigation`, `photo`, `theme`. |

## Key flows

**Voice question over another app.** Wake word → `WakeWordService` → `ScreenReaderService.onWakeWord()`
hides its windows, captures the screen (`ScreenCapture`), shows the voice card and calls
`ConversationController.start(snapshot)`. The controller listens through `SpeechPort`, streams the
reply from `ProviderSource.current()`, feeds sentences to TTS as they complete (`SentenceSpeaker`),
runs any parsed actions through `ActionExecutor`, saves the chat (`ChatRepository`) and listens
again if *Keep listening* is on. The wake-word mic is released for the whole conversation
(`WakeWordService.hold`).

**In-app chat.** `ChatScreen` → `ChatViewModel` owns a `ConversationController` and a `VoiceIO`
scoped to the navigation back-stack entry, so both are released when the screen is left.

## Design decisions

- **Manual DI instead of Hilt.** The graph is small (≈8 singletons) and is also needed from
  services and an accessibility service; a plain `AppContainer` keeps builds fast and dependencies
  explicit. Swapping in Hilt later only touches `di/` and the ViewModel factories.
- **Ports for Android APIs.** `SpeechPort`, `ProviderSource`, `ActionExecutor`, `StringResolver`,
  `MainThread`, `ImageDecoder` and `SecretStore` let the conversation logic and repositories run in
  JVM unit tests.
- **Compose snapshot state for the conversation** (`ConversationState`) rather than `StateFlow`:
  the same state object drives three different window hosts (overlay sheet, voice card, in-app
  screen) and is mutated only on the main thread.
- **System-bound class names are frozen.** Android stores these by fully qualified name;
  renaming them would silently turn off the user's accessibility service, default-assistant role or
  pending notifications on update:
  `com.screentalk.MainActivity`, `com.screentalk.ScreenReaderService`,
  `com.screentalk.assistant.AssistService`, `.AssistSessionService`, `.ProxyRecognitionService`,
  `com.screentalk.wake.WakeWordService`, `com.screentalk.actions.ReminderReceiver`.
  Preference keys in `SettingsRepository` are likewise kept for existing installs.
- **User-facing text lives in `res/values/strings.xml`.** Non-UI classes get text through
  `StringResolver`. Lint treats hard-coded text as an error.
- **Safety:** calls and messages only open the dialer / messaging app pre-filled; the user taps
  Send. The screen is read only on an explicit user action. HTTPS only (network security config);
  no backups of app data.

## Testing

| Where | What |
|---|---|
| `app/src/test` (JVM) | `ConversationController` with fakes, repositories (settings, chats, memory), action parsing, end-pointing, speech detection, sentence splitting, answer cleanup, home grouping. |
| `app/src/androidTest` | Wake-word model on real audio, phone-action intents, Android-regex compatibility of text logic. Run on an emulator. |
