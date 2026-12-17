# Contributing to Printbuddy Mobile

Thanks for wanting to help! Printbuddy Mobile is an unofficial, community-maintained companion app built in native Kotlin and Jetpack Compose for self-hosted [Printbuddy](https://github.com/vmhomelab/Printbuddy) servers. It is maintained independently and is not affiliated with or endorsed by `vmhomelab/Printbuddy`.

## Before opening a pull request

1. Open an issue (or comment on an existing one) describing the change before writing code.
2. Keep pull requests focused and follow the repository conventions in [AGENTS.md](AGENTS.md).
3. Two deliberate constraints to keep in mind:
   - The app supports **one server** at a time.
   - Changes to **security or compatibility** (TLS/certificate trust, permissions, credential storage, `applicationId`, widget FQCNs, or `FlutterSharedPreferences` upgrade migration) require explicit agreement first.

## Local setup

Requires **JDK 17 or 21** and the **Android SDK** with `platforms;android-37.1` installed. No Flutter SDK is needed.

```sh
git clone https://github.com/YOUR_USERNAME/printbuddy-mobile.git
cd printbuddy-mobile
git config core.hooksPath .githooks   # or: just hooks
```

Run tests, lint, debug builds, and APK/screenshot checks (matching [.github/workflows/ci.yml](.github/workflows/ci.yml)):

```sh
cd android
./gradlew :mobile:testDebugUnitTest :mobile:lintVitalRelease :mobile:assembleDebug \
          :wear:testDebugUnitTest :wear:lintVitalRelease :wear:assembleDebug
cd ..
python3 tool/check_wear_apk.py \
  build/wear/outputs/apk/debug/wear-debug.apk \
  --mobile build/mobile/outputs/apk/debug/mobile-debug.apk \
  --screenshots docs/store-assets/screenshots
```

## Commit messages

Use a single-line [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/) message (e.g. `feat(mobile): add camera zoom`, `fix(wear): handle empty queue`) with no body, no trailing period, and no attribution trailers.
