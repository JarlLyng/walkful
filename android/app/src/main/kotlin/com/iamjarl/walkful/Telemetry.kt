package com.iamjarl.walkful

import android.app.Application
import android.content.Context
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.SentryEvent
import io.sentry.SentryMetricsEvent
import io.sentry.android.core.SentryAndroid
import io.sentry.metrics.SentryMetricsParameters
import io.sentry.protocol.App
import io.sentry.protocol.Device
import io.sentry.protocol.OperatingSystem
import io.sentry.protocol.SentryStackTrace
import io.sentry.protocol.User
import java.io.File

/**
 * Anonymous crash reports, crash-free sessions and two feature counts, sent to Sentry, as on iOS
 * (Telemetry.swift, docs/SENTRY.md). Anonymous is a recipe, not Sentry's default: out of the box
 * sentry-android sends a random installation ID as the user, as every session's `did` and as the
 * device's ID, with the time the phone started and which of the app's permissions are granted.
 *
 * Walkful reads Health Connect, so one more rule binds this file: nothing read from it, or worked
 * out from it (steps, distance, goals, streaks, dates), goes into any event, breadcrumb, tag,
 * attribute or count. That is why what is sent is a list of what may go, not of what may not: a
 * field a new SDK version adds stays on the phone until it's put on the list.
 */
object Telemetry {
    /** The one user every install reports as, the same as iOS. */
    const val ANONYMOUS_USER = "anonymous"

    /** The screens a `screen.opened` count may name. Fixed values only. */
    enum class Screen(val value: String) {
        TODAY("today"), INSIGHTS("insights"), SETTINGS("settings"), COACH("coach"), PAYWALL("paywall")
    }

    /** The only attributes a count may carry, the same as iOS. */
    val allowedMetricAttributes = setOf(
        "sentry.sdk.name", "sentry.sdk.version", "sentry.environment", "sentry.release",
        "os.name", "os.version", "device.brand", "device.model", "device.family",
        "screen",
    )

    /** Starts Sentry if the build has a DSN. Without one, a local build's normal state, nothing is sent. */
    fun start(context: Context) {
        val dsn = BuildConfig.SENTRY_DSN
        if (dsn.isEmpty()) return

        // The SDK writes a random ID to this file the first time it needs one. With the shared user
        // there first, no such ID is ever made.
        pinInstallationId(File(context.filesDir, "INSTALLATION"))

        SentryAndroid.init(context) { o ->
            o.dsn = dsn
            o.environment = BuildConfig.SENTRY_ENVIRONMENT
            // iOS and Android share the Sentry project and the app ID, and have version lines of
            // their own. The platform in the name keeps their releases apart.
            o.release = "${BuildConfig.APPLICATION_ID}.android@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
            // Which R8 mapping reads this build's stack traces. The same on every phone.
            BuildConfig.SENTRY_PROGUARD_UUID.takeIf { it.isNotEmpty() }?.let { o.proguardUuid = it }
            // Deprecated, and still the strictest: with it off everything personal is off. Setting any
            // part of its successor, dataCollection, turns the parts left unset on. Version 9 drops
            // this switch, so every part has to be turned off by name then.
            @Suppress("DEPRECATION")
            o.isSendDefaultPii = false
            // Crashes, hangs and crash-free sessions. No performance traces: tracesSampleRate stays
            // unset, since any value, 0 too, turns the tracing parts of the SDK on.
            o.isEnableAutoActivityLifecycleTracing = false
            o.isEnableFramesTracking = false
            o.isEnableAutoSessionTracking = true
            // Nothing that watches: no screenshot (Today shows the day's steps), no view hierarchy
            // and no breadcrumbs, which say what was opened and tapped, and when.
            o.isAttachScreenshot = false
            o.isAttachViewHierarchy = false
            o.enableAllAutoBreadcrumbs(false)
            o.maxBreadcrumbs = 0
            // Not looked up at all: battery, free storage, the network, whether the phone is rooted.
            o.isCollectAdditionalContext = false
            o.isEnableRootCheck = false
            o.isAttachServerName = false
            o.isSendModules = false
            // Sessions carry `did`, the installation ID unless set. They pass by beforeSend.
            o.distinctId = ANONYMOUS_USER
            o.setBeforeSend { event, _ -> anonymize(event) }
            o.metrics.setBeforeSend { metric, _ -> anonymize(metric) }
        }
        // Before any event or count, so nothing falls back to an installation ID.
        Sentry.setUser(anonymousUser())
    }

