package com.iamjarl.walkful

import io.sentry.Breadcrumb
import io.sentry.JsonSerializer
import io.sentry.SentryEvent
import io.sentry.SentryLogEventAttributeValue
import io.sentry.SentryMetricsEvent
import io.sentry.SentryOptions
import io.sentry.protocol.App
import io.sentry.protocol.DebugImage
import io.sentry.protocol.DebugMeta
import io.sentry.protocol.Device
import io.sentry.protocol.Mechanism
import io.sentry.protocol.Message
import io.sentry.protocol.OperatingSystem
import io.sentry.protocol.SentryException
import io.sentry.protocol.SentryId
import io.sentry.protocol.SentryStackFrame
import io.sentry.protocol.SentryStackTrace
import io.sentry.protocol.SentryThread
import io.sentry.protocol.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.StringWriter
import java.util.Date
import java.util.TimeZone

/** What may leave the phone (docs/SENTRY.md), with the cases of iOS's TelemetryTests. */
class TelemetryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val installPath = "/data/app/~~Zm9vYmFyYmF6cXV4MTIzNA==/com.iamjarl.walkful-YWJjZGVmZ2hpamtsbW5vcA==/base.apk"

    private fun frames() = SentryStackTrace(
        listOf(
            SentryStackFrame().apply {
                function = "refresh"
                setPackage(installPath)
                absPath = installPath
            },
        ),
    )

    /** A report with everything the SDK could put in it, and some it doesn't today. */
    private fun fullEvent() = SentryEvent().apply {
        user = User().apply { id = "a-real-installation-id"; email = "someone@example.com" }
        addBreadcrumb(Breadcrumb("opened-insights"))
        setTag("installerStore", "some-store")
        setExtra("steps", "7646")
        serverName = "somebodys-phone"
        message = Message().apply { message = "read 7646 steps"; formatted = "read 7646 steps"; params = listOf("7646") }
        contexts.setApp(
            App().apply {
                appIdentifier = "com.iamjarl.walkful"
                appVersion = "1.0"
                deviceAppHash = "app-hash"
                permissions = mapOf("READ_VO2_MAX" to "granted")
                viewNames = listOf("SomeScreen")
                appStartTime = Date(1_000)
            },
        )
        contexts.setDevice(
            Device().apply {
                id = "device-id"
                name = "Somebody's phone"
                model = "Pixel 9"
                locale = "da_DK"
                timezone = TimeZone.getTimeZone("Europe/Copenhagen")
                bootTime = Date(2_000)
                batteryLevel = 41.5f
                freeStorage = 123_456_789L
                connectionType = "wifi"
            },
        )
        contexts.setOperatingSystem(
            OperatingSystem().apply { name = "Android"; version = "16"; kernelVersion = "6.6-kernel"; isRooted = true },
        )
        contexts["something_new"] = mapOf("steps" to 7646)
        exceptions = listOf(
            SentryException().apply {
                type = "IllegalArgumentException"
                value = "count must not be more than 1000000, currently 7646"
                stacktrace = frames()
                mechanism = Mechanism().apply { data = mapOf("steps" to 7646) }
            },
        )
        threads = listOf(SentryThread().apply { stacktrace = frames() })
        debugMeta = DebugMeta().apply { images = listOf(DebugImage().apply { codeFile = installPath }) }
    }

    private fun json(event: SentryEvent) = StringWriter().also { JsonSerializer(SentryOptions()).serialize(event, it) }.toString()

    @Test
    fun aReportKeepsNothingThatPointsToAPersonOrAPhone() {
        val sent = json(Telemetry.anonymize(fullEvent()))
        listOf(
            "a-real-installation-id", "someone@example.com", "device-id", "app-hash", "omebody", "boot_time", "app_start_time",
            "Zm9vYmFy", "YWJjZGVm", "/data/app", "battery", "storage", "wifi", "kernel", "rooted", "installerStore",
        ).forEach { assertFalse("$it was sent: $sent", sent.contains(it)) }
        assertEquals(Telemetry.ANONYMOUS_USER, Telemetry.anonymize(fullEvent()).user?.id)
    }

    @Test
    fun aReportSaysNothingAboutHealthDataOrItsPermissions() {
        val sent = json(Telemetry.anonymize(fullEvent()))
        listOf("7646", "READ_VO2_MAX", "granted", "opened-insights", "SomeScreen", "something_new").forEach {
            assertFalse("$it was sent: $sent", sent.contains(it))
        }
    }

    @Test
    fun aReportStillSaysWhatFailedAndOnWhat() {
        val event = Telemetry.anonymize(fullEvent())
        assertEquals("Pixel 9", event.contexts.device?.model)
        assertEquals("da_DK", event.contexts.device?.locale)
        assertEquals("16", event.contexts.operatingSystem?.version)
        assertEquals("1.0", event.contexts.app?.appVersion)
        val error = event.exceptions!!.single()
        assertEquals("IllegalArgumentException", error.type)
        assertEquals("count must not be more than #, currently #", error.value)
        val frame = error.stacktrace!!.frames!!.single()
        assertEquals("refresh", frame.function)
        assertEquals("base.apk", frame.getPackage())
    }

    @Test
    fun anErrorsTextLosesEveryNumber() {
        assertEquals("at #-#-#T#:#: #.# km", Telemetry.withoutNumbers("at 2026-12-30T07:15: 5.7 km"))
        // Arabic digits, as String.format writes them in some languages.
        assertEquals("# steps", Telemetry.withoutNumbers("٧٦٤٦ steps"))
        assertEquals("no numbers", Telemetry.withoutNumbers("no numbers"))
    }

    @Test
    fun aCountCarriesOnlyWhatIsAllowed() {
        val metric = SentryMetricsEvent(SentryId(), 1.0, "screen.opened", "counter", 1.0)
        metric.attributes = (Telemetry.allowedMetricAttributes + setOf("user.id", "user.email", "server.address", "steps"))
            .associateWith { SentryLogEventAttributeValue("string", "x") }.toMutableMap()
        assertEquals(Telemetry.allowedMetricAttributes, Telemetry.anonymize(metric).attributes?.keys)
    }

    @Test
    fun theScreensACountMayNameAreAFixedList() {
        assertEquals(listOf("today", "insights", "settings", "coach", "paywall"), Telemetry.Screen.entries.map { it.value })
    }

    @Test
    fun theInstallationIdIsTheSharedUser() {
        val file = File(folder.root, "INSTALLATION")
        Telemetry.pinInstallationId(file)
        assertEquals(Telemetry.ANONYMOUS_USER, file.readText())
        file.writeText("0123456789abcdef0123456789abcdef")
        Telemetry.pinInstallationId(file)
        assertEquals(Telemetry.ANONYMOUS_USER, file.readText())
    }

    @Test
    fun aReportWithNothingInItIsLeftStanding() {
        val event = Telemetry.anonymize(SentryEvent())
        assertEquals(Telemetry.ANONYMOUS_USER, event.user?.id)
        assertNull(event.contexts.device)
        assertTrue(event.breadcrumbs.isNullOrEmpty())
    }

    /** Google's billing library would log to Google through the first, and never calls the second. */
    @Test
    fun googlesOwnLoggingStaysOutOfTheApp() {
        for (name in listOf(
            "com.google.android.datatransport.runtime.TransportRuntime",
            "com.google.android.datatransport.cct.CctBackendFactory",
            "com.google.android.gms.location.LocationServices",
        )) {
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name, false, javaClass.classLoader) }
        }
        // The library itself is there, so the names above aren't missing by accident.
        Class.forName("com.android.billingclient.api.BillingClient", false, javaClass.classLoader)
    }
}
