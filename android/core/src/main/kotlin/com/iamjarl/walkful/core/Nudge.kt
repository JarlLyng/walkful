package com.iamjarl.walkful.core

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * When a move reminder fires, ported from iOS's SedentaryMonitor.evaluate: only when reminders are
 * on, inside the person's active hours, at least two hours after the last reminder, and when the
 * last hour held fewer than 250 steps. A failed read is not a reason to remind: not being able to
 * read steps isn't evidence of sitting still.
 */
object Nudge {
    /** Fewer steps than this in the last hour counts as sitting still. */
    const val STEP_THRESHOLD = 250

    /** How far back the steps are counted. */
    const val LOOKBACK_MINUTES = 60L

    /** The least time between two reminders. */
    val MIN_GAP: Duration = Duration.ofHours(2)

    /** The active hours by default, 09:00 until 21:00, as on iOS. */
    const val DEFAULT_START_HOUR = 9
    const val DEFAULT_END_HOUR = 21

    /** The hours the window can start and end on, as iOS's pickers: from 05 to 12, until 15 to 23. */
    val START_HOURS = 5..12
    val END_HOURS = 15..23

    /**
     * Whether it is time to look at the last hour's steps at all. The window includes its start
     * hour and not its end hour, so with 09 to 21 a reminder can come at 20:59 and not at 21:00.
     */
    fun isDue(enabled: Boolean, now: ZonedDateTime, startHour: Int, endHour: Int, last: Instant?): Boolean {
        if (!enabled) return false
        if (now.hour < startHour || now.hour >= endHour) return false
        return last == null || Duration.between(last, now.toInstant()) >= MIN_GAP
    }

    /** Whether the last hour's steps mean sitting still. Null means they couldn't be read. */
    fun isStill(steps: Int?): Boolean = steps != null && steps < STEP_THRESHOLD
}
