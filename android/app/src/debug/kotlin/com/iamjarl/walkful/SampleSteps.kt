package com.iamjarl.walkful

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActivityIntensityRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * Debug builds only: writes five weeks of made-up walks to Health Connect, so Today can be checked
 * on an emulator, which has no steps of its own. The write permissions are in src/debug's manifest
 * only; a store build has neither them nor this code. Each record has a fixed client ID, so writing
 * again replaces the sample instead of adding to it.
 */
object SampleSteps {
    const val AVAILABLE = true

    fun permissions(health: Health): Set<String> = buildSet {
        add(HealthPermission.getWritePermission(StepsRecord::class))
        add(HealthPermission.getWritePermission(DistanceRecord::class))
        add(HealthPermission.getWritePermission(FloorsClimbedRecord::class))
        if (health.hasActivityIntensity) add(HealthPermission.getWritePermission(ActivityIntensityRecord::class))
    }

    suspend fun write(health: Health, days: Int = 35) {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val today = now.toLocalDate()
        val records = mutableListOf<Record>()
        for (back in days - 1 downTo 0) {
            val date = today.minusDays(back.toLong())
            val random = Random(date.toEpochDay())
            // Most days between 4,000 and 11,000 steps, so some reach the goal and some don't.
            val total = 4_000 + random.nextInt(7_000)
            walks(date, zone).forEachIndexed { i, (start, minutes) ->
                val end = start.plusMinutes(minutes.toLong())
                if (end.isAfter(now)) return@forEachIndexed
                val steps = (total * WALK_SHARE[i]).toLong()
                val offset = start.offset
                val id = "sample-$date-$i"
                records += StepsRecord(start.toInstant(), offset, end.toInstant(), offset, steps, Metadata.manualEntry("$id-steps", 1))
                records += DistanceRecord(start.toInstant(), offset, end.toInstant(), offset, Length.meters(steps * 0.75), Metadata.manualEntry("$id-distance", 1))
                if (i == 1) {
                    records += FloorsClimbedRecord(start.toInstant(), offset, end.toInstant(), offset, (2 + random.nextInt(8)).toDouble(), Metadata.manualEntry("$id-floors", 1))
                }
                if (health.hasActivityIntensity && i != 1) {
                    records += ActivityIntensityRecord(
                        start.toInstant(), offset, start.plusMinutes(minutes / 2L).toInstant(), offset,
                        Metadata.manualEntry("$id-intensity", 1),
                        ActivityIntensityRecord.ACTIVITY_INTENSITY_TYPE_MODERATE,
                    )
                }
            }
        }
        records.chunked(500).forEach { health.healthConnect.insertRecords(it) }
    }

    /** Three walks a day: morning, lunch and evening, with their share of the day's steps. */
    private val WALK_SHARE = listOf(0.3, 0.25, 0.45)

    private fun walks(date: LocalDate, zone: ZoneId) = listOf(
        date.atTime(8, 0).atZone(zone) to 30,
        date.atTime(12, 30).atZone(zone) to 20,
        date.atTime(18, 0).atZone(zone) to 45,
    )
}
