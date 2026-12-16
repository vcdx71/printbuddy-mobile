default:
    @just --list

# Install the local Conventional Commits message hook (once per clone).
hooks:
    git config core.hooksPath .githooks

# Run JVM unit tests for phone and Wear OS.
test:
    cd android && ./gradlew :mobile:testDebugUnitTest :wear:testDebugUnitTest

# Run release-vital lint checks for phone and Wear OS.
lint:
    cd android && ./gradlew :mobile:lintVitalRelease :wear:lintVitalRelease

# Build debug APKs for both modules.
build-debug:
    cd android && ./gradlew :mobile:assembleDebug :wear:assembleDebug

# Build signed release APK for Android phone (:mobile).
build:
    cd android && ./gradlew :mobile:assembleRelease

# Build signed release APK for Wear OS (:wear).
build-wear:
    cd android && ./gradlew :wear:assembleRelease

# Build signed release APKs and Play App Bundles (.aab) for both modules.
release-build:
    cd android && ./gradlew :mobile:assembleRelease :mobile:bundleRelease :wear:assembleRelease :wear:bundleRelease

# Verify APK packaging invariants and Play Store screenshots against debug builds.
check-apks:
    python3 tool/check_wear_apk.py build/wear/outputs/apk/debug/wear-debug.apk --mobile build/mobile/outputs/apk/debug/mobile-debug.apk --screenshots docs/store-assets/screenshots

# Verify APK packaging invariants and Play Store screenshots against release builds.
check-release-apks:
    python3 tool/check_wear_apk.py build/wear/outputs/apk/release/wear-release.apk --mobile build/mobile/outputs/apk/release/mobile-release.apk --screenshots docs/store-assets/screenshots

# Run the full local CI suite.
check: test lint build-debug check-apks

# Remove Gradle build outputs.
clean:
    cd android && ./gradlew clean

# Inspect active Google Play Internal Testing tracks.
play-tracks:
    uv run tool/play_upload.py tracks

# Dry-run uploading store graphic assets to Google Play.
play-assets:
    uv run tool/play_upload.py assets

# Upload and commit store graphic assets to Google Play.
play-assets-apply:
    uv run tool/play_upload.py assets --apply
