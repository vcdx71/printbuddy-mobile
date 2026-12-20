# Printbuddy Mobile — instructions for coding agents

Unofficial, native **Kotlin** and **Jetpack Compose Material 3** Android phone (`:mobile`) and Wear OS (`:wear`) companion app for self-hosted [Printbuddy](https://github.com/vmhomelab/Printbuddy) servers (independently maintained; not affiliated with `vmhomelab/Printbuddy`). Connects directly over `/api/v1` and WebSockets — no cloud relay, telemetry, or Flutter runtime.

## Remotes & git hygiene

- **`origin`** (`git@github.com-personal:vcdx71/printbuddy-mobile.git`): this repository. Push here only.
- **`upstream`** (`https://github.com/DoYouHost/bambuddy-mobile.git`): historical fork base. **Never push to `upstream`.**
- **Commit messages** (`.githooks/commit-msg`, install once with `just hooks`): strictly **one line** following Conventional Commits (`build chore ci docs feat fix perf refactor revert style test`), no body, no trailing period, and no attribution trailers (`Co-Authored-By:`, `Signed-off-by:`, `Generated with`).
- **Never commit** `android/local.properties`, `android/key.properties`, `*.jks`, `*.keystore`, or Play service account JSON keys.

## Repository layout

- `android/mobile/` — phone app (`:mobile`, `tech.printbuddy.mobile`, `minSdk 24`, `targetSdk 36`, `compileSdk 37.1`). Debug-only Compose screenshot previews live under `android/mobile/src/debug/`.
- `android/wear/` — Wear OS app (`:wear`, `tech.printbuddy.mobile`, `minSdk 30`, `targetSdk 36`, `compileSdk 37.1`). Debug-only previews live under `android/wear/src/debug/`.
- `android/gradle.properties` — single version source of truth (`VERSION_NAME` / `VERSION_CODE`), overridable via `-PversionName=... -PversionCode=...`. `:wear` automatically adds `+1_000_000_000` to `VERSION_CODE`.
- `android/gradle/wrapper/`, `android/gradlew`, `android/gradlew.bat` — checked-in Gradle wrapper (`9.5.0`).
- `tool/` — `calver.py` (CalVer `YYYY.M.N` & `versionCode` math), `check_wear_apk.py` (APK & Play screenshot verification), `play_upload.py` / `play.toml` (Google Play Developer API uploader), `fetch_print_error_catalog.py` (updates `print_errors_{en,pl}.json` in both modules).
- `docs/` — `docs/releases/` (GitHub release notes and `<= 500`-byte `-play.txt` files), `docs/screenshots/` (README), `docs/store-assets/` (Play icon, feature graphic, screenshots).

## Toolchain & verification

Requires JDK 17 or 21 and Android SDK `platforms;android-37.1`. Build outputs go to repo-root `build/mobile/outputs/` and `build/wear/outputs/`. Release signing reads `~/.config/printbuddy/key.properties` if present, otherwise `android/key.properties`, falling back to debug signing when absent.

```sh
cd android
./gradlew :mobile:testDebugUnitTest :mobile:lintVitalRelease :mobile:assembleDebug \
          :wear:testDebugUnitTest :wear:lintVitalRelease :wear:assembleDebug
```

Check APK invariants and Play Store screenshots:

```sh
python3 tool/check_wear_apk.py \
  build/wear/outputs/apk/debug/wear-debug.apk \
  --mobile build/mobile/outputs/apk/debug/mobile-debug.apk \
  --screenshots docs/store-assets/screenshots
```

Release builds (`:mobile:assembleRelease :mobile:bundleRelease :wear:assembleRelease :wear:bundleRelease`) are triggered automatically by pushing an annotated `vYYYY.M.N` tag matching `VERSION_NAME` / `VERSION_CODE` in `android/gradle.properties` (`.github/workflows/release.yml`), or manually via `workflow_dispatch`.

## Decisions & guardrails

- **Single server:** The app connects to one Printbuddy server at a time.
- **Upgrade compatibility:** Keep `applicationId` (`tech.printbuddy.mobile`), widget provider FQCNs (`PrintbuddyWidgetProvider`, `PrintbuddyMultiWidgetProvider`), the `printbuddy_phone_app` Wear capability keep rule (`android/mobile/src/main/res/raw/keep.xml`), and the one-time `FlutterSharedPreferences` migration in `PhoneStore.kt` and `WearStore.kt`.
- **Security (stop and ask first):** Never weaken TLS verification, loosen OIDC/Edge origin or HTTPS-downgrade checks, store secrets outside `AndroidKeyStore` AES-256-GCM, log tokens/credentials, disable R8 shrinking, add disallowed permissions (`WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `VIBRATE`, `CAMERA`, `CHANGE_WIFI_MULTICAST_STATE`), or add third-party telemetry/phone-home services. (`usesCleartextTraffic="true"` is intentional for plain-HTTP LAN servers; `NFC` is phone-only with `android.hardware.nfc` `required="false"` for OpenPrintTag spool scanning; QR pairing uses Google Play Services Code Scanner without requesting `CAMERA`.)
- **Bed-jog safety:** Keep Z bed jog fail-closed against a fresh `GET /openapi.json` check.
- **Main-thread OkHttp retirement:** Never evict/close OkHttp connection pools synchronously on `Dispatchers.Main` (triggers `NetworkOnMainThreadException` on `SSLSocket.close()`).
