// Walkful on Android (#234). The application ID is permanent once the owner creates the Play app
// with it; the owner chose com.iamjarl.walkful, created as Free with Pro bought through Google Play
// (2026-12-18).
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Sentry DSN stays out of git, as on iOS (docs/SENTRY.md): SENTRY_DSN in the environment, else
// sentry.dsn in the git-ignored local.properties. Empty, the normal state, means no Sentry.
val sentryDsn = (
    System.getenv("SENTRY_DSN") ?: Properties().apply {
        rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }.getProperty("sentry.dsn", "")
).trim()
// Never print the value itself, here or in an error.
require(sentryDsn.isEmpty() || Regex("https?://[^@/\\s\"]+@[^/\\s\"]+/[0-9]+").matches(sentryDsn)) {
    "The Sentry DSN isn't shaped like https://<key>@<host>/<project>. See docs/SENTRY.md."
}

android {
    namespace = "com.iamjarl.walkful"
    // 37.1: Compose 1.13 needs a minor API level of 37 (Android's minor SDK releases).
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.iamjarl.walkful"
        // Android 14: Health Connect is part of the system, and it counts the phone's own steps
        // (the owner, 2026-12-18). Android 10 to 13 and the Recording API are not in this version.
        minSdk = 34
        targetSdk = 36
        // One more for every bundle sent to Play: Play takes every number once.
        versionCode = 1
        // Android's own version line, set by what the build holds, not by the iOS version.
        versionName = "1.0"
        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
        // The ID of this build's R8 mapping, which Sentry needs to turn a stack trace back into names.
        // scripts/bundle-release.sh makes one for each bundle. It's the same on every phone, so it
        // points to no one. Empty in every other build.
        val proguardUuid = providers.gradleProperty("sentryProguardUuid").orElse("").get()
        require(proguardUuid.isEmpty() || Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}").matches(proguardUuid)) {
            "sentryProguardUuid isn't a UUID in lower case."
        }
        buildConfigField("String", "SENTRY_PROGUARD_UUID", "\"$proguardUuid\"")
    }

    // Signing for a bundle to Play with the owner's upload key, as in WODrounds and It's chopped.
    // The key store lives in ~/.android/keystores/ on the owner's Mac and its password in the macOS
    // keychain; scripts/bundle-release.sh passes both in through the environment. Without them (CI and any
    // other machine) release builds stay unsigned.
    val uploadStore = System.getenv("WALKFUL_UPLOAD_STORE")?.trim()
    val uploadPassword = System.getenv("WALKFUL_UPLOAD_PASSWORD")
    val canSign = !uploadStore.isNullOrEmpty() && !uploadPassword.isNullOrEmpty()
    // A bundle for Play without a DSN would ship with crash reports silently off.
    require(!canSign || sentryDsn.startsWith("https://")) {
        "A signed build needs the Sentry DSN: SENTRY_DSN, or sentry.dsn in android/local.properties."
    }
    signingConfigs {
        if (canSign) {
            create("upload") {
                storeFile = file(uploadStore!!)
                storePassword = uploadPassword
                keyAlias = "upload"
                // A PKCS12 key store, as keytool makes by default, has one password for both.
                keyPassword = uploadPassword
            }
        }
    }
    buildTypes {
        getByName("debug") {
            buildConfigField("String", "SENTRY_ENVIRONMENT", "\"debug\"")
        }
        getByName("release") {
            if (canSign) signingConfig = signingConfigs.getByName("upload")
            // R8 shrinks, optimizes and renames the store build. Google Play asks for it from
            // 2027-02-15 when an app has more than 10 MB of code. Check a release build in the
            // emulator after a new library or a new rule: a debug build doesn't go through R8.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // `production` only for the bundle meant for the store, so test runs aren't read as real
            // crashes. A bundle keeps its environment when it's promoted from a test track.
            val environment = System.getenv("WALKFUL_SENTRY_ENVIRONMENT") ?: "internal"
            buildConfigField("String", "SENTRY_ENVIRONMENT", "\"$environment\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    // Steps and activity, read from Health Connect (Health.kt). Read only, except in debug builds,
    // which can write sample steps to the emulator (src/debug).
    implementation("androidx.health.connect:connect-client:1.2.0-alpha06")
    // The Home Screen widgets (Widgets.kt), and the work that refreshes them in the background.
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.work:work-runtime:2.12.0")
    // Anonymous crash reports, sessions and two counts (Telemetry.kt, docs/SENTRY.md). The core SDK
    // only: no NDK, no replay and no Gradle plugin. Run the envelope check after every upgrade.
    implementation("io.sentry:sentry-android-core:8.69.1")
    // Walkful Pro through Google Play (StoreModel.kt). The library logs its calls to Google through
    // datatransport, with the phone's model and carrier. Walkful sends nothing but Sentry's anonymous
    // reports, so that part is left out; the library says it skips logging and works on. It brings
    // Google's location library too, which it never calls. TelemetryTest keeps both out.
    implementation("com.android.billingclient:billing-ktx:9.2.1") {
        exclude(group = "com.google.android.datatransport")
        exclude(group = "com.google.android.gms", module = "play-services-location")
    }
    // Google Play's own question about a review (Review.kt).
    implementation("com.google.android.play:review-ktx:2.0.2")

    testImplementation("junit:junit:4.13.2")
}
