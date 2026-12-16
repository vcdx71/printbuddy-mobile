import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keyPropertiesFile = File(System.getProperty("user.home"), ".config/printbuddy/key.properties")
    .takeIf { it.exists() } ?: rootProject.file("key.properties")
val keyProperties = Properties().apply {
    if (keyPropertiesFile.exists()) load(keyPropertiesFile.inputStream())
}
val hasReleaseKeystore = keyPropertiesFile.exists()

// Share the single version source of truth (`pubspec.yaml`) with the phone app,
// while allowing Gradle `-PversionName=... -PversionCode=...` overrides.
val pubspecVersion: Pair<String, Int> = run {
    val line = rootProject.file("../pubspec.yaml")
        .readLines()
        .firstOrNull { it.startsWith("version:") }
        ?.removePrefix("version:")
        ?.trim()
        ?: error("Missing version in pubspec.yaml")
    val parts = line.split("+")
    require(parts.size == 2) { "Expected version: X.Y.Z+CODE in pubspec.yaml, got '$line'" }
    parts[0] to parts[1].toInt()
}
val resolvedVersionName = (findProperty("versionName") as String?) ?: pubspecVersion.first
val baseVersionCode = (findProperty("versionCode") as String?)?.toInt() ?: pubspecVersion.second
// Play requires a distinct versionCode band for Wear OS under the shared listing.
val wearVersionCode = baseVersionCode + 1_000_000_000

android {
    namespace = "tech.printbuddy.mobile"
    // Wear Compose Material 3 1.7.x requires compileSdk >= 37 and AGP >= 9.1.0;
    // Compose BOM 2026.12.00 (Compose 1.13.1) requires compileSdk 37.1.
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "tech.printbuddy.mobile"
        // Wear OS 3+ only (API 30).
        minSdk = 30
        targetSdk = 36
        versionCode = wearVersionCode
        versionName = resolvedVersionName
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKeystore) {
                keyAlias = keyProperties["keyAlias"] as String?
                keyPassword = keyProperties["keyPassword"] as String?
                storeFile = keyProperties["storeFile"]?.let { rootProject.file(it) }
                storePassword = keyProperties["storePassword"] as String?
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (hasReleaseKeystore) "release" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")

    // Wear Compose Material 3 (latest stable 1.7.2) + Navigation 3.
    val wearComposeVersion = "1.7.2"
    implementation("androidx.wear.compose:compose-foundation:$wearComposeVersion")
    implementation("androidx.wear.compose:compose-material3:$wearComposeVersion")
    implementation("androidx.wear.compose:compose-navigation3:$wearComposeVersion")
    implementation("androidx.wear.compose:compose-ui-tooling:$wearComposeVersion")
    debugImplementation("androidx.compose.ui:ui-tooling")

    val nav3Version = "1.2.2"
    implementation("androidx.navigation3:navigation3-runtime:$nav3Version")
    implementation("androidx.navigation3:navigation3-ui:$nav3Version")

    implementation("androidx.activity:activity-compose:1.13.0")
    constraints {
        // play-services-wearable pulls transitive fragment 1.1.0; androidx.activity's
        // ActivityResult lint check requires >= 1.3.0 (matches :app's 1.7.1).
        implementation("androidx.fragment:fragment:1.7.1")
    }
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.wear:wear-ongoing:1.1.0")
    implementation("androidx.wear:wear-remote-interactions:1.2.0")

    // Phone↔watch Data Layer (matches phone module version).
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    // Direct REST fallback when the paired phone is unreachable.
    implementation("com.squareup.okhttp3:okhttp:5.5.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.json:json:20240303")
}
