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
    if (keyPropertiesFile.exists()) {
        keyPropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keyPropertiesFile.exists()

// Share the single version source of truth (`pubspec.yaml`), while allowing
// Gradle `-PversionName=... -PversionCode=...` overrides.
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
val resolvedVersionCode = (findProperty("versionCode") as String?)?.toInt() ?: pubspecVersion.second

android {
    namespace = "tech.printbuddy.mobile"
    // Compose BOM 2026.12.00 (Compose 1.13.1) requires compileSdk 37.1.
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "tech.printbuddy.mobile"
        minSdk = 24
        targetSdk = 36
        versionCode = resolvedVersionCode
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
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Navigation 3 aligned with :wear and Compose BOM 2026.12.00.
    val nav3Version = "1.2.2"
    implementation("androidx.navigation3:navigation3-runtime:$nav3Version")
    implementation("androidx.navigation3:navigation3-ui:$nav3Version")

    implementation("androidx.activity:activity-compose:1.13.0")
    constraints {
        // play-services-wearable pulls transitive fragment 1.1.0; androidx.activity's
        // ActivityResult lint check requires >= 1.3.0 (matches :app and :wear).
        implementation("androidx.fragment:fragment:1.7.1")
    }
    implementation("androidx.core:core-ktx:1.16.0")

    val lifecycleVersion = "2.11.1"
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-process:$lifecycleVersion")

    // Phone↔watch Data Layer (matches :wear version).
    implementation("com.google.android.gms:play-services-wearable:19.0.0")

    val coroutinesVersion = "1.10.2"
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:$coroutinesVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:$coroutinesVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    implementation("com.squareup.okhttp3:okhttp:5.5.1")

    // Latest Coil 3.6.x built on Kotlin 2.4.x (3.7.0 bumped to Kotlin 2.5.0).
    val coilVersion = "3.6.3"
    implementation("io.coil-kt.coil3:coil-compose:$coilVersion")
    implementation("io.coil-kt.coil3:coil-network-okhttp:$coilVersion")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:$coroutinesVersion")
    testImplementation("org.json:json:20240303")
}
