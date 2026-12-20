package com.iamjarl.walkful

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.iamjarl.walkful.core.IntervalWalk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Keeps an interval walk going with the phone locked in a pocket, the coach's main use. A health
 * foreground service, as Play's policy describes for exercise trackers: it shows the walk in an
 * ongoing notification with pause and end, and holds a partial wake lock while the walk runs, so
 * the coach's ticks and vibrations arrive on time. The timing itself lives in [Coach].
 *
 * Nothing here reads or writes Health Connect.
 */
class CoachService : Service() {
    // Off the main thread, as the coach's ticks: posting the notification and holding the wake lock
    // ask the system, which must not wait on the screen, nor the screen on it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null
    private var observing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> Coach.togglePause(this)
            ACTION_END -> Coach.stop()
            else -> if (!observing) begin()
        }
        // A pause or end from a notification left over after the walk: nothing to keep running.
        if (!observing) stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun begin() {
        // Into the foreground first, always: a service started for the foreground that stops
        // before it gets there takes the app down with it.
        try {
            ServiceCompat.startForeground(this, ONGOING_ID, ongoing(Coach.walk.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        } catch (e: RuntimeException) {
            // The physical activity permission was taken back, or the system refused the start.
            // The walk goes on in the app.
            Coach.serviceUnavailable()
            return
        }
        if (!Coach.walk.value.hasStarted) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            return
        }
        observing = true
        scope.launch {
            Coach.walk
                // Only what the notification shows: it counts down by itself in between.
                .distinctUntilChangedBy { listOf(it.phase, it.currentRound, it.isRunning, it.hasStarted, it.isFinished) }
                .collect { update(it) }
        }
    }

    private fun update(walk: IntervalWalk) {
        when {
            walk.isFinished -> {
                release()
                finishedNotice(walk)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            !walk.hasStarted -> {
                release()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> {
                if (walk.isRunning) hold(walk) else release()
                post(ONGOING_ID, ongoing(walk))
            }
        }
    }

    /** A partial wake lock for the rest of the walk and a minute more, never longer. */
    @Synchronized
    private fun hold(walk: IntervalWalk) {
        release()
        val lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "walkful:interval-walk")
        lock.acquire((walk.secondsLeft + 60) * 1_000L)
        wakeLock = lock
    }

    @Synchronized
    private fun release() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun ongoing(walk: IntervalWalk): Notification {
        val title = if (walk.isRunning) getString(walk.phase.title) else getString(R.string.coach_paused)
        val builder = NotificationCompat.Builder(this, ensureChannel(this))
            .setSmallIcon(R.drawable.ic_tab_today)
            .setContentTitle(title)
            .setContentText(getString(R.string.coach_round, walk.currentRound, walk.rounds))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(this))
            .addAction(0, getString(if (walk.isRunning) R.string.coach_pause else R.string.coach_resume), action(ACTION_TOGGLE))
            .addAction(0, getString(R.string.coach_end), action(ACTION_END))
        if (walk.isRunning && walk.phaseEnd != null) {
            // The notification counts down by itself, so it is posted only when the phase changes.
            builder.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis() + walk.remaining * 1_000L)
        } else {
            builder.setShowWhen(false)
        }
        return builder.build()
    }

    /** The end of the walk, as on iOS, when the coach screen isn't there to show it. */
    private fun finishedNotice(walk: IntervalWalk) {
        if (Coach.onScreen) return
        val notice = NotificationCompat.Builder(this, ensureChannel(this))
            .setSmallIcon(R.drawable.ic_tab_today)
            .setContentTitle(getString(R.string.coach_nice_walk))
            .setContentText(resources.getQuantityString(R.plurals.coach_completed, walk.rounds, walk.rounds, walk.briskMinutes))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(resources.getQuantityString(R.plurals.coach_completed, walk.rounds, walk.rounds, walk.briskMinutes)),
            )
            .setAutoCancel(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(openApp(this))
            .build()
        post(FINISHED_ID, notice)
    }

    /** Without the notification permission the walk still runs and vibrates; it just isn't shown. */
    private fun post(id: Int, notification: Notification) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(this).notify(id, notification)
        }
    }

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this,
        name.hashCode(),
        Intent(this, CoachService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    override fun onDestroy() {
        release()
        scope.cancel()
        observing = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "coach"
        private const val ONGOING_ID = 1
        private const val FINISHED_ID = 2
        private const val ACTION_TOGGLE = "com.iamjarl.walkful.coach.TOGGLE"
        private const val ACTION_END = "com.iamjarl.walkful.coach.END"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, CoachService::class.java))
        }

        /** The end of the last walk, once it has been seen in the app or a new walk starts. */
        fun clearFinished(context: Context) {
            NotificationManagerCompat.from(context).cancel(FINISHED_ID)
        }

        /** Quiet: the coach vibrates by itself, so the notification only shows the walk. */
        private fun ensureChannel(context: Context): String {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.coach_channel), NotificationManager.IMPORTANCE_LOW)
                        .apply { setShowBadge(false) },
                )
            }
            return CHANNEL
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

val IntervalWalk.Phase.title: Int
    get() = if (this == IntervalWalk.Phase.BRISK) R.string.coach_brisk else R.string.coach_easy
