package com.iamjarl.walkful

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iamjarl.walkful.core.Nudge
import java.time.Instant
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * Move reminders, as iOS's SedentaryMonitor (#234): while they are on, a check every 30 minutes
 * looks at the last hour's steps, and if there were fewer than 250, inside the person's active
 * hours and at least two hours after the last reminder, it posts a gentle notification. The rules
 * are in core ([Nudge]). Everything happens on the phone: the check reads Health Connect, decides,
 * and posts a local notification. Nothing about it is kept but the time of the last reminder, in
 * its own file that the backup rules leave out, and nothing is sent anywhere.
 *
 * WorkManager runs the check, as it runs the widgets' refresh. Android may run it later than asked
 * while the phone is idle, so a reminder can come later than an hour of sitting, never sooner.
 */
object Nudges {
    private const val WORK = "move-reminders"
    private const val CHECK_MINUTES = 30L
    private const val CHANNEL = "move-reminders"
    private const val NOTIFICATION_ID = 3 // The coach has 1 and 2.
    private const val FILE = "nudges"
    private const val KEY_LAST = "lastReminder"

    /**
     * What reminders need on this phone. [canWork] is false when Health Connect can't read while
     * Walkful is closed (no background feature yet), and then reminders can't be offered at all.
     */
    data class Status(val canWork: Boolean, val backgroundGranted: Boolean, val notificationsAllowed: Boolean) {
        val isReady: Boolean get() = canWork && backgroundGranted && notificationsAllowed
    }

    /** Off the main thread: Health Connect asks the system before it answers. */
    suspend fun status(context: Context): Status {
        val health = Health(context)
        val canWork = try {
            health.availability() == Health.Availability.AVAILABLE && health.canReadInBackground()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        val granted = if (canWork) runCatching { health.granted() }.getOrDefault(emptySet()) else emptySet()
        return Status(
            canWork = canWork,
            backgroundGranted = Health.STEPS in granted && Health.BACKGROUND in granted,
            notificationsAllowed = notificationsAllowed(context),
        )
    }

    /** What the reminders ask Health Connect for: steps, read while Walkful is closed. */
    val healthPermissions: Set<String> = setOf(Health.STEPS, Health.BACKGROUND)

    /**
     * Starts the check when reminders are on and stops it when they are off. The first check comes
     * half an hour after reminders are turned on, so turning them on never reminds at once; iOS's
     * first check waits two hours. Calling it again leaves a running check's timing alone.
     */
    fun sync(context: Context) {
        val work = WorkManager.getInstance(context)
        if (Settings(context).nudgesEnabled) {
            work.enqueueUniquePeriodicWork(
                WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<NudgeCheck>(CHECK_MINUTES, TimeUnit.MINUTES)
                    .setInitialDelay(CHECK_MINUTES, TimeUnit.MINUTES)
                    .build(),
            )
        } else {
            work.cancelUniqueWork(WORK)
        }
    }

    /** The check itself. Returns whether it reminded. */
    suspend fun check(context: Context, now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        val settings = Settings(context)
        if (!settings.nudgesEnabled) {
            sync(context)
            return false
        }
        if (!Nudge.isDue(true, now, settings.nudgeStartHour, settings.nudgeEndHour, lastReminder(context))) return false
        // Someone on an interval walk is moving, whatever the last hour's steps say.
        if (Coach.walk.value.hasStarted) return false
        if (!notificationsAllowed(context)) return false
        if (!Nudge.isStill(stepsInLastHour(context, now))) return false
        notify(context)
        prefs(context).edit { putLong(KEY_LAST, now.toInstant().toEpochMilli()) }
        return true
    }

    /** Debug builds only: forget the last reminder, so a check can remind again at once. */
    fun forgetLastReminder(context: Context) = prefs(context).edit { remove(KEY_LAST) }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun lastReminder(context: Context): Instant? =
        prefs(context).getLong(KEY_LAST, 0L).takeIf { it > 0L }?.let(Instant::ofEpochMilli)

    /** Null when the steps can't be read: a failed read isn't a reason to remind. */
    private suspend fun stepsInLastHour(context: Context, now: ZonedDateTime): Int? = try {
        val health = Health(context)
        val granted = if (health.availability() == Health.Availability.AVAILABLE) health.granted() else emptySet()
        if (granted.containsAll(healthPermissions)) {
            health.steps(now.minusMinutes(Nudge.LOOKBACK_MINUTES).toInstant(), now.toInstant())
        } else {
            null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Nothing about the error is logged or sent.
        null
    }

    private fun notificationsAllowed(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        val permitted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val channelOn = manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        return permitted && manager.areNotificationsEnabled() && channelOn
    }

    private fun notify(context: Context) {
        val body = context.getString(R.string.nudge_body)
        val notification = NotificationCompat.Builder(context, channel(context))
            .setSmallIcon(R.drawable.ic_tab_today)
            .setContentTitle(context.getString(R.string.nudge_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    /**
     * The reminders' own channel, at the default importance as iOS's default sound, so the person
     * can turn them down in Android's settings without touching the coach. Created each time, which
     * keeps its name in the phone's language and leaves the person's choices alone.
     */
    private fun channel(context: Context): String {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.nudges_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        return CHANNEL
    }
}

/** WorkManager's handle on [Nudges.check]. */
class NudgeCheck(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Nudges.check(applicationContext)
        return Result.success()
    }
}
