package com.iamjarl.walkful

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActivityIntensityRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.iamjarl.walkful.core.DayStat
import com.iamjarl.walkful.core.Insights
import com.iamjarl.walkful.core.TimeOfDay
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads steps and activity from Health Connect. Read only: Walkful never writes to Health Connect
 * (a debug build can write sample steps to the emulator, src/debug/SampleSteps.kt). Everything read
 * stays on the phone. Nothing read here, or worked out from it, may go into a crash report or a
 * count (AGENTS.md).
 *
 * Totals come from Health Connect's aggregates, which drop steps and distance that two apps both
 * wrote, by the source priority the person sets (as HealthKit's cumulative sums do on iOS, #53).
 */
class Health(private val context: Context) {

    enum class Availability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

    /** Off the main thread, as the reads below: it asks the package manager before it answers. */
    suspend fun availability(): Availability = io {
        val status = HealthConnectClient.getSdkStatus(context)
        if (status == HealthConnectClient.SDK_AVAILABLE) {
            Availability.AVAILABLE
        } else if (status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) {
            Availability.NEEDS_UPDATE
        } else {
            Availability.UNAVAILABLE
        }
    }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    /** The client, for the debug build's sample writer. */
    val healthConnect: HealthConnectClient get() = client

    private fun available(feature: Int): Boolean =
        client.features.getFeatureStatus(feature) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    /** Active minutes need Health Connect's activity intensity type, which not every phone has yet. */
    val hasActivityIntensity: Boolean get() = available(HealthConnectFeatures.FEATURE_ACTIVITY_INTENSITY)

    /** Reading more than 30 days before the first grant needs the history permission. */
    private val hasHistoryFeature: Boolean get() = available(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)

    /**
     * The widgets' refresh and the move reminders read while Walkful isn't open, which needs the
     * background permission, and that needs a Health Connect new enough to have it.
     */
    private val hasBackgroundFeature: Boolean get() = available(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)

    /** Whether this phone's Health Connect can let Walkful read while it is closed. */
    suspend fun canReadInBackground(): Boolean = io { hasBackgroundFeature }

    /**
     * What Walkful asks for. Each one is declared in the manifest and justified in Play's Health
     * apps declaration, so the list holds only what a feature reads.
     */
    fun permissions(): Set<String> = buildSet {
        add(STEPS)
        add(HealthPermission.getReadPermission(DistanceRecord::class))
        add(HealthPermission.getReadPermission(FloorsClimbedRecord::class))
        if (hasActivityIntensity) add(HealthPermission.getReadPermission(ActivityIntensityRecord::class))
        add(RESTING_HEART_RATE)
        add(VO2_MAX)
        if (hasHistoryFeature) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
        if (hasBackgroundFeature) add(BACKGROUND)
    }

    // Health Connect's calls run off the main thread: some ask the system synchronously before they
    // suspend (the granted permissions ask the package manager), and a busy system then holds the
    // screen still long enough for an ANR. That happened at launch on a loaded emulator.
    suspend fun granted(): Set<String> = io { client.permissionController.getGrantedPermissions() }

    /** Whether Health Connect is there but doesn't let Walkful read steps. */
    suspend fun stepsNotAllowed(): Boolean = availability() == Availability.AVAILABLE && STEPS !in granted()

    /** Today's figures. A figure is null when its permission isn't granted or no app wrote it today. */
    data class Today(
        val steps: Int,
        val distanceMeters: Double?,
        val floors: Int?,
        val activeMinutes: Int?,
    )

    suspend fun today(granted: Set<String>, now: LocalDateTime = LocalDateTime.now()): Today = io {
        val metrics = buildSet {
            add(StepsRecord.COUNT_TOTAL)
            if (DISTANCE in granted) add(DistanceRecord.DISTANCE_TOTAL)
            if (FLOORS in granted) add(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)
            if (INTENSITY in granted && hasActivityIntensity) add(ActivityIntensityRecord.DURATION_TOTAL)
        }
        val result = client.aggregate(
            AggregateRequest(metrics, TimeRangeFilter.between(now.toLocalDate().atStartOfDay(), now)),
        )
        return@io Today(
            steps = (result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt(),
            distanceMeters = result[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
            floors = result[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL]?.toInt(),
            activeMinutes = result[ActivityIntensityRecord.DURATION_TOTAL]?.toMinutes()?.toInt(),
        )
    }

    /** The steps from [start] to [end], for the move reminders' look at the last hour. */
    suspend fun steps(start: Instant, end: Instant): Int = io {
        val result = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end)))
        (result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
    }

    /** Which of today's optional figures any app has written in the last 30 days, so Today can hide the rest. */
    data class Sources(val distance: Boolean, val floors: Boolean, val activeMinutes: Boolean)

    suspend fun sources(granted: Set<String>, today: LocalDate = LocalDate.now()): Sources = io {
        val metrics = buildSet {
            if (DISTANCE in granted) add(DistanceRecord.DISTANCE_TOTAL)
            if (FLOORS in granted) add(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)
            if (INTENSITY in granted && hasActivityIntensity) add(ActivityIntensityRecord.DURATION_TOTAL)
        }
        if (metrics.isEmpty()) return@io Sources(distance = false, floors = false, activeMinutes = false)
        val result = client.aggregate(
            AggregateRequest(
                metrics,
                TimeRangeFilter.between(today.minusDays(30).atStartOfDay(), today.plusDays(1).atStartOfDay()),
            ),
        )
        return@io Sources(
            distance = DistanceRecord.DISTANCE_TOTAL in result,
            floors = FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL in result,
            activeMinutes = ActivityIntensityRecord.DURATION_TOTAL in result,
        )
    }

    /**
     * Steps per calendar day from [from] to today, every day present (0 where no app wrote steps), as
     * the iOS app's daily history is. Health Connect leaves empty days out of its buckets.
     */
    suspend fun dailySteps(from: LocalDate, now: LocalDateTime = LocalDateTime.now()): List<DayStat> = io {
        val buckets = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), now),
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        val byDay = buckets.associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt() }
        val today = now.toLocalDate()
        return@io generateSequence(from) { it.plusDays(1) }
            .takeWhile { !it.isAfter(today) }
            .map { DayStat(it, byDay[it] ?: 0) }
            .toList()
    }

    /**
     * Insights' slower figures, as the iOS app's loadDetailMetrics. Each is null when its permission
     * isn't granted or no app has written it, and Insights then leaves its card out.
     */
    data class Detail(
        val lifetimeDistanceMeters: Double?,
        val bestTime: TimeOfDay?,
        /** Active minutes in each of the last four ISO weeks, oldest first. */
        val activeMinutesByWeek: List<Int>?,
        val restingHeartRate: Int?,
        val vo2Max: Double?,
        val mostFloorsInADay: Int?,
    )

    suspend fun detail(granted: Set<String>, now: LocalDateTime = LocalDateTime.now()): Detail = io {
        val today = now.toLocalDate()
        return@io Detail(
            lifetimeDistanceMeters = orNull(DISTANCE in granted) { lifetimeDistance(now) },
            bestTime = orNull(STEPS in granted) { bestTimeOfDay(now) },
            activeMinutesByWeek = orNull(INTENSITY in granted && hasActivityIntensity) { activeMinutesByWeek(now) },
            restingHeartRate = orNull(RESTING_HEART_RATE in granted) { restingHeartRate(today, now) },
            vo2Max = orNull(VO2_MAX in granted) { vo2Max(now) },
            mostFloorsInADay = orNull(FLOORS in granted) { mostFloorsInADay(today, now) },
        )
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    /** One figure: null without its permission, and null if its read fails, so the others still show. */
    private suspend fun <T> orNull(allowed: Boolean, read: suspend () -> T?): T? {
        if (!allowed) return null
        return try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** All the distance Health Connect holds. With the history permission that is everything. */
    private suspend fun lifetimeDistance(now: LocalDateTime): Double? =
        client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), TimeRangeFilter.before(now)))[
            DistanceRecord.DISTANCE_TOTAL
        ]?.inMeters

    /** The part of the day with the most steps over the last 14 days, from steps per hour. */
    private suspend fun bestTimeOfDay(now: LocalDateTime): TimeOfDay? {
        val zone = ZoneId.systemDefault()
        val start = now.toLocalDate().minusDays(14).atStartOfDay(zone).toInstant()
        val buckets = client.aggregateGroupByDuration(
            AggregateGroupByDurationRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, now.atZone(zone).toInstant()),
                timeRangeSlicer = Duration.ofHours(1),
            ),
        )
        val byHour = buckets.groupBy({ it.startTime.atZone(zone).hour }, { it.result[StepsRecord.COUNT_TOTAL] ?: 0L })
            .mapValues { it.value.sum() }
        return TimeOfDay.best(byHour)
    }

    private suspend fun activeMinutesByWeek(now: LocalDateTime): List<Int> {
        val today = now.toLocalDate()
        val from = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(3)
        val buckets = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(ActivityIntensityRecord.DURATION_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), now),
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        val byDay = buckets.associate {
            it.startTime.toLocalDate() to (it.result[ActivityIntensityRecord.DURATION_TOTAL]?.toMinutes() ?: 0L).toInt()
        }
        return Insights.weekTotals(byDay, weeks = 4, today = today)
    }

    /** The average resting heart rate over the last 7 days. */
    private suspend fun restingHeartRate(today: LocalDate, now: LocalDateTime): Int? =
        client.aggregate(
            AggregateRequest(setOf(RestingHeartRateRecord.BPM_AVG), TimeRangeFilter.between(today.minusDays(7).atStartOfDay(), now)),
        )[RestingHeartRateRecord.BPM_AVG]?.toInt()?.takeIf { it > 0 }

    /** The average VO2max over the last 90 days. Health Connect has no aggregate for it, so it reads the records. */
    private suspend fun vo2Max(now: LocalDateTime): Double? {
        val values = mutableListOf<Double>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = Vo2MaxRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(now.minusDays(90), now),
                    pageToken = pageToken,
                ),
            )
            values += response.records.map { it.vo2MillilitersPerMinuteKilogram }
            pageToken = response.pageToken
        } while (pageToken != null)
        return values.takeIf { it.isNotEmpty() }?.average()
    }

    /** The most floors in one day over the last 371 days, as on iOS. Null when no app wrote any. */
    private suspend fun mostFloorsInADay(today: LocalDate, now: LocalDateTime): Int? {
        val buckets = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(today.minusDays(371).atStartOfDay(), now),
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        return buckets.mapNotNull { it.result[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL] }.maxOrNull()?.toInt()
    }

    companion object {
        val STEPS = HealthPermission.getReadPermission(StepsRecord::class)
        val DISTANCE = HealthPermission.getReadPermission(DistanceRecord::class)
        val FLOORS = HealthPermission.getReadPermission(FloorsClimbedRecord::class)
        val INTENSITY = HealthPermission.getReadPermission(ActivityIntensityRecord::class)
        val RESTING_HEART_RATE = HealthPermission.getReadPermission(RestingHeartRateRecord::class)
        val VO2_MAX = HealthPermission.getReadPermission(Vo2MaxRecord::class)
        const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
    }
}
