# Changelog

All notable changes to this project. Format: [Keep a Changelog](https://keepachangelog.com/);
versions follow [Semantic Versioning](https://semver.org/).

## [1.5.0] - 2026-11-30

### Added
- Offline commands in English, Hindi and Telugu: open apps, YouTube and Spotify, call, text,
  scheduled texts, alarms, timers, reminders, torch, navigation, media, volume, Do Not Disturb,
  back, home, lock and screenshot, time and calendar. They work without an API key.
- Direct calls and SMS with a 3-second "cancel" window (or "ask first", or the old
  open-the-dialer behaviour), and an activity log of everything sent.
- Read messages aloud and reply through each app's notification (WhatsApp, Telegram, SMS…).
- Busy, Driving, Meeting and Sleep modes: auto-reply to messages and calls, where a second call
  within 3 minutes rings through, with urgent-message alerts. Modes turn on with the car's
  Bluetooth or busy calendar events.
- Caller announcement, plus answer, reject or hang up by voice.
- Routines ("good morning", "good night", your own).
- Screen agent for multi-step tasks in other apps, with a "yes" before any final button.
- Privacy: AES-256 encryption of all stored data, fingerprint app lock, private apps never read,
  OTPs, cards, Aadhaar, PAN and UPI IDs masked before the AI, and auto-delete.
- Wake word: live score meter and "Tune for my voice".

### Fixed
- The wake word often needed saying twice: audio was dropped while the detector was busy. A
  capture thread with a 3-second buffer, quiet-input gain and a smoothed trigger fix it.
- SMS with non-ASCII text (Hindi, Telugu, curly quotes) failed on some phones.

## [1.4.0] - 2026-11-29

### Changed
- Restructured the codebase into UI, conversation and data layers with ViewModels, repositories,
  Navigation Compose and a dependency container (see `docs/ARCHITECTURE.md`).
- All user-facing text moved to string resources, ready for translation; times follow the
  phone's 12/24-hour setting.
- Settings, home and chat screens use the current Material 3 components.

### Fixed
- Crashes on Android 11–12 in app launching, screen reading, speech recognition, the theme and
  overlays (APIs from Android 12/13 were used without version checks).
- The notifications row in Settings showed "not allowed" on Android 11–12, where no permission
  is needed.
- A failure to start the microphone could crash the interrupt and wake-word listeners.

### Security
- HTTPS-only network security config; app data excluded from cloud backup and device transfer.

### Added
- Static analysis (ktlint, detekt, Android Lint as errors), CI workflow, unit tests for the
  conversation logic and repositories, project documentation.

## [1.3.0] - 2026-11

### Added
- Streaming replies spoken sentence by sentence, phone actions, memory, language and voice
  settings, interrupt by voice, copy/share/search, photo questions.
