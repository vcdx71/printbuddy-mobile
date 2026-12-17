# Printbuddy Mobile Modification Notices

This file provides prominent modification notices for **Printbuddy Mobile** (`vcdx71/printbuddy-mobile`) under section 5(a) of the GNU Affero General Public License v3.0 ([LICENSE](LICENSE)).

Printbuddy Mobile is a modified fork of [DoYouHost/bambuddy-mobile](https://github.com/DoYouHost/bambuddy-mobile), licensed under AGPL-3.0. Full upstream git history and copyright notices are preserved in this repository.

This project is an independent, unofficial client and is not affiliated with, endorsed by, or maintained by `vmhomelab/Printbuddy`, `DoYouHost/bambuddy-mobile`, Bambu Lab, or any other printer manufacturer.

- **Upstream repository:** `https://github.com/DoYouHost/bambuddy-mobile`
- **Upstream comparison bases:**
  - `feat/printbuddy-support` (`81b1cd996981601ed03f831aa83530096806b31a`)
  - `dev` (`c9d9630d869944a6376da7624b65c5c6287e08a5`)
- **Notice date:** 2026-12-15

## Summary of fork modifications (2026-12-15)

1. **Standalone Printbuddy rebrand & zero third-party phone-home**
   - Changed Android `applicationId` and Kotlin/Java namespace across `mobile` and `wear` flavors to `tech.printbuddy.mobile` and deep links to `printbuddy://` (including `server=` query support for Printbuddy QR pairing).
   - Replaced branding, themes, launcher icons, notification icons, and localized app titles across all 9 locales with Printbuddy assets from `vmhomelab/printbuddy`.
   - Removed upstream outbound services (`app_news_core`, `app_news_ui`, `app_report_ui` relay submission, `app_update`, `app_usage` / Aptabase).
2. **GyroidVault integration**
   - Added `ServerFeature.gyroidVault` capability detection, `GyroidVaultRepository`, models, Printbuddy demo routes, top-level `/gyroidvault` screen (accessible from the Drawer, File Manager app bar, and Model Sources tab), model detail & batch library importer, and `/settings/gyroidvault`.
3. **Open Filament Database (OFDB) integration**
   - Added `ServerFeature.openFilamentDatabase` capability detection, `OpenFilamentDatabaseRepository`, models, Printbuddy demo routes, 4-step Brand → Material → Filament → Color variant picker in the spool create form, `Spool.dataOrigin` persistence / `OFDB` tile badge & search support, and `/settings/ofdb`.
4. **Custom printer images**
   - Added `ServerFeature.printerCustomImage` capability detection, `uploadPrinterImage` / `deletePrinterImage` repository methods, dashboard card image display with icon fallback (standard, collapsed, and dense layouts), and Edit Printer upload/replace/remove UI.
5. **Android & Flutter 3.50 build alignment**
   - Updated Gradle wrapper (`9.5.0`), AGP (`9.3.1`), Kotlin Gradle Plugin (`2.4.20`), and the watch asset-pruning Gradle hook for Flutter `3.50.3` `CopyFlutterAssetsTask`.

## Native Kotlin & Jetpack Compose rewrite (2026-12-16)

6. **Native Wear OS module (`android/wear`, `:wear`)**
   - Replaced the legacy Flutter Wear OS implementation (`lib/wear/`, `test/wear/`, `patrol_test/`, `android/app/src/wear/`) with a pure Kotlin and Wear Compose Material 3 app (Navigation 3, rotary crown scrolling, live MJPEG + snapshot camera viewer, phone relay + REST fallback).
7. **Native Android phone module (`android/mobile`, `:mobile`)**
   - Added a standalone, Printbuddy-only Kotlin and Jetpack Compose Material 3 phone module (`tech.printbuddy.mobile`) covering OIDC/SSO, 2FA, API key, open auth, custom CA/mTLS, Cloudflare Access, `AndroidKeyStore` AES-256-GCM storage with one-time `FlutterSharedPreferences` upgrade migration, live WebSocket printer dashboard and controls, MJPEG/snapshot camera viewer, queue & AMS filament mapping, archive, native/Spoolman inventory & OFDB catalog, Library files & streaming uploads, GyroidVault browse/import, projects, maintenance, statistics, `connectedDevice` background monitor (zero wakelocks), Android 16 Live Updates, widgets, and a native Kotlin Wear Data Layer relay (zero Flutter engine).
   - Omitted non-Printbuddy and legacy features (demo mode, legacy Bambuddy `<= 1.2.5` shims, mDNS, finance/billing, orders, Manyfold, slicer/pipelines, 3D viewer, wall mode, touch controller, label printer, swatches, and QR/NFC).
8. **Removal of legacy Flutter codebase**
   - Removed the remaining legacy Flutter phone application, tests, assets, and Dart-only tooling/workflows (`lib/`, `test/`, `integration_test/`, `test_driver/`, `assets/`, `android/app/`, `pubspec.yaml`, `pubspec.lock`, `analysis_options.yaml`, `l10n.yaml`, `.metadata`, `tool/ci/`, `tool/gcode_viewer/`, and Dart scripts).
   - Checked in the standalone Gradle wrapper (`android/gradlew`, `android/gradlew.bat`, `android/gradle/wrapper/gradle-wrapper.jar`), moved the version source of truth to `android/gradle.properties` (`VERSION_NAME` / `VERSION_CODE`), replaced the Dart-based commit hook, and updated GitHub Actions CI, release, and Play internal workflows plus `tool/check_wear_apk.py` for standalone Gradle builds.

For exact file-level modification history and dates, run:

```sh
git log --stat c19a3bce..HEAD
```
