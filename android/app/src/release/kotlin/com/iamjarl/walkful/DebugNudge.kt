package com.iamjarl.walkful

import android.content.Context

/** Store builds check for a reminder only on WorkManager's half-hourly schedule. See src/debug. */
object DebugNudge {
    const val AVAILABLE = false

    fun checkSoon(context: Context) = Unit
}
