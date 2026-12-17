# Printbuddy Mobile (Unofficial)

An **unofficial**, native **Kotlin** and **Jetpack Compose Material 3** Android phone and Wear OS companion app for [Printbuddy](https://github.com/vmhomelab/Printbuddy) — a self-hosted, multi-printer 3D print manager supporting Bambu Lab, Klipper (Moonraker/Mainsail/Fluidd), OctoPrint, PrusaLink, Prusa Connect, and Elegoo SDCP printers.

Built specifically for Printbuddy with no Flutter runtime overhead, delivering **~4.4 MiB** phone and **~3.5 MiB** Wear OS release APKs (down from ~117 MiB and ~75 MiB in the earlier Flutter builds), native Android 16 Live Updates, and a zero-Flutter Wear Data Layer relay.

> **Unofficial, community-maintained client.** This project is developed independently and is **not** affiliated with, endorsed by, or maintained by [Printbuddy](https://github.com/vmhomelab/Printbuddy) (`vmhomelab/Printbuddy`), [DoYouHost/bambuddy-mobile](https://github.com/DoYouHost/bambuddy-mobile), Bambu Lab, or any other printer manufacturer. Please report issues with this app in [this repository](https://github.com/vcdx71/printbuddy-mobile/issues), not to the Printbuddy project. All trademarks and branding belong to their respective owners.
>
> **Requires a running Printbuddy server.** This app connects directly to your self-hosted [Printbuddy](https://github.com/vmhomelab/Printbuddy) instance over `/api/v1` and WebSockets — there is no third-party cloud service, telemetry, or phone-home relay.
>
> **Upstream attribution (AGPL-3.0):** Originally forked from [DoYouHost/bambuddy-mobile](https://github.com/DoYouHost/bambuddy-mobile) (`feat/printbuddy-support` + `dev`) and rewritten natively in Kotlin, Jetpack Compose Material 3 (`:mobile`), and Wear Compose Material 3 (`:wear`). See [NOTICE-modifications.md](NOTICE-modifications.md) and [LICENSE](LICENSE).

## Screenshots

### Android phone (Jetpack Compose Material 3)

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/phone-printers.png" alt="Printers dashboard" width="240" /><br /><sub><b>Printers</b> — live WebSocket fleet, AMS strip, smart plugs &amp; plate-clear</sub></td>
    <td align="center"><img src="docs/screenshots/phone-printer-detail.png" alt="Printer detail and controls" width="240" /><br /><sub><b>Printer detail</b> — controls, speeds, temps, AMS &amp; smart plug</sub></td>
    <td align="center"><img src="docs/screenshots/phone-queue.png" alt="Print queue" width="240" /><br /><sub><b>Queue</b> — gate-resume banner, reorder, filament mapping &amp; history</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/phone-gyroidvault.png" alt="GyroidVault browser" width="240" /><br /><sub><b>GyroidVault</b> — search, filter &amp; import models into Library</sub></td>
    <td align="center"><img src="docs/screenshots/phone-filaments.png" alt="Filament inventory" width="240" /><br /><sub><b>Filaments</b> — spools, AMS assignments &amp; OFDB catalog</sub></td>
    <td align="center"><img src="docs/screenshots/phone-statistics.png" alt="Print statistics" width="240" /><br /><sub><b>Statistics</b> — KPIs, status breakdown &amp; Canvas charts</sub></td>
  </tr>
</table>

### Wear OS (Wear Compose Material 3)

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/wear-fleet.png" alt="Wear OS printer list" width="200" /><br /><sub><b>Fleet</b> — rotary crown list</sub></td>
    <td align="center"><img src="docs/screenshots/wear-printing.png" alt="Wear OS active print controls" width="200" /><br /><sub><b>Active print</b> — progress &amp; controls</sub></td>
  </tr>
</table>

<sub>*Rendered directly from the app's Jetpack Compose previews using sample data.*</sub>

## Printbuddy-native features

Printbuddy Mobile talks directly to Printbuddy's `/api/v1` endpoints, `/api/v1/updates/version`, and `/openapi.json` without legacy Bambuddy `<= 1.2.5` shims:

- **GyroidVault integration** — browse, search, sort, and filter (format, category) your self-hosted [GyroidVault](https://github.com/TeeCodeDev/GyroidVault) catalog, inspect model files, choose a target Library folder, batch-import directly into Printbuddy, view recent imports, and configure/test the connection in **Server settings**.
- **Open Filament Database (OFDB)** — four-step Brand → Material → Filament → Color variant browser (**Filaments → Catalog**) with one-tap pre-filled spool creation.
- **Custom printer images** — renders uploaded printer photos on dashboard and detail cards (with icon fallback) and supports uploading or removing images from **Edit printer** (long-press any printer card or use the overflow menu).
- **Standalone side-by-side install** — uses `applicationId` `tech.printbuddy.mobile` across both phone and Wear OS modules so it installs alongside Bambuddy Mobile while keeping Wear OS Data Layer pairing intact.

## Features

**Monitor & control**
- Live WebSocket printer feed with status, progress, layers, ETA, temperatures (including dual-nozzle), AMS/HT & external spools, firmware update badges, and expandable HMS fault cards with firmware actions
- **Home Assistant & plate detection** — live Home Assistant sensor readings, location sensors, and interactive select controls on printer cards/detail (with entity CRUD), plus plate detection status, check, calibration, and camera-token-authenticated reference thumbnails
- Live MJPEG camera viewer with automatic snapshot fallback, pinch/double-tap zoom, pan, and fit/fill toggle
- Pause, resume, stop, speed presets, chamber light, nozzle/bed/chamber temperatures (chamber capped at `65°C`), fan sliders, fail-closed Z bed jog (checked fresh against `GET /openapi.json`), XY/extruder jog, dual-extruder switch, airduct mode, skip objects, plate-clear, and smart-plug control
- AMS/HT drying & scheduled dryings, tappable AMS slot actions (load/unload, RFID, configure, reset, slot presets), K-profiles, and AMS/sensor history Compose `Canvas` sparkline charts
- Add and edit printers (full-card long-press or overflow menu; write-only secret fields)
- `connectedDevice` foreground monitor with zero wakelocks, Android 16 Live Updates, configurable local print alerts & lock-screen-safe alarm (**Notifications**), **Server notifications** (per-user email preferences, provider CRUD, quiet hours, digest, and delivery logs under **Server settings**), and single/multi-printer home-screen widgets

**Queue, archive & library**
- Active print queue with gate-resume banners, print-outcome confirmation, sequential reorder, multi-select bulk actions, Library/Archive and cross-model enqueue, AMS filament mapping (auto-match + manual picker + AMS re-read), and paginated history
- Filterable, paginated print archive with verdict & filament editing, reprint, duplicate-group merge preview/merge, purge preview/confirm, photo gallery, plate thumbnails, runs/printer media, and timelapse playback, filmstrip & processing
- Library folder and file browser with tags, variant groups, file details/notes/photos, stats, bulk actions, Library trash, on-device printer storage browser, and streaming SAF uploads (automatic server-side ZIP extraction into managed folders, no full-file RAM buffering)
- **Web import & Android share sheet** — paste or share HTTPS links (MakerWorld or any public 3D model site) or downloaded `.3mf`, `.stl`, `.gcode`, and `.zip` files directly from any app; resolve and import MakerWorld profiles on the server (with destination folder picker, archive details/cover options, and recent imports), or browse other public sites in a sandboxed in-app WebView with direct, `blob:`, and `data:` download capture
- **Projects** (BOM, templates, import/export, cover images, attachments, timeline, linked folders/files/archives/queue), **Maintenance** (schedules, printer filters, type CRUD, completion history, and one-tap guide search via the default search engine), and **Statistics** (native Compose `Canvas` charts)

**Filament inventory**
- Native and Spoolman inventory backends with spool CRUD, archived filter, multi-select bulk actions, quick weight adjust (set/delta/tare), usage history, AMS-to-Spoolman creation, per-spool presets/K-profiles/suppliers, core weights, and AMS slot assignment/unassignment
- **Open Filament Database** catalog lookup with pre-filled spool creation

**Wear OS**
- Dedicated native Wear Compose Material 3 companion ([android/wear](android/wear)) with rotary crown scrolling, fleet status, print controls, live camera viewer (MJPEG + snapshot fallback), queue controls, and accent-color sync from the phone
- Native Kotlin Wear Data Layer relay (zero Flutter engine) with direct REST fallback

*Intentionally dropped compared to upstream Bambuddy Mobile:* demo mode, legacy Bambuddy `<= 1.2.5` shims, mDNS discovery, finance/billing/cost centers, orders, Manyfold, server-side slicer/pipelines, 3D G-code viewer, wall mode, standalone touch controller, label printer, swatch codes, QR/NFC scanning (`CAMERA`/`NFC` permissions are not requested), and upstream news/usage-analytics/report-relay packages.

## Tech stack

- **Phone (`:mobile`):** Kotlin, Jetpack Compose Material 3, Navigation 3, OkHttp 5, Coil 3, `kotlinx.serialization`, Play Services Wearable
- **Watch (`:wear`):** Kotlin, Wear Compose Material 3, Navigation 3, OkHttp 5, Play Services Wearable
- **UI language:** English-only for the initial native phone release
- **Minimum / target SDK:** Phone `minSdk 24`, Wear OS `minSdk 30`, `targetSdk 36`; compiled with `compileSdk 37.1`

## Privacy & authentication

- **Talks only to your server.** No upstream news, bug-report relay, app-update, or usage-analytics services are included.
- **Credentials stay local.** API keys, JWTs, remembered logins, custom CA PEMs, PKCS#12 client certificates, and Cloudflare Access credentials are encrypted in `AndroidKeyStore` AES-256-GCM. Upgrading from the legacy Flutter build migrates your server URL and non-secret settings once and prompts you to sign in again.
- **Auth modes:** Auto-detected via `GET /api/v1/auth/status` — open auth, **OIDC/SSO** (in-app WebView with strict origin and HTTPS-downgrade checks), username/password (JWT + 2FA with TOTP/email/backup), or scoped API key (`X-API-Key`). Printbuddy restricts server-settings and printer-config mutations (including custom printer images and GyroidVault config) to JWT sessions rather than API keys.
- **Edge & TLS:** Strict TLS verification with optional custom CA PEM, PKCS#12 client certificate (mTLS), and Cloudflare Access (browser sign-in cookie or service token).

## Releases & installation

Pre-built signed Android phone (`printbuddy-mobile-v*.apk`) and Wear OS (`printbuddy-wear-v*.apk`) APKs are published on [GitHub Releases](https://github.com/vcdx71/printbuddy-mobile/releases) using CalVer (`YYYY.M.N`, e.g. `2026.12.5`) with SHA-256 checksums (`SHA256SUMS.txt`).

- **Obtainium:** Add `https://github.com/vcdx71/printbuddy-mobile` and filter APKs by `printbuddy-mobile-.*\.apk$` (phone) or `printbuddy-wear-.*\.apk$` (Wear OS).
- **100% native Kotlin & Compose:** As of `v2026.12.5`, both `:mobile` and `:wear` are native Kotlin/Compose modules built via standalone Gradle, and the legacy Flutter app has been removed. Upgrading over an earlier Flutter build preserves your server URL and non-secret settings and prompts you to sign in again once.

## Building from source

Requires Java 17 (or 21) and Android SDK (`compileSdk 37.1`). No Flutter SDK is needed; the Gradle wrapper is checked into `android/` and versioning (`VERSION_NAME` / `VERSION_CODE`) lives in [android/gradle.properties](android/gradle.properties).

```sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

cd android

# Phone APK / AAB (:mobile)
./gradlew :mobile:assembleDebug
./gradlew :mobile:assembleRelease :mobile:bundleRelease

# Wear OS APK / AAB (:wear)
./gradlew :wear:assembleDebug
./gradlew :wear:assembleRelease :wear:bundleRelease
```

Both modules share `tech.printbuddy.mobile` as their `applicationId` (with Wear OS using the `+1,000,000,000` `versionCode` band). Gradle outputs are written under repo-root `build/mobile/outputs/` and `build/wear/outputs/`.

### Checks & tests

```sh
cd android
./gradlew :mobile:testDebugUnitTest :mobile:lintVitalRelease :wear:testDebugUnitTest :wear:lintVitalRelease
```

## License

Licensed under the **GNU Affero General Public License v3.0** ([LICENSE](LICENSE)), consistent with [Printbuddy](https://github.com/vmhomelab/Printbuddy) and [DoYouHost/bambuddy-mobile](https://github.com/DoYouHost/bambuddy-mobile). See [NOTICE-modifications.md](NOTICE-modifications.md) for AGPL-3.0 section 5(a) modification notices.
