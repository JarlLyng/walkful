package com.iamjarl.walkful

import android.content.Intent

/** Store builds have no telemetry check. See src/debug. */
object DebugTelemetry {
    fun check(intent: Intent) = Unit
}
