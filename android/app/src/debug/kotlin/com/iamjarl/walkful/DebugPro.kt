package com.iamjarl.walkful

import android.content.Context
import androidx.core.content.edit

/**
 * Debug builds only: a Pro switch until Play Billing exists, on by default. It lives in its own
 * preferences file, which the backup rules leave out.
 */
object DebugPro {
    const val AVAILABLE = true
    private const val FILE = "debug"
    private const val KEY = "pro"

    fun load(context: Context): Boolean = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun save(context: Context, on: Boolean) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(KEY, on) }
}
