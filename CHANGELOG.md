# Changelog

All notable changes to this project. Format: [Keep a Changelog](https://keepachangelog.com/);
versions follow [Semantic Versioning](https://semver.org/).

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
