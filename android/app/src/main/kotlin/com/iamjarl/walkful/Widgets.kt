package com.iamjarl.walkful

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iamjarl.walkful.core.WidgetSnapshot
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The Home Screen widgets (#234), as the iOS app's: Steps, today's ring, and This week, the last 7
 * days. They draw from a snapshot the app saves each time it reads Health Connect: when Today loads,
 * and every 30 minutes in the background when the person allows Health Connect's background reads.
 * Without that permission they still turn over at midnight, and catch up when Walkful is opened.
 *
 * The snapshot is kept only while a Walkful widget is on the Home Screen, and removed with the last
 * one. It stays on the phone, in its own preferences file, which Android's backup leaves out
 * (res/xml/data_extraction_rules.xml copies settings.xml only). Nothing in it goes anywhere else.
 *
 * Everything here runs off the main thread: the widget manager is asked over binder, as Health
 * Connect is, and a busy system must not hold the screen still for it.
 */
object Widgets {
    private const val FILE = "widgets"
    private const val KEY_SNAPSHOT = "snapshot"
    private const val KEY_PREVIEWS = "previewsFor"
    private const val REFRESH = "widgets-refresh"
    private const val REFRESH_MINUTES = 30L

    /** What a widget draws: the last snapshot, and the day it is drawn on. */
    data class Shown(val snapshot: WidgetSnapshot?, val today: LocalDate)

    // A widget collects this inside its composition, so a widget already on screen redraws when it
    // changes; Glance runs the code before the composition only when a widget starts.
    private val shown = MutableStateFlow<Shown?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun saved(context: Context): WidgetSnapshot? =
        WidgetSnapshot.decode(prefs(context).getString(KEY_SNAPSHOT, null))

    /** What the widgets draw, read from the file the first time. */
    fun shown(context: Context): StateFlow<Shown?> {
        if (shown.value == null) shown.compareAndSet(null, Shown(saved(context), LocalDate.now()))
        return shown
    }

    /**
     * Saves [snapshot] and redraws the widgets, unless it is the one they already show. Nothing is
     * saved while no widget is on the Home Screen.
     */
    suspend fun publish(context: Context, snapshot: WidgetSnapshot) = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        if (!placed(app)) return@withContext
        if (snapshot == saved(app) && shown.value?.today == LocalDate.now()) return@withContext
        prefs(app).edit { putString(KEY_SNAPSHOT, snapshot.encode()) }
        redraw(app)
    }

    /** Redraws the widgets from the saved snapshot, on today's date. */
    suspend fun redraw(context: Context) = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        shown.value = Shown(saved(app), LocalDate.now())
        StepsWidget().updateAll(app)
        WeekWidget().updateAll(app)
    }

    private val receivers = listOf(StepsWidgetReceiver::class.java, WeekWidgetReceiver::class.java)

    /** Whether any Walkful widget is on the Home Screen. */
    fun placed(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return receivers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    /** Refreshes the widgets every 30 minutes, the first time at once. Keeps a refresh already planned. */
    fun startRefresh(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            REFRESH,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WidgetRefresh>(REFRESH_MINUTES, TimeUnit.MINUTES).build(),
        )
    }

    /** Stops the refresh, and removes the snapshot, when no widget is left on the Home Screen. */
    fun stopRefreshIfNone(context: Context) {
        if (placed(context)) return
        WorkManager.getInstance(context).cancelUniqueWork(REFRESH)
        prefs(context).edit { remove(KEY_SNAPSHOT) }
        shown.value = null
    }

    /** When the app opens: the refresh runs exactly while a widget is on the Home Screen. */
    fun checkRefresh(context: Context) {
        if (placed(context)) startRefresh(context) else stopRefreshIfNone(context)
    }

    /**
     * Today's steps and the last 7 days, read in the background. Null without Health Connect, its
     * steps permission or its background permission, or if the read fails; the widgets then keep
     * the last snapshot. Only steps are read, as few reads as the widgets need.
     */
    suspend fun read(context: Context): WidgetSnapshot? {
        val health = Health(context)
        if (health.availability() != Health.Availability.AVAILABLE) return null
        return try {
            val granted = health.granted()
            if (Health.STEPS !in granted || Health.BACKGROUND !in granted) return null
            val now = LocalDateTime.now()
            val day = now.toLocalDate()
            val today = health.today(setOf(Health.STEPS), now)
            val week = health.dailySteps(day.minusDays(6), now).map { it.steps }
            WidgetSnapshot(today.steps, Settings(context).dailyGoal, day, week)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A rate limit, or a permission withdrawn meanwhile. Nothing about it is logged or sent.
            null
        }
    }

    /**
     * The pictures in the widget picker, drawn from each widget's sample, on Android 15 and newer.
     * The system limits how often an app may set them, so once per version of the app.
     */
    suspend fun publishPreviews(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val app = context.applicationContext
        val version = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
        if (prefs(app).getLong(KEY_PREVIEWS, -1L) == version) return
        val manager = GlanceAppWidgetManager(app)
        val set = try {
            listOf(StepsWidgetReceiver::class, WeekWidgetReceiver::class)
                .map { manager.setWidgetPreviews(it) }
                .all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The picker then shows the app's icon; the next launch tries again.
            false
        }
        if (set) prefs(app).edit { putLong(KEY_PREVIEWS, version) }
    }
}

/** The background refresh: reads Health Connect if it may, and redraws the widgets either way. */
class WidgetRefresh(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!Widgets.placed(app)) {
            Widgets.stopRefreshIfNone(app)
            return Result.success()
        }
        val snapshot = Widgets.read(app)
        if (snapshot != null) Widgets.publish(app, snapshot) else Widgets.redraw(app)
        return Result.success()
    }
}

/** Starts the refresh with the first widget placed, and stops it with the last one removed. */
abstract class WalkfulWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Widgets.startRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Widgets.stopRefreshIfNone(context)
    }
}

class StepsWidgetReceiver : WalkfulWidgetReceiver() {
    override val glanceAppWidget = StepsWidget()
}

class WeekWidgetReceiver : WalkfulWidgetReceiver() {
    override val glanceAppWidget = WeekWidget()
}
