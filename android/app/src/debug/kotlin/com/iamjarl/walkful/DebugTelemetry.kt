package com.iamjarl.walkful

import android.content.Intent
import android.os.Handler
import android.os.Looper
import io.sentry.Sentry

/**
 * Debug builds only: the envelope check (docs/SENTRY.md), to read what really leaves the phone after
 * an SDK upgrade. Start the app with `--es telemetryCheck event`, `crash` or `anr`. The texts hold
 * numbers on purpose: none of them may arrive.
 */
object DebugTelemetry {
    fun check(intent: Intent) {
        when (intent.getStringExtra("telemetryCheck")) {
            "event" -> {
                Sentry.captureException(IllegalArgumentException("Walkful telemetry check, currently 7646"))
                Telemetry.remindersTurnedOn()
            }
            "crash" -> later { throw IllegalStateException("Walkful crash check, 7646 steps on 2026-12-30") }
            "anr" -> later { Thread.sleep(30_000) }
        }
    }

    private fun later(action: () -> Unit) {
        Handler(Looper.getMainLooper()).postDelayed(action, 4_000)
    }
}
