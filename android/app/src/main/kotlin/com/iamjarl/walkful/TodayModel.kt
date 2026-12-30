package com.iamjarl.walkful

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iamjarl.walkful.core.GoalMoment
import com.iamjarl.walkful.core.StepHistory
import com.iamjarl.walkful.core.WidgetSnapshot
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What Today shows. */
data class TodayState(
    val phase: Phase = Phase.LOADING,
    val today: Health.Today? = null,
    val history: StepHistory? = null,
    val sources: Health.Sources? = null,
    val goal: Int = Settings.DEFAULT_GOAL,
    val imperial: Boolean = false,
    /** The day the figures are for, so the header turns over at midnight with them. */
    val date: LocalDate = LocalDate.now(),
) {
    enum class Phase { LOADING, UNAVAILABLE, NEEDS_UPDATE, CONNECT, READY, FAILED }
}

/** Loads Today from Health Connect, and again on every refresh (the screen refreshes while it is shown). */
class TodayModel(app: Application) : AndroidViewModel(app) {
    val health = Health(app)
    private val settings = Settings(app)

    var state by mutableStateOf(TodayState())
        private set

    private var loading: Job? = null

    /**
     * What the shared image shows (ShareCard.kt), or null before Today has been read. Free for
     * everyone, as on iOS; Pro adds the year.
     */
    fun shareCard(isPro: Boolean): ShareCard? {
        val today = state.today ?: return null
        val history = state.history ?: return null
        return ShareCard(
            steps = today.steps,
            goal = state.goal,
            week = history.weekDays.map { it.steps },
            streak = history.currentStreak(state.goal),
            year = if (isPro) history.recentDays(364).map { it.steps } else emptyList(),
        )
    }

    /** True the first time each day that Today shows the goal as reached, and marks the day. */
    fun takeGoalMoment(): Boolean {
        val today = state.today ?: return false
        if (!GoalMoment.isNew(today.steps, state.goal, state.date, settings.lastGoalMoment)) return false
        settings.lastGoalMoment = state.date
        return true
    }

    /** Whether this is the moment to ask for a review: a streak of at least three days, and never asked. */
    fun asksForReview(): Boolean =
        GoalMoment.asksForReview(state.history?.currentStreak(state.goal) ?: 0, settings.reviewAsked)

    fun reviewAsked() {
        settings.reviewAsked = true
    }

    fun refresh() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        when (health.availability()) {
            Health.Availability.UNAVAILABLE -> { state = TodayState(TodayState.Phase.UNAVAILABLE); return }
            Health.Availability.NEEDS_UPDATE -> { state = TodayState(TodayState.Phase.NEEDS_UPDATE); return }
            Health.Availability.AVAILABLE -> Unit
        }
        var goal = settings.dailyGoal
        val imperial = settings.useImperial
        try {
            val granted = health.granted()
            if (Health.STEPS !in granted) {
                state = TodayState(TodayState.Phase.CONNECT, goal = goal, imperial = imperial)
                return
            }
            val now = LocalDateTime.now()
            val day = now.toLocalDate()
            val today = health.today(granted, now)
            // 53 weeks back from this ISO week's Monday, as iOS loads for the week, streaks and the year.
            val from = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(53)
            val history = StepHistory(health.dailySteps(from, now), day)
            // The adaptive goal moves at most once a day, and never over a goal set by hand today, as on iOS.
            if (settings.adaptiveGoal && settings.lastGoalAdjustment != day) {
                goal = StepHistory.adaptedGoal(goal, history.recentAverage(14))
                settings.dailyGoal = goal
                settings.lastGoalAdjustment = day
            }
            val sources = health.sources(granted, day)
            state = TodayState(TodayState.Phase.READY, today, history, sources, goal, imperial, day)
            // The widgets show what Today just read, as on iOS.
            Widgets.publish(getApplication(), WidgetSnapshot(today.steps, goal, day, history.recentDays(7).map { it.steps }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Health Connect can refuse a read (a rate limit, a permission withdrawn meanwhile). Keep
            // what is on screen if there is something; nothing about the error is logged or sent.
            if (state.phase != TodayState.Phase.READY) state = TodayState(TodayState.Phase.FAILED, goal = goal)
        }
    }
}
