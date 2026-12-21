// Walkful on Android (#234). The application ID is permanent once the owner creates the Play app
// with it; the owner chose com.iamjarl.walkful, created as Free with Pro bought through Google Play
// (2026-12-18).
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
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
    }

    // Signing for a bundle to Play with the owner's upload key, as in WODrounds and It's chopped.
    // The key store lives in ~/.android/keystores/ on the owner's Mac and its password in the macOS
    // keychain; a bundle script passes both in through the environment. Without them (CI and any
    // other machine) release builds stay unsigned.
    val uploadStore = System.getenv("WALKFUL_UPLOAD_STORE")?.trim()
    val uploadPassword = System.getenv("WALKFUL_UPLOAD_PASSWORD")
    val canSign = !uploadStore.isNullOrEmpty() && !uploadPassword.isNullOrEmpty()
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
        getByName("release") {
            if (canSign) signingConfig = signingConfigs.getByName("upload")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    val composeBom = platform("androidx.compose:compose-bom:2026.11.01")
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

    testImplementation("junit:junit:4.13.2")
}
