package com.iamjarl.walkful

import android.content.Context
import androidx.core.content.edit
import com.iamjarl.walkful.core.Nudge
import java.time.LocalDate

/**
 * Walkful's settings, in one small preferences file on the phone. Android's backup may copy this
 * file, and only this file, to the person's Google account (res/xml/data_extraction_rules.xml): the
 * owner's choice, 2026-12-18, as iOS restores settings. No health data is ever kept in it; Walkful
 * reads that from Health Connect each time. The day the goal was last reached says something about
 * a person's health, so it has a file of its own that no backup copies.
 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val goalPrefs = context.getSharedPreferences(GOAL_FILE, Context.MODE_PRIVATE)

    /** The daily step goal, 7,000 by default, as on iOS. */
    var dailyGoal: Int
        get() = prefs.getInt(KEY_GOAL, DEFAULT_GOAL)
        set(value) = prefs.edit { putInt(KEY_GOAL, value) }

    /** Miles instead of kilometres. Off by default, as on iOS. */
    var useImperial: Boolean
        get() = prefs.getBoolean(KEY_IMPERIAL, false)
        set(value) = prefs.edit { putBoolean(KEY_IMPERIAL, value) }

    /** Let the goal rise in steps as the recent average grows. It never falls. Off by default, as on iOS. */
    var adaptiveGoal: Boolean
        get() = prefs.getBoolean(KEY_ADAPTIVE, false)
        set(value) = prefs.edit { putBoolean(KEY_ADAPTIVE, value) }

    /**
     * The day the goal last changed, by hand or adaptively. It limits the adaptive goal to one
     * change a day, and keeps it from overriding a goal set by hand that same day, as on iOS.
     */
    var lastGoalAdjustment: LocalDate?
        get() = prefs.getLong(KEY_GOAL_ADJUSTED, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let(LocalDate::ofEpochDay)
        set(value) = prefs.edit {
            if (value == null) remove(KEY_GOAL_ADJUSTED) else putLong(KEY_GOAL_ADJUSTED, value.toEpochDay())
        }

    /**
     * Move reminders. Off until the person turns them on, where iOS has them on: iOS shows the
     * switch on its last onboarding page, and Android has no onboarding to ask on. Turning them on
     * asks for notifications and Health Connect's background read.
     */
    var nudgesEnabled: Boolean
        get() = prefs.getBoolean(KEY_NUDGES, false)
        set(value) = prefs.edit { putBoolean(KEY_NUDGES, value) }

    /** The reminders' active hours on a 24-hour clock, from the start hour until the end hour. */
    var nudgeStartHour: Int
        get() = prefs.getInt(KEY_NUDGE_START, Nudge.DEFAULT_START_HOUR)
        set(value) = prefs.edit { putInt(KEY_NUDGE_START, value) }

    var nudgeEndHour: Int
        get() = prefs.getInt(KEY_NUDGE_END, Nudge.DEFAULT_END_HOUR)
        set(value) = prefs.edit { putInt(KEY_NUDGE_END, value) }

    /** The question about a review on Google Play is asked once ever, on a new phone too. */
    var reviewAsked: Boolean
        get() = prefs.getBoolean(KEY_REVIEW_ASKED, false)
        set(value) = prefs.edit { putBoolean(KEY_REVIEW_ASKED, value) }

    /** The day the goal was last marked as reached, so the haptic comes once a day, as on iOS. */
    var lastGoalMoment: LocalDate?
        get() = goalPrefs.getLong(KEY_GOAL_MOMENT, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let(LocalDate::ofEpochDay)
        set(value) = goalPrefs.edit {
            if (value == null) remove(KEY_GOAL_MOMENT) else putLong(KEY_GOAL_MOMENT, value.toEpochDay())
        }

    companion object {
        /** The file name, which data_extraction_rules.xml names as settings.xml. */
        const val FILE = "settings"
        private const val GOAL_FILE = "goal"
        const val DEFAULT_GOAL = 7_000
        private const val KEY_GOAL = "dailyGoal"
        private const val KEY_IMPERIAL = "useImperial"
        private const val KEY_ADAPTIVE = "adaptiveGoal"
        private const val KEY_GOAL_ADJUSTED = "lastGoalAdjustmentDay"
        private const val KEY_REVIEW_ASKED = "reviewAsked"
        private const val KEY_GOAL_MOMENT = "lastGoalMoment"
        private const val KEY_NUDGES = "nudgesEnabled"
        private const val KEY_NUDGE_START = "nudgeStartHour"
        private const val KEY_NUDGE_END = "nudgeEndHour"

        /** The goal's range and step, as iOS's stepper. */
        val GOAL_RANGE = 1_000..30_000
        const val GOAL_STEP = 500
    }
}
