package com.iamjarl.walkful

import android.content.Context
import androidx.core.content.edit

/**
 * Walkful's settings, in one small preferences file on the phone. Android's backup may copy this
 * file, and only this file, to the person's Google account (res/xml/data_extraction_rules.xml): the
 * owner's choice, 2026-12-18, as iOS restores settings. No health data is ever kept in it; Walkful
 * reads that from Health Connect each time.
 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The daily step goal, 7,000 by default, as on iOS. */
    var dailyGoal: Int
        get() = prefs.getInt(KEY_GOAL, DEFAULT_GOAL)
        set(value) = prefs.edit { putInt(KEY_GOAL, value) }

    /** Miles instead of kilometres. Off by default, as on iOS. */
    var useImperial: Boolean
        get() = prefs.getBoolean(KEY_IMPERIAL, false)
        set(value) = prefs.edit { putBoolean(KEY_IMPERIAL, value) }

    companion object {
        /** The file name, which data_extraction_rules.xml names as settings.xml. */
        const val FILE = "settings"
        const val DEFAULT_GOAL = 7_000
        private const val KEY_GOAL = "dailyGoal"
        private const val KEY_IMPERIAL = "useImperial"
    }
}
