# Printbuddy Mobile

An open-source Flutter mobile and Wear OS companion app for [Printbuddy](https://github.com/vmhomelab/Printbuddy) — a self-hosted, multi-printer 3D print manager supporting Bambu Lab, Klipper (Moonraker/Mainsail/Fluidd), OctoPrint, PrusaLink, Prusa Connect, Elegoo, and Snapmaker U1 printers.

> **Requires a running Printbuddy server.** This app connects directly to your self-hosted [Printbuddy](https://github.com/vmhomelab/Printbuddy) instance over `/api/v1` and WebSockets — there is no third-party cloud service, telemetry, or phone-home relay.
>
> **Not affiliated with Bambu Lab or other printer manufacturers.** All trademarks belong to their respective owners.
>
> **Upstream attribution (AGPL-3.0):** Forked from [DoYouHost/bambuddy-mobile](https://github.com/DoYouHost/bambuddy-mobile) (`feat/printbuddy-support` + `dev`) and extended with native Printbuddy branding and Printbuddy-exclusive integrations. See [NOTICE-modifications.md](NOTICE-modifications.md) and [LICENSE](LICENSE).

## Printbuddy-native features

In addition to full multi-provider printer monitoring, controls, queue/slicing, filament inventory, projects, maintenance, archives, statistics, home-screen widgets, and Wear OS companion support, Printbuddy Mobile natively integrates Printbuddy-specific capabilities discovered automatically via `/api/v1/updates/version` and `/openapi.json`:

- **GyroidVault integration** — browse, search, filter (category, tag, format, sort), inspect files, and batch-import models from your self-hosted [GyroidVault](https://github.com/TeeCodeDev/GyroidVault) library directly from the Drawer (**GyroidVault**), File Manager toolbar, or **Model Sources → GyroidVault**, plus connection configuration in **Server settings → GyroidVault**.
- **Open Filament Database (OFDB)** — four-step Brand → Material → Filament → Color variant lookup in the new-spool form, automatic `spool_prefill` (material, subtype, color RGBA, nozzle temperatures, slicer preset, `data_origin`), `OFDB` spool badge/search matching, and server-wide toggle in **Server settings → Open Filament Database**.
- **Custom printer images** — displays uploaded custom printer photos on standard, collapsed, and dense dashboard cards (with graceful icon fallback), and supports uploading, replacing, and removing printer photos directly from **Edit Printer**.
- **Standalone side-by-side install** — uses `applicationId` `tech.printbuddy.mobile` across both `mobile` and `wear` flavors (so it installs alongside Bambuddy Mobile while keeping Wear OS Data Layer pairing intact) and supports `printbuddy://pair?server=<url>&key=<key>` QR pairing.

## Features

**Monitor & control**
- Live printer state, progress, layers, ETA, temperatures, AMS/external spools, and camera stream (WebSocket + REST)
- Persistent print-progress foreground notification and configurable alerts for print events and HMS errors
- Pause, resume, stop, speed, chamber light, movement/jog controls, plate-clear, and smart-plug control
- Multi-provider support (Bambu Lab, Klipper/Moonraker, OctoPrint, PrusaLink, Prusa Connect, Elegoo, Snapmaker U1)

**Models, queue & slicing**
- File Manager, **GyroidVault** model browser & batch importer, MakerWorld & Manyfold sources
- Print queue management, AMS filament mapping, and server-side OrcaSlicer / Bambu Studio slicing
- Projects, print archive, statistics, and pipelines

**Filament & maintenance**
- Spool inventory with **Open Filament Database** lookup, AMS slot assignment, QR code scanning, and label printing
- Maintenance schedules and reminders

**Wear OS**
- Dedicated Wear OS companion (`wear` flavor) for checking fleet status and controlling prints from your watch (phone relay + REST fallback)

## Privacy & authentication

- **Talks only to your server.** All upstream news, bug-report relay, app-update, and usage-analytics packages have been removed.
- **Credentials stay local.** Tokens, passwords, API keys, client certificates, and Cloudflare Access credentials are stored in Android Keystore-backed `flutter_secure_storage`.
- **Auth modes:** Auto-detected via `GET /api/v1/auth/status` — open auth, username/password (JWT + 2FA), or scoped API key (`X-API-Key`). Note that Printbuddy restricts admin/settings and printer-config mutations (including uploading/deleting custom printer images and editing GyroidVault/OFDB settings) to JWT sessions rather than API keys.

## Demo mode

Enter `demo-printbuddy` as the server address (or use **Try the demo** on setup) to explore the app offline against an in-process Printbuddy demo server (credentials: `demo` / `demo1234`).

## Releases & installation

Pre-built signed Android phone (`printbuddy-mobile-v*.apk`) and Wear OS (`printbuddy-wear-v*.apk`) APKs are published on [GitHub Releases](https://github.com/vcdx71/printbuddy-mobile/releases) using CalVer (`YYYY.M.N`, e.g. `2026.12.1`) with SHA-256 checksums (`SHA256SUMS.txt`).

- **Obtainium:** Add `https://github.com/vcdx71/printbuddy-mobile` and filter APKs by `printbuddy-mobile-.*\.apk$` (phone) or `printbuddy-wear-.*\.apk$` (Wear OS).
- **Google Play Internal Testing (Phone + Wear OS):** Both [.github/workflows/release.yml](.github/workflows/release.yml) and [.github/workflows/play-internal.yml](.github/workflows/play-internal.yml) build signed `.aab` bundles (`internal` and `wear:internal` tracks under `tech.printbuddy.mobile`), publish them as workflow artifacts, and automatically upload them via [tool/play_upload.py](tool/play_upload.py) once the `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` repository secret is configured.
- **Automated release pipeline:** [.github/workflows/release.yml](.github/workflows/release.yml) runs `dart format`, `flutter analyze`, `app_guards:log_coverage`, unit/widget tests, watch APK hygiene checks (`tool/check_wear_apk.py`), release signature and `versionCode` verification, publishes the GitHub Release, and uploads Play Internal Testing bundles either on a `vYYYY.M.N` tag push or via **Actions → Release → Run workflow** (auto-incrementing `YYYY.M.N` when left blank).

## Building from source

Requires [Flutter](https://docs.flutter.dev/get-started/install) (`3.50.3+`), Android SDK (compileSdk 36), and Java 17+ (JDK 21 recommended for AGP 9.3 release lint).

```sh
flutter pub get
dart run build_runner build --delete-conflicting-outputs

# Phone APK (mobile flavor)
flutter build apk --debug --flavor mobile --target-platform android-arm64

# Wear OS APK (wear flavor)
flutter build apk --debug --flavor wear --target lib/wear/main_wear.dart --target-platform android-arm64

# Verify watch APK asset pruning and manifest hygiene
python3 tool/check_wear_apk.py \
  build/app/outputs/flutter-apk/app-wear-debug.apk \
  --mobile build/app/outputs/flutter-apk/app-mobile-debug.apk
```

Phone and watch share `tech.printbuddy.mobile` as their `applicationId` (differentiated by flavor manifest and Wear OS `versionCode` offset). Every `flutter build` / `flutter run` must specify `--flavor mobile` or `--flavor wear`.

### Checks & tests

```sh
dart format --output=none --set-exit-if-changed lib test tool
flutter analyze
dart run app_guards:log_coverage
flutter test --concurrency=4
```

## License

Licensed under the **GNU Affero General Public License v3.0** ([LICENSE](LICENSE)), consistent with [Printbuddy](https://github.com/vmhomelab/Printbuddy) and [DoYouHost/bambuddy-mobile](https://github.com/DoYouHost/bambuddy-mobile). See [NOTICE-modifications.md](NOTICE-modifications.md) for AGPL-3.0 section 5(a) modification notices.
