package com.iamjarl.walkful.core

import java.time.LocalDate

/**
 * The moment today's goal is reached, ported from iOS's TodayView: a haptic once a day, and at such
 * a moment, with a streak going, the question about a review once ever.
 */
object GoalMoment {
    /** The streak, today included, that makes it a good moment to ask for a review. */
    const val REVIEW_STREAK = 3

    /** Whether today's goal is reached and hasn't been marked yet today. */
    fun isNew(steps: Int, goal: Int, today: LocalDate, lastMarked: LocalDate?): Boolean =
        goal > 0 && steps >= goal && lastMarked != today

    /** Whether to ask for a review now, at a moment [isNew] found. */
    fun asksForReview(streak: Int, asked: Boolean): Boolean = !asked && streak >= REVIEW_STREAK
}
