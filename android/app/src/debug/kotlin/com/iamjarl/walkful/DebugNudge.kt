package com.iamjarl.walkful

import android.content.Context
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Debug builds only: run the move reminders' check in 10 seconds, with the last reminder
 * forgotten, so a reminder can be seen without waiting for the half-hourly check. Leave the app
 * in those 10 seconds to see it come while Walkful is closed. The check's own rules still apply:
 * reminders on, inside the active hours, fewer than 250 steps in the last hour.
 */
object DebugNudge {
    const val AVAILABLE = true

    fun checkSoon(context: Context) {
        Nudges.forgetLastReminder(context)
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<NudgeCheck>().setInitialDelay(10, TimeUnit.SECONDS).build(),
        )
    }
}
