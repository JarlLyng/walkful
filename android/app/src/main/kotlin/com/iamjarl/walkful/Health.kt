package com.iamjarl.walkful

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActivityIntensityRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.iamjarl.walkful.core.DayStat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period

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

    fun availability(): Availability {
        val status = HealthConnectClient.getSdkStatus(context)
        return if (status == HealthConnectClient.SDK_AVAILABLE) {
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
     * What Walkful asks for. Each one is declared in the manifest and justified in Play's Health
     * apps declaration, so the list holds only what a feature reads.
     */
    fun permissions(): Set<String> = buildSet {
        add(STEPS)
        add(HealthPermission.getReadPermission(DistanceRecord::class))
        add(HealthPermission.getReadPermission(FloorsClimbedRecord::class))
        if (hasActivityIntensity) add(HealthPermission.getReadPermission(ActivityIntensityRecord::class))
        if (hasHistoryFeature) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
    }

    suspend fun granted(): Set<String> = client.permissionController.getGrantedPermissions()

    /** Today's figures. A figure is null when its permission isn't granted or no app wrote it today. */
    data class Today(
        val steps: Int,
        val distanceMeters: Double?,
        val floors: Int?,
        val activeMinutes: Int?,
    )

    suspend fun today(granted: Set<String>, now: LocalDateTime = LocalDateTime.now()): Today {
        val metrics = buildSet {
            add(StepsRecord.COUNT_TOTAL)
            if (DISTANCE in granted) add(DistanceRecord.DISTANCE_TOTAL)
            if (FLOORS in granted) add(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)
            if (INTENSITY in granted && hasActivityIntensity) add(ActivityIntensityRecord.DURATION_TOTAL)
        }
        val result = client.aggregate(
            AggregateRequest(metrics, TimeRangeFilter.between(now.toLocalDate().atStartOfDay(), now)),
        )
        return Today(
            steps = (result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt(),
            distanceMeters = result[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
            floors = result[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL]?.toInt(),
            activeMinutes = result[ActivityIntensityRecord.DURATION_TOTAL]?.toMinutes()?.toInt(),
        )
    }

    /** Which of today's optional figures any app has written in the last 30 days, so Today can hide the rest. */
    data class Sources(val distance: Boolean, val floors: Boolean, val activeMinutes: Boolean)

    suspend fun sources(granted: Set<String>, today: LocalDate = LocalDate.now()): Sources {
        val metrics = buildSet {
            if (DISTANCE in granted) add(DistanceRecord.DISTANCE_TOTAL)
            if (FLOORS in granted) add(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)
            if (INTENSITY in granted && hasActivityIntensity) add(ActivityIntensityRecord.DURATION_TOTAL)
        }
        if (metrics.isEmpty()) return Sources(distance = false, floors = false, activeMinutes = false)
        val result = client.aggregate(
            AggregateRequest(
                metrics,
                TimeRangeFilter.between(today.minusDays(30).atStartOfDay(), today.plusDays(1).atStartOfDay()),
            ),
        )
        return Sources(
            distance = DistanceRecord.DISTANCE_TOTAL in result,
            floors = FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL in result,
            activeMinutes = ActivityIntensityRecord.DURATION_TOTAL in result,
        )
    }

    /**
     * Steps per calendar day from [from] to today, every day present (0 where no app wrote steps), as
     * the iOS app's daily history is. Health Connect leaves empty days out of its buckets.
     */
    suspend fun dailySteps(from: LocalDate, now: LocalDateTime = LocalDateTime.now()): List<DayStat> {
        val buckets = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), now),
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        val byDay = buckets.associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt() }
        val today = now.toLocalDate()
        return generateSequence(from) { it.plusDays(1) }
            .takeWhile { !it.isAfter(today) }
            .map { DayStat(it, byDay[it] ?: 0) }
            .toList()
    }

    companion object {
        val STEPS = HealthPermission.getReadPermission(StepsRecord::class)
        val DISTANCE = HealthPermission.getReadPermission(DistanceRecord::class)
        val FLOORS = HealthPermission.getReadPermission(FloorsClimbedRecord::class)
        val INTENSITY = HealthPermission.getReadPermission(ActivityIntensityRecord::class)
    }
}
