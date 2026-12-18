// Walkful's step logic on Android: plain Kotlin on java.time, with the same test cases as the iOS
// app's Tests/HealthStatsTests.swift. The unit tests run on the JVM, so CI needs no emulator.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.iamjarl.walkful.core"
    // 37.1, as the app: Compose 1.13 needs a minor API level of 37.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // Android 14: Health Connect is part of the system from there (the owner, 2026-12-18).
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
