package com.iamjarl.walkful.core

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The iOS app's Tests/HealthStatsTests.swift, case for case, plus the week figures Today shows.
 * Each iOS test name is kept in the function name so the two can be read side by side.
 */
class StepHistoryTest {

    // A Wednesday, so "this week" has days before and after it in the same ISO week.
    private val today = LocalDate.of(2026, 12, 16)

    /** A day [offset] days from today (0 = today, -1 = yesterday). */
    private fun day(offset: Long, steps: Int) = DayStat(today.plusDays(offset), steps)

    private fun history(vararg days: DayStat) = StepHistory(days.toList(), today)

    @Test fun testLongestStreak() {
        // goal 7,000: met, met, missed, met, met, so the longest run is 2
        val h = history(day(-4, 8_000), day(-3, 7_500), day(-2, 3_000), day(-1, 9_000), day(0, 9_000))
        assertEquals(2, h.longestStreak(7_000))
    }

    @Test fun testLongestStreakAllMissed() {
        val h = history(day(-2, 1_000), day(-1, 2_000), day(0, 3_000))
        assertEquals(0, h.longestStreak(7_000))
    }

    @Test fun testCurrentStreakCountsTodayWhenMet() {
        val h = history(day(-2, 8_000), day(-1, 8_000), day(0, 8_000))
        assertEquals(3, h.currentStreak(7_000))
    }

    @Test fun testCurrentStreakIsGentleWhenTodayNotMetYet() {
        // Today is below the goal but not over, so the streak counts the days before it.
        val h = history(day(-2, 8_000), day(-1, 8_000), day(0, 1_000))
        assertEquals(2, h.currentStreak(7_000))
    }

    @Test fun testDaysAtGoal() {
        val h = history(day(-2, 8_000), day(-1, 4_000), day(0, 9_000))
        assertEquals(2, h.daysAtGoal(lastDays = 3, goal = 7_000))
    }

    @Test fun testRecentDaysReturnsSuffixAscending() {
        val h = history(day(-3, 10), day(-2, 20), day(-1, 30), day(0, 40))
        assertEquals(listOf(30, 40), h.recentDays(2).map { it.steps })
    }

    @Test fun testWeakestWeekday() {
        // 28 days where every Wednesday is low: Wednesday is the weakest.
        val days = (-27L..0L).map { off ->
            val date = today.plusDays(off)
            DayStat(date, if (date.dayOfWeek == DayOfWeek.WEDNESDAY) 1_000 else 9_000)
        }
        assertEquals(DayOfWeek.WEDNESDAY, StepHistory(days, today).weakestWeekday())
    }

    @Test fun testWeakestWeekdayWithoutHistory() {
        assertNull(history().weakestWeekday())
    }

    @Test fun testAdaptedGoalRaisesWhenAverageBeatsGoal() {
        // 8,000 average against a 7,000 goal: 8,000 is at least 7,700, so up by 500.
        assertEquals(7_500, StepHistory.adaptedGoal(current = 7_000, recentAverage = 8_000))
    }

    @Test fun testAdaptedGoalHoldsWhenAverageOnlySlightlyAbove() {
        // 7,200 is under 110% of 7,000 (7,700), so no change.
        assertEquals(7_000, StepHistory.adaptedGoal(current = 7_000, recentAverage = 7_200))
    }

    @Test fun testAdaptedGoalRespectsCap() {
        assertEquals(12_000, StepHistory.adaptedGoal(current = 12_000, recentAverage = 20_000))
    }

    @Test fun testRecentAverageExcludesToday() {
        // Today is huge but partial, so it is left out: the average of the two days before is 6,000.
        val h = history(day(-2, 5_000), day(-1, 7_000), day(0, 50_000))
        assertEquals(6_000, h.recentAverage(14))
    }

    @Test fun testMonthlyTotalsSumsRecentSteps() {
        val h = history(day(-1, 5_000), day(0, 6_000))
        assertEquals(11_000, h.monthlyTotals(12).sum())
    }

    @Test fun testMonthlyTotalsAlwaysReturnsRequestedCount() {
        assertEquals(12, history(day(0, 6_000)).monthlyTotals(12).size)
    }

    @Test fun testMonthlyTotalsKeepsEmptyMonthsAsZero() {
        // Steps two months ago and this month, nothing between: the gap month is 0 (#89).
        val thisMonth = today.withDayOfMonth(1)
        val h = history(DayStat(thisMonth.minusMonths(2), 100_000), DayStat(thisMonth, 50_000))
        assertEquals(listOf(100_000, 0, 50_000), h.monthlyTotals(3))
    }

    // Today's week figures. Not in HealthStatsTests, but the same rules as HealthKitService.

    @Test fun weekStartsOnMonday() {
        assertEquals(LocalDate.of(2026, 12, 14), history().weekStart(today))
        assertEquals(LocalDate.of(2026, 12, 14), history().weekStart(LocalDate.of(2026, 12, 20)))
    }

    @Test fun weekDaysRunFromMondayToTodayWithZeroForEmptyDays() {
        val h = history(day(-2, 4_000), day(0, 2_000)) // Monday and Wednesday
        assertEquals(listOf(4_000, 0, 2_000), h.weekDays.map { it.steps })
    }

    @Test fun weekTotalsAndAverage() {
        val h = history(day(-9, 10_000), day(-8, 10_000), day(-2, 4_000), day(-1, 5_000), day(0, 3_000))
        assertEquals(12_000, h.thisWeekTotal)
        assertEquals(20_000, h.lastWeekTotal)
        assertEquals(20_000, h.bestWeekTotal)
        assertEquals(4_000, h.weekAveragePerDay)
    }

    @Test fun aMissingDayEndsAStreak() {
        // Days -3 and -1 at goal, nothing recorded for -2: neither streak spans the gap.
        val h = history(day(-3, 9_000), day(-1, 9_000), day(0, 9_000))
        assertEquals(2, h.currentStreak(7_000))
        assertEquals(2, h.longestStreak(7_000))
    }
}
