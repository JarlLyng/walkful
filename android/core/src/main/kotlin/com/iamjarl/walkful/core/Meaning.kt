package com.iamjarl.walkful.core

/**
 * The line under Today's ring: what today's steps mean, by the thresholds walking science uses
 * (about 5,000 where benefits start, about 7,000 for the longevity zone; the iOS app's TodayView).
 * A case rather than text, so each language phrases it its own way.
 */
enum class Meaning {
    /** No steps yet. */
    BEGIN,

    /** Some steps, under 5,000. */
    ON_YOUR_WAY,

    /** 5,000 to 6,999. */
    BENEFITS,

    /** 7,000 or more. */
    ZONE;

    companion object {
        fun forSteps(steps: Int): Meaning = when {
            steps >= 7_000 -> ZONE
            steps >= 5_000 -> BENEFITS
            steps >= 1 -> ON_YOUR_WAY
            else -> BEGIN
        }
    }
}
