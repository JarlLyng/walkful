package com.iamjarl.walkful.core

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of iOS's SedentaryMonitor.evaluate, which iOS has no tests for. */
class NudgeTest {
    private val zone = ZoneId.of("Europe/Copenhagen")
    private fun at(hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, 21, hour, minute, 0, 0, zone)

    @Test
    fun offMeansNever() {
        assertFalse(Nudge.isDue(enabled = false, now = at(12), startHour = 9, endHour = 21, last = null))
    }

    @Test
    fun theWindowIncludesItsStartAndNotItsEnd() {
        assertFalse(Nudge.isDue(true, at(8, 59), 9, 21, null))
        assertTrue(Nudge.isDue(true, at(9), 9, 21, null))
        assertTrue(Nudge.isDue(true, at(20, 59), 9, 21, null))
        assertFalse(Nudge.isDue(true, at(21), 9, 21, null))
    }

    @Test
    fun twoHoursPassBetweenReminders() {
        val last = at(12).toInstant()
        assertFalse(Nudge.isDue(true, at(13, 59), 9, 21, last))
        assertTrue(Nudge.isDue(true, at(14), 9, 21, last))
    }

    @Test
    fun aReminderInTheFutureWaits() {
        // A clock set back: the last reminder looks later than now, so nothing fires until the gap has passed.
        assertFalse(Nudge.isDue(true, at(12), 9, 21, at(13).toInstant()))
    }

    @Test
    fun fewerThan250StepsIsStill() {
        assertTrue(Nudge.isStill(0))
        assertTrue(Nudge.isStill(249))
        assertFalse(Nudge.isStill(250))
    }

    @Test
    fun aFailedReadIsNotStill() {
        assertFalse(Nudge.isStill(null))
    }
}
