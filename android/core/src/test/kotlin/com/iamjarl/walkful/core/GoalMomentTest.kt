package com.iamjarl.walkful.core

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalMomentTest {
    private val today = LocalDate.of(2026, 12, 30)

    @Test fun theGoalIsMarkedWhenItIsReached() {
        assertFalse(GoalMoment.isNew(6_999, 7_000, today, null))
        assertTrue(GoalMoment.isNew(7_000, 7_000, today, null))
    }

    @Test fun itIsMarkedOnceADay() {
        assertFalse(GoalMoment.isNew(9_000, 7_000, today, today))
        assertTrue(GoalMoment.isNew(9_000, 7_000, today, today.minusDays(1)))
    }

    @Test fun aReviewIsAskedForFromAStreakOfThreeAndOnlyOnce() {
        assertFalse(GoalMoment.asksForReview(streak = 2, asked = false))
        assertTrue(GoalMoment.asksForReview(streak = 3, asked = false))
        assertFalse(GoalMoment.asksForReview(streak = 30, asked = true))
    }
}
