# Contributing

## Setup

JDK 21 and the Android SDK (compileSdk 37). Open the project in Android Studio or use the Gradle
wrapper. Never commit API keys, keystores or `keystore.properties` (they are git-ignored).

## Before you push

```bash
./gradlew ktlintFormat
./gradlew ktlintCheck detekt lintDebug testDebugUnitTest
```

CI runs the same checks plus `assembleDebug`; a pull request must be green.

## Code style

- Kotlin [coding conventions](https://kotlinlang.org/docs/coding-conventions.html), enforced by
  ktlint (Android Studio style, see `.editorconfig`) and detekt (`config/detekt/detekt.yml`).
- Follow the layering in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): UI → ViewModel →
  controller/repository. Composables don't touch repositories directly; non-UI classes don't use
  `Context.getString`, they take a `StringResolver`.
- All user-facing text goes in `res/values/strings.xml` (use plurals for counts).
- Keep classes small and focused; prefer an interface at Android boundaries so logic can be
  unit-tested.
- Name magic numbers as constants; catch specific exceptions; log through `AppLog` and never log
  API keys, screen contents or what the user said.
- Check API levels: minSdk is 30, and lint fails on calls to newer APIs without a version check.
- Don't rename the system-bound classes listed in the architecture doc.

## Tests

- New logic gets a JVM unit test in `app/src/test` (use the fakes in `testing/Fakes.kt`).
- Code that needs real Android behaviour (intents, audio models) goes in `app/src/androidTest`
  and runs on an emulator: `./gradlew connectedDebugAndroidTest -Pabis=arm64-v8a,x86_64`.

## Commits

- Small, focused commits with an imperative subject and a type prefix:
  `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `build:`, `ci:`.
- Explain *why* in the body when it isn't obvious.
- Update `CHANGELOG.md` for user-visible changes.
