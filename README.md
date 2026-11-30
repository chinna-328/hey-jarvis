# Jarvis

An Android voice assistant that can see your screen. Say the wake word (or tap the floating
button) over any app, ask a question, and Jarvis reads what's on screen, answers out loud and
can carry out simple phone actions.

- **Sees your screen:** text and a screenshot of the current app become the context.
- **Talks as it thinks:** replies stream in and are spoken sentence by sentence; talk over it to interrupt.
- **Does things for you:** common commands run instantly and offline ("open YouTube and search
  cricket", "call Mom", "alarm 7 am", "volume up", also in Hindi and Telugu). Calls and texts go
  out after a 3-second chance to say "cancel".
- **Messages and calls:** reads your messages and replies through each app's Reply button;
  Busy, Driving, Meeting and Sleep modes auto-reply to calls and messages ("call twice if
  urgent"); announces callers; answer or hang up by voice.
- **Routines and a screen agent:** "good morning" runs several steps at once, and multi-step
  tasks inside other apps are done by tapping and typing, with a "yes" before anything final.
- **Remembers you:** facts you ask it to keep, stored only on the phone.
- **Your language:** English and nine Indian languages, with a choice of voices.
- **Photos:** take or pick a photo and ask about it.
- **Your choice of AI:** Claude, Gemini or ChatGPT with your own API key.

## Download

**[Download Jarvis for Android (ScreenTalk.apk)](https://github.com/chinna-328/hey-jarvis/releases/download/v1.6.0/ScreenTalk.apk)**
· [all releases](https://github.com/chinna-328/hey-jarvis/releases)

Open the link on an Android phone (Android 11 or newer), allow installs from your browser when
asked, and tap **Install**. No API key is needed to start; see [API keys](#api-keys).

## Quick start with Docker

```bash
git clone https://github.com/chinna-328/hey-jarvis.git && cd hey-jarvis
cp .env.example .env        # optional: change the port or CPU types
docker compose up --build
```

`docker compose up` builds the Android app inside Docker (JDK 21 + Android SDK, nothing to
install on your computer) and starts a small web page that serves it:

- On this computer, open **http://localhost:8080**.
- On an Android phone on the same Wi-Fi, open **http://&lt;this-computer's-IP&gt;:8080**, tap
  **Download** and install. Works the same from Linux, macOS or Windows.

The first build downloads the Android SDK and libraries and takes about 10–15 minutes; later
builds are cached. Stop it with `docker compose down`. A ready-made APK is also attached to the
repository's [Releases](https://github.com/chinna-328/hey-jarvis/releases) page.

## Environment variables

All optional; set them in `.env` (copy [`.env.example`](.env.example)). None of them are secrets.

| Variable | Default | What it does |
|---|---|---|
| `WEB_PORT` | `8080` | Port of the download page (`http://localhost:WEB_PORT`). |
| `ABIS` | `arm64-v8a` | CPU types to build for. `arm64-v8a` covers real phones; use `arm64-v8a,x86_64` to also run on an emulator. |

Release signing (not needed for Docker or debug builds) uses an optional, git-ignored
`keystore.properties`; see [Build and run](#build-and-run).

## API keys

Jarvis starts and works **without any key**: offline commands (calls, messages, apps, alarms,
timers, torch, volume, modes, maths, units, dates) run on the phone. For questions, the screen
and photos, add a key for one AI provider:

| Provider | Get a key | Where it goes |
|---|---|---|
| Google Gemini | https://aistudio.google.com/apikey | In the app: **Settings → AI provider → API key** |
| Anthropic Claude | https://console.anthropic.com/settings/keys | Same |
| OpenAI ChatGPT | https://platform.openai.com/api-keys | Same |

Keys are typed into the app, stored encrypted on the phone (Android Keystore), and sent only to
the provider you picked. They are **never** put in environment variables, Docker files or this
repository. Debug builds (including the Docker build) also accept the key `test-fake-stream`,
which streams a canned reply without calling any AI service, for demos.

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
4. Optional, **Settings → Automation**: allow calls and SMS, notification access (read and reply
   to messages), the caller ID role (auto-reply to calls), and pick your car's Bluetooth or turn on
   calendar meetings for automatic modes.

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
- [Pitch deck (PDF)](Jarvis-Pitch-Deck.pdf)

## Privacy

The screen is read only when you call Jarvis. Its text and a screenshot are sent with your
question to the AI provider you chose, except in private apps (banking, UPI, password managers
and any you add), which are never read; OTPs, card numbers, Aadhaar, PAN and UPI IDs are masked
first. Wake-word audio and offline commands are processed on the phone. Chats, photos, memory,
routines and the activity log are stored only on the phone, encrypted with AES-256 (Android
Keystore), excluded from backups, and can be auto-deleted. An optional fingerprint lock protects
the app. Calls and texts are announced with a chance to cancel (or can stop at the dialer), the
screen agent asks before any final button, and everything Jarvis sends is listed under
Settings → Automation.

Google Play note: sending SMS, screening calls and answering calls are restricted permissions on
Play. A Play build would turn off direct SMS and rely on notification replies.
