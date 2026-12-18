// Walkful on Android (#234): a native Kotlin and Jetpack Compose app that reads Health Connect.
// It is a new app, not a port of the Swift code, and nothing here touches the iOS build.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "Walkful"
include(":core")
include(":app")
