# Jarvis

An Android voice assistant that can see your screen. Say the wake word (or tap the floating
button) over any app, ask a question, and Jarvis reads what's on screen, answers out loud and
can carry out simple phone actions.

- **Sees your screen:** text and a screenshot of the current app become the context.
- **Talks as it thinks:** replies stream in and are spoken sentence by sentence; talk over it to interrupt.
- **Does things:** alarms, timers, reminders, open apps, calls and messages (always stopping for
  your tap), maps, music, flashlight, settings pages.
- **Remembers you:** facts you ask it to keep, stored only on the phone.
- **Your language:** English and nine Indian languages, with a choice of voices.
- **Photos:** take or pick a photo and ask about it.
- **Your choice of AI:** Claude, Gemini or ChatGPT with your own API key.

## Requirements

| | |
|---|---|
| Android | 11 (API 30) or newer |
| JDK | 21 |
| Android SDK | compileSdk 37 |
| Build | Gradle wrapper (AGP 9.5, Kotlin 2.4) |

## Build and run

```bash
./gradlew assembleDebug                         # arm64 phone build
./gradlew assembleDebug -Pabis=arm64-v8a,x86_64 # also runs on the x86_64 emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release builds are minified with R8. To sign with your own key, create `keystore.properties`
in the project root (it is git-ignored):

```properties
storeFile=/path/to/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Without it, release builds fall back to the debug key (fine for personal installs only).

### First run on a phone

1. Open Jarvis → **Settings**, pick an AI provider and paste its API key, then **Test connection**.
2. Allow the microphone, then turn on **Screen access** (Accessibility → Installed apps → Jarvis).
   On Android 13+, sideloaded apps may first need *App info → ⋮ → Allow restricted settings*.
3. Optional: turn on the wake word, allow contacts (calls and messages by name), or make Jarvis
   the default assistant.

Debug builds accept the API key `test-fake-stream`, which streams a canned reply without
calling any AI service (useful for UI testing).

## Quality checks

```bash
./gradlew ktlintCheck detekt lintDebug testDebugUnitTest   # what CI runs
./gradlew ktlintFormat                                     # fix formatting
./gradlew connectedDebugAndroidTest -Pabis=arm64-v8a,x86_64 # instrumented tests (emulator)
```

## Documentation

- [Architecture](docs/ARCHITECTURE.md): layers, packages, data flow and design decisions
- [Contributing](CONTRIBUTING.md): code style, tests, commits and review
- [Changelog](CHANGELOG.md)

## Privacy

The screen is read only when you call Jarvis. Its text and a screenshot are sent with your
question to the AI provider you chose. Wake-word audio is processed on the phone. Chats, photos
and memory are stored only on the phone and excluded from backups. API keys are encrypted with
the Android Keystore. Calls and messages always stop at the dialer or message screen.