    // Feature counts

    /** A main screen came on screen. */
    fun screenOpened(screen: Screen) = count("screen.opened", SentryAttribute.stringAttribute("screen", screen.value))

    /** The person turned move reminders on. No hours, no other setting. */
    fun remindersTurnedOn() = count("reminders.turned_on")

    private fun count(name: String, vararg attributes: SentryAttribute) {
        if (!Sentry.isEnabled()) return
        Sentry.metrics().count(name, 1.0, null, SentryMetricsParameters.create(SentryAttributes.of(*attributes)))
    }

    // Anonymizing

    private fun anonymousUser() = User().apply { id = ANONYMOUS_USER }

    /** Crashes and hangs. If this throws, the SDK drops the report rather than send it as it was. */
    fun anonymize(event: SentryEvent): SentryEvent {
        event.user = anonymousUser()
        event.breadcrumbs = null
        event.tags = null
        event.setExtras(null)
        event.setModules(null)
        event.serverName = null

        val contexts = event.contexts
        val app = contexts.app
        val device = contexts.device
        val os = contexts.operatingSystem
        val trace = contexts.trace
        contexts.entrySet().map { it.key }.forEach { contexts.remove(it) }
        app?.let { contexts.setApp(allowed(it)) }
        device?.let { contexts.setDevice(allowed(it)) }
        os?.let { contexts.setOperatingSystem(allowed(it)) }
        trace?.let { contexts.setTrace(it) }

        event.message?.let {
            it.message = it.message?.let(::withoutNumbers)
            it.formatted = it.formatted?.let(::withoutNumbers)
            it.params = null
        }
        event.exceptions?.forEach {
            it.value = it.value?.let(::withoutNumbers)
            it.mechanism?.data = null
            it.mechanism?.meta = null
            it.stacktrace?.let(::cutPaths)
        }
        event.threads?.forEach { it.stacktrace?.let(::cutPaths) }
        event.debugMeta?.images?.forEach { it.codeFile = it.codeFile?.let(::fileName) }
        return event
    }

    fun anonymize(metric: SentryMetricsEvent): SentryMetricsEvent {
        metric.attributes = metric.attributes?.filterKeys { it in allowedMetricAttributes }
        return metric
    }

    /** Which version ran. Not which permissions are granted: that says what health data someone let in. */
    private fun allowed(app: App) = App().apply {
        appIdentifier = app.appIdentifier
        appName = app.appName
        appVersion = app.appVersion
        appBuild = app.appBuild
        inForeground = app.inForeground
    }

    /** What kind of phone it is, with its language and time zone, which number and date faults hang on. */
    private fun allowed(device: Device) = Device().apply {
        manufacturer = device.manufacturer
        brand = device.brand
        family = device.family
        model = device.model
        modelId = device.modelId
        archs = device.archs
        isSimulator = device.isSimulator
        memorySize = device.memorySize
        screenWidthPixels = device.screenWidthPixels
        screenHeightPixels = device.screenHeightPixels
        screenDensity = device.screenDensity
        locale = device.locale
        timezone = device.timezone
    }

    private fun allowed(os: OperatingSystem) = OperatingSystem().apply {
        name = os.name
        version = os.version
        build = os.build
    }

    /**
     * An error's own text, with every number as #. Health Connect puts the figure it refuses in its
     * message ("must not be more than 300, currently 301"), and the text without it says as much.
     */
    fun withoutNumbers(text: String): String = text.replace(numbers, "#")

    private val numbers = Regex("\\p{Nd}+")

    private fun cutPaths(stack: SentryStackTrace) {
        stack.frames?.forEach {
            it.setPackage(it.getPackage()?.let(::fileName))
            it.absPath = it.absPath?.let(::fileName)
        }
    }

    /** "/data/app/~~<random>==/com.iamjarl.walkful-<random>==/base.apk", new on every install → "base.apk". */
    fun fileName(path: String): String = path.substringAfterLast('/')

    fun pinInstallationId(file: File) {
        try {
            if (!file.exists() || file.readText() != ANONYMOUS_USER) file.writeText(ANONYMOUS_USER)
        } catch (_: java.io.IOException) {
            // Nothing to do: every report, session and count is given the shared user as well.
        }
    }
}

/** Starts Sentry before anything else, so a crash at launch, in a widget or in a reminder is reported. */
class WalkfulApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Telemetry.start(this)
    }
}
