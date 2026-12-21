package com.iamjarl.walkful.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of the iOS app's DailySnapshotTests, plus the widgets' week. */
class WidgetSnapshotTest {
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun isFromTodayForSameDay() {
        assertTrue(WidgetSnapshot(steps = 5_000, goal = 7_000, date = today).isFromToday(today))
    }

    @Test
    fun aSnapshotFromYesterdayShowsNoStepsToday() {
        val snapshot = WidgetSnapshot(steps = 9_999, goal = 7_000, date = today.minusDays(1))
        assertFalse(snapshot.isFromToday(today))
        assertEquals(0, snapshot.stepsOn(today))
        assertEquals(0.0, snapshot.progressOn(today), 0.0001)
    }

    @Test
    fun progressClampsToOne() {
        assertEquals(1.0, WidgetSnapshot(steps = 14_000, goal = 7_000, date = today).progress, 0.0001)
    }

    @Test
    fun progressZeroWhenGoalZero() {
        assertEquals(0.0, WidgetSnapshot(steps = 5_000, goal = 0, date = today).progress, 0.0001)
    }

    @Test
    fun aLineWithoutAWeekReadsAsAnEmptyWeek() {
        val snapshot = WidgetSnapshot.decode("2026-12-21;4200;7000")!!
        assertEquals(4_200, snapshot.steps)
        assertEquals(7_000, snapshot.goal)
        assertEquals(emptyList<Int>(), snapshot.week)
    }

    @Test
    fun encodingKeepsTheWeek() {
        val snapshot = WidgetSnapshot(steps = 6_100, goal = 7_000, date = today, week = listOf(1, 2, 3, 4, 5, 6, 7))
        assertEquals(snapshot, WidgetSnapshot.decode(snapshot.encode()))
        val noWeek = WidgetSnapshot(steps = 0, goal = 7_000, date = today)
        assertEquals(noWeek, WidgetSnapshot.decode(noWeek.encode()))
    }

    @Test
    fun anythingElseIsNoSnapshot() {
        assertNull(WidgetSnapshot.decode(null))
        assertNull(WidgetSnapshot.decode(""))
        assertNull(WidgetSnapshot.decode("2026-12-21;many;7000"))
        assertNull(WidgetSnapshot.decode("yesterday;100;7000"))
    }

    @Test
    fun theWeekEndsOnTheSnapshotsDay() {
        val snapshot = WidgetSnapshot(steps = 0, goal = 7_000, date = today, week = listOf(7, 6, 5, 4, 3, 2, 1))
        assertEquals(today.minusDays(6), snapshot.weekDates.first())
        assertEquals(today, snapshot.weekDates.last())
        assertEquals(28, snapshot.weekTotal)
        assertEquals(4, snapshot.weekAverage)
        assertEquals(0, WidgetSnapshot(steps = 0, goal = 7_000, date = today).weekAverage)
    }
}
