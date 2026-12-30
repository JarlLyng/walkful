# R8's rules for the store build (proguard-android-optimize.txt comes first). WorkManager, Health
# Connect, Compose, Glance, Google Play Billing and Sentry bring their own.

# Keep file and line numbers, so a stack trace can be read back with the build's mapping.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# R8 gives classes new names in every version. These are saved on the phone by name, so they keep theirs:
# the widgets, which Glance finds again by their class,
-keepnames class * extends androidx.glance.appwidget.GlanceAppWidget
# and the chosen tab and period, which Android saves for an app it closes in the background. Android 16
# drops them at an update; this holds if another version doesn't.
-keepnames enum com.iamjarl.walkful.**

# The part of the billing library that logs to Google is left out on purpose (build.gradle.kts). The
# library finds it missing, says so and works on.
-dontwarn com.google.android.datatransport.**

# An annotation in Google Play's review library, for Google's own tools. Nothing looks for it at run time.
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
