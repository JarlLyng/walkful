package com.iamjarl.walkful

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iamjarl.walkful.core.StepHistory
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What Insights shows. [detail] is null until the slower figures have been read. */
data class InsightsState(
    val phase: Phase = Phase.LOADING,
    val history: StepHistory? = null,
    val detail: Health.Detail? = null,
    val goal: Int = Settings.DEFAULT_GOAL,
    val imperial: Boolean = false,
) {
    enum class Phase { LOADING, CONNECT, READY, UNAVAILABLE, NEEDS_UPDATE, FAILED }
}

/**
 * Loads Insights from Health Connect in two passes, as iOS does: the year of daily steps first, so
 * the screen fills in quickly, then the slower figures. It reads again when Insights is shown after
 * more than [STALE_AFTER_MS], or when the goal has changed.
 */
class InsightsModel(app: Application) : AndroidViewModel(app) {
    private val health = Health(app)
    private val settings = Settings(app)

    var state by mutableStateOf(InsightsState())
        private set

    private var loading: Job? = null
    private var loadedAt = 0L

    fun refresh(force: Boolean = false) {
        if (loading?.isActive == true) return
        val fresh = state.phase == InsightsState.Phase.READY &&
            state.history != null &&
            state.goal == settings.dailyGoal &&
            SystemClock.elapsedRealtime() - loadedAt < STALE_AFTER_MS
        if (fresh && !force) return
        loading = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        when (health.availability()) {
            Health.Availability.UNAVAILABLE -> { state = InsightsState(InsightsState.Phase.UNAVAILABLE); return }
            Health.Availability.NEEDS_UPDATE -> { state = InsightsState(InsightsState.Phase.NEEDS_UPDATE); return }
            Health.Availability.AVAILABLE -> Unit
        }
        val goal = settings.dailyGoal
        val imperial = settings.useImperial
        try {
            val granted = health.granted()
            if (Health.STEPS !in granted) {
                state = InsightsState(InsightsState.Phase.CONNECT, goal = goal, imperial = imperial)
                return
            }
            // Without Pro, Insights shows its example; nothing is read.
            if (!ProStatus.isPro) {
                state = InsightsState(InsightsState.Phase.READY, goal = goal, imperial = imperial)
                return
            }
            val now = LocalDateTime.now()
            val day = now.toLocalDate()
            val from = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(53)
            val history = StepHistory(health.dailySteps(from, now), day)
            // Keep the slower figures from the last read on screen while they are read again.
            val previous = state.detail.takeIf { state.phase == InsightsState.Phase.READY }
            state = InsightsState(InsightsState.Phase.READY, history, previous, goal, imperial)
            state = state.copy(detail = health.detail(granted, now))
            loadedAt = SystemClock.elapsedRealtime()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nothing about the error is logged or sent. Keep what is on screen if there is something.
            if (state.phase != InsightsState.Phase.READY) state = InsightsState(InsightsState.Phase.FAILED, goal = goal)
        }
    }

    companion object {
        const val STALE_AFTER_MS = 5 * 60 * 1000L
    }
}
