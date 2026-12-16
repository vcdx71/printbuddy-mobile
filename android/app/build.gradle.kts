import java.util.Properties

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// The maintainer's copy lives outside the repo; CI and contributors keep using
// android/key.properties.
val keyPropertiesFile = File(System.getProperty("user.home"), ".config/printbuddy/key.properties")
    .takeIf { it.exists() } ?: rootProject.file("key.properties")
val keyProperties = Properties().apply {
    if (keyPropertiesFile.exists()) load(keyPropertiesFile.inputStream())
}
// Without key.properties, the "release" signingConfig below would be left with
// all-null fields, and Gradle fails the release build with a cryptic
// "keystore file not set" error. Fall back to the debug key instead, with a
// clear warning — a contributor building locally still gets a working APK,
// just not one suitable for distribution.
val hasReleaseKeystore = keyPropertiesFile.exists()
if (!hasReleaseKeystore) {
    logger.warn(
        "key.properties not found — release build will be signed with the " +
            "debug key, not the real release keystore. Not suitable for distribution."
    )
}

android {
    namespace = "tech.printbuddy.mobile"
    // file_picker (via flutter_plugin_android_lifecycle) needs compileSdk >= 36;
    // pinned here because the default flutter.compileSdkVersion is lower.
    compileSdk = 36
    ndkVersion = flutter.ndkVersion

    compileOptions {
        // Required by flutter_local_notifications (v18+): part of its API uses
        // newer java.time classes, which reach older Androids only through
        // desugaring of the standard library.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKeystore) {
                keyAlias = keyProperties["keyAlias"] as String?
                keyPassword = keyProperties["keyPassword"] as String?
                storeFile = keyProperties["storeFile"]?.let { file(it) }
                storePassword = keyProperties["storePassword"] as String?
            }
        }
    }

    defaultConfig {
        // TODO: Specify your own unique Application ID (https://developer.android.com/studio/build/application-id.html).
        applicationId = "tech.printbuddy.mobile"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        // Pinned rather than `flutter.minSdkVersion`: that value is the SDK's
        // default of the day, so the floor moved with every Flutter upgrade and
        // no commit here recorded it. `flutter_local_notifications` 21+ needs
        // API 24, and building with an SDK that still defaulted to 21 would
        // ship an app whose notifications fail at runtime on old phones. 24 is
        // what Flutter 3.44 already resolved to, so this strands nobody.
        minSdk = 24
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        // Patrol's on-device tests (patrol_test/). Each Dart test is its own
        // instrumentation run on a cleared app, so the setup screen is what
        // every test starts on.
        testInstrumentationRunner = "pl.leancode.patrol.PatrolJUnitRunner"
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }

    // Phone and watch ship as one Google Play listing (same applicationId),
    // differentiated only by the merged manifest: the `wear` source set adds
    // `uses-feature android.hardware.type.watch`, which routes that APK to
    // watches. Both Dart entry points share this module; the flavor picks which
    // manifest merges. NOTE: once flavors exist every `flutter build/run` must
    // pass `--flavor` (see justfile).
    flavorDimensions += "device"
    productFlavors {
        create("mobile") {
            dimension = "device"
            // Inherits versionCode/versionName from defaultConfig (pubspec).
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (hasReleaseKeystore) "release" else "debug")
            // Flutter enables R8 for release; add our keep rules so ML Kit
            // (mobile_scanner's barcode backend) survives shrinking/obfuscation.
            // Without this the QR scanner crashes on start (black preview).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    // Already on the classpath through watch_connectivity's `api` dependency,
    // declared here because `wear/WearRelayListenerService.kt` is our own code
    // and must not break if that plugin ever narrows it to `implementation`.
    // Keep the version equal to the plugin's.
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    // MakerWorld in a Custom Tab (MakerWorldBrowser.kt in the mobile source set). Already
    // in the APK through url_launcher; keep the version equal to its.
    "mobileImplementation"("androidx.browser:browser:1.9.0")
    androidTestUtil("androidx.test:orchestrator:1.5.1")
}
