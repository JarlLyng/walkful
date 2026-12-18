package com.iamjarl.walkful.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** One calendar day's step total, by the phone's own time zone. */
data class DayStat(val date: LocalDate, val steps: Int)

/**
 * A daily step history and what Walkful works out from it. The same rules as the iOS app's
 * HealthKitService, checked by the same test cases (Tests/HealthStatsTests.swift):
 *
 * - Weeks are ISO weeks, Monday first.
 * - The current streak is gentle: a today that hasn't reached the goal yet doesn't break it.
 * - The recent average leaves today out, so a half-finished day can't drag it down.
 *
 * [days] may have gaps; a missing day counts as 0 steps, as an empty day does on iOS.
 */
class StepHistory(days: List<DayStat>, val today: LocalDate) {

    /** Every day once, oldest first. The first entry for a date wins, as on iOS. */
    val days: List<DayStat> = days.distinctBy { it.date }.sortedBy { it.date }

    private val byDay: Map<LocalDate, Int> = this.days.associate { it.date to it.steps }

    private fun steps(on: LocalDate): Int? = byDay[on]

    /** Days in a row at or above [goal], counted back from today, or from yesterday while today is short. */
    fun currentStreak(goal: Int): Int {
        var day = today
        if ((steps(day) ?: 0) < goal) day = day.minusDays(1)
        var streak = 0
        while (true) {
            val s = steps(day) ?: break
            if (s < goal) break
            streak += 1
            day = day.minusDays(1)
        }
        return streak
    }

    /** The longest run of days at or above [goal] in the history. */
    fun longestStreak(goal: Int): Int {
        var best = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in days) {
            // A gap between two recorded days is a day without steps, so it ends the run.
            if (previous != null && ChronoUnit.DAYS.between(previous, day.date) > 1) run = 0
            if (day.steps >= goal) {
                run += 1
                best = maxOf(best, run)
            } else {
                run = 0
            }
            previous = day.date
        }
        return best
    }

    /** The last [n] days in the history, oldest first. */
    fun recentDays(n: Int): List<DayStat> = days.takeLast(n)

    fun daysAtGoal(lastDays: Int, goal: Int): Int = recentDays(lastDays).count { it.steps >= goal }

    /** The average of the [n] days before today, today left out. 0 without history. */
    fun recentAverage(n: Int): Int {
        val prior = days.filter { it.date < today }.takeLast(n)
        if (prior.isEmpty()) return 0
        return prior.sumOf { it.steps } / prior.size
    }

    /** Monday of the ISO week that holds [date]. */
    fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** This week's days so far, Monday to today, with 0 for a day without steps. */
    val weekDays: List<DayStat>
        get() {
            val start = weekStart(today)
            return (0..ChronoUnit.DAYS.between(start, today)).map { offset ->
                val date = start.plusDays(offset)
                DayStat(date, steps(date) ?: 0)
            }
        }

    private fun weekTotal(start: LocalDate): Int =
        days.filter { weekStart(it.date) == start }.sumOf { it.steps }

    val thisWeekTotal: Int get() = weekTotal(weekStart(today))

    val lastWeekTotal: Int get() = weekTotal(weekStart(today).minusWeeks(1))

    val bestWeekTotal: Int
        get() = days.groupBy { weekStart(it.date) }.values.maxOfOrNull { week -> week.sumOf { it.steps } } ?: 0

    /** The average per day over this week's days so far, today included, as on iOS. */
    val weekAveragePerDay: Int
        get() {
            val week = weekDays
            return if (week.isEmpty()) 0 else week.sumOf { it.steps } / week.size
        }

    /** The weekday with the lowest average, or null without history. */
    fun weakestWeekday(): DayOfWeek? =
        days.groupBy { it.date.dayOfWeek }
            .minByOrNull { (_, list) -> list.sumOf { it.steps }.toDouble() / list.size }
            ?.key

    /** Step totals for the last [months] calendar months, oldest first, with 0 for an empty month (#89). */
    fun monthlyTotals(months: Int = 12): List<Int> {
        val byMonth = days.groupBy { YearMonth.from(it.date) }.mapValues { (_, list) -> list.sumOf { it.steps } }
        val thisMonth = YearMonth.from(today)
        return (months - 1 downTo 0).map { offset -> byMonth[thisMonth.minusMonths(offset.toLong())] ?: 0 }
    }

    companion object {
        /**
         * The next daily goal when the adaptive goal is on. It only goes up, by 500 steps, and only
         * when the recent average is at least 110% of the goal. Capped so it never runs away.
         */
        fun adaptedGoal(current: Int, recentAverage: Int, cap: Int = 12_000): Int {
            if (current >= cap) return current
            if (recentAverage < (current * 1.1).toInt()) return current
            return minOf(cap, current + 500)
        }
    }
}
