# Fairylight

Android app that passes a call for the awareness team from phone to phone over
Bluetooth, even where there is no reception. Design:
`docs/superpowers/specs/2026-12-13-fairylight-poc-design.md`.

## Build

Requirements: `curl`, `unzip`, and any JDK 17+ on the `PATH` to start Gradle.
Gradle downloads JDK 21 for the build itself.

```sh
./scripts/bootstrap-android-sdk.sh   # once: Android SDK into .android-sdk/
./gradlew check                       # unit tests + lint
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
```

## Modules

- `core` – pure Kotlin: mesh store, messages, alert state machines. No Android code.
- `app` – the Android app (Jetpack Compose, Material 3).
