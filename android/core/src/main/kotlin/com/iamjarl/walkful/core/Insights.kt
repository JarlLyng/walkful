package com.iamjarl.walkful.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** The step figures Insights shows, worked out as the iOS app's HealthKitService does. */
object Insights {

    /**
     * Values per day summed into the last [weeks] ISO weeks, Monday first, oldest first, with 0
     * for a week without any. iOS uses it for brisk minutes over the last four weeks.
     */
    fun weekTotals(byDay: Map<LocalDate, Int>, weeks: Int, today: LocalDate): List<Int> {
        val history = StepHistory(emptyList(), today)
        val thisWeek = history.weekStart(today)
        val totals = byDay.entries.groupBy({ history.weekStart(it.key) }, { it.value }).mapValues { it.value.sum() }
        return (weeks - 1 downTo 0).map { totals[thisWeek.minusWeeks(it.toLong())] ?: 0 }
    }

    /** The change from last month to this, as a whole percentage either way, or null without last month. */
    fun monthChange(thisMonth: Int, lastMonth: Int): Change? {
        if (lastMonth <= 0) return null
        val diff = thisMonth - lastMonth
        val percent = (abs(diff).toDouble() / lastMonth * 100).roundToInt()
        return Change(up = diff >= 0, percent = percent)
    }

    data class Change(val up: Boolean, val percent: Int)

    /** Whole marathons in a distance, rounded as on iOS. */
    fun marathons(km: Double): Int = (km / 42.195).roundToInt()

    /**
     * A year of made-up daily steps for the locked Insights preview, which says it is an example.
     * The same curve as the iOS app's fillWithSampleData: a slow trend, a weekly shape that stays
     * above the default goal, and dips in the older part for texture in the heatmap.
     */
    fun sampleYear(today: LocalDate): List<DayStat> {
        val weekShape = doubleArrayOf(1.32, 1.09, 1.58, 1.16, 1.40, 1.09, 1.24)
        return (364 downTo 0).map { back ->
            val x = (364 - back).toDouble()
            val base = 7_600 + 700 * sin(x / 40.0) + 300 * sin(x / 11.0)
            var steps = base * weekShape[(x % 7).toInt()]
            if (back > 45 && (x % 8).toInt() == 3) steps *= 0.5
            DayStat(today.minusDays(back.toLong()), maxOf(800, steps.toInt()))
        }
    }
}
