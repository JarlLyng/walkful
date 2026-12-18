package com.iamjarl.walkful.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {

    // A Wednesday.
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun bestTimeOfDayBucketsHoursAsIOS() {
        assertEquals(TimeOfDay.NIGHT, TimeOfDay.of(4))
        assertEquals(TimeOfDay.MORNING, TimeOfDay.of(5))
        assertEquals(TimeOfDay.MORNING, TimeOfDay.of(11))
        assertEquals(TimeOfDay.AFTERNOON, TimeOfDay.of(12))
        assertEquals(TimeOfDay.AFTERNOON, TimeOfDay.of(16))
        assertEquals(TimeOfDay.EVENING, TimeOfDay.of(17))
        assertEquals(TimeOfDay.EVENING, TimeOfDay.of(21))
        assertEquals(TimeOfDay.NIGHT, TimeOfDay.of(22))
    }

    @Test fun bestTimeOfDaySumsThePartsOfTheDay() {
        // Two morning hours outweigh the single biggest hour, in the evening.
        val steps = mapOf(7 to 2_000L, 8 to 2_000L, 18 to 3_000L)
        assertEquals(TimeOfDay.MORNING, TimeOfDay.best(steps))
    }

    @Test fun bestTimeOfDayIsNullWithoutSteps() {
        assertNull(TimeOfDay.best(emptyMap()))
        assertNull(TimeOfDay.best(mapOf(9 to 0L)))
    }

    @Test fun bestTimeOfDayTieGoesToTheEarlierPart() {
        assertEquals(TimeOfDay.MORNING, TimeOfDay.best(mapOf(9 to 100L, 13 to 100L)))
    }

    @Test fun weekTotalsAreISOWeeksOldestFirst() {
        val byDay = mapOf(
            today to 30, // this week (Monday 14 December)
            today.minusDays(2) to 10, // Monday, this week
            today.minusDays(3) to 5, // Sunday, last week
            today.minusWeeks(3) to 7, // three weeks back
            today.minusWeeks(4) to 99, // too old for four weeks
        )
        assertEquals(listOf(7, 0, 5, 40), Insights.weekTotals(byDay, weeks = 4, today = today))
    }

    @Test fun monthChangeRoundsAndKnowsItsDirection() {
        assertEquals(Insights.Change(up = true, percent = 13), Insights.monthChange(113_000, 100_000))
        assertEquals(Insights.Change(up = false, percent = 25), Insights.monthChange(75_000, 100_000))
        assertEquals(Insights.Change(up = true, percent = 0), Insights.monthChange(100_000, 100_000))
        assertNull(Insights.monthChange(50_000, 0))
    }

    @Test fun marathonsRound() {
        assertEquals(0, Insights.marathons(20.0))
        assertEquals(1, Insights.marathons(42.195))
        assertEquals(51, Insights.marathons(2_140.0))
    }

    @Test fun sampleYearIsAYearUpToToday() {
        val year = Insights.sampleYear(today)
        assertEquals(365, year.size)
        assertEquals(today, year.last().date)
        assertEquals(today.minusDays(364), year.first().date)
        assertTrue(year.all { it.steps >= 800 })
        // The weekly shape keeps the last six weeks at the default goal, so the preview shows a streak.
        assertTrue(StepHistory(year, today).currentStreak(7_000) >= 30)
    }
}
