package com.iamjarl.walkful

import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iamjarl.design.DesignTokens
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing
import com.iamjarl.walkful.core.Meaning
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Today, as on iOS (Walkful/Features/Today/TodayView.swift): the ring with the meaning line, the
 * day's figures, this week's bars, and the streak with a button to share it as an image. Figures no
 * app writes to Health Connect are left out rather than shown as 0. The goal haptic and the review
 * prompt aren't here yet (#234).
 */
@Composable
fun TodayScreen(
    state: TodayState,
    onConnect: () -> Unit,
    onOpenHealthConnect: () -> Unit,
    onRetry: () -> Unit,
    onSample: (() -> Unit)?,
    isPro: Boolean,
    onCoach: () -> Unit,
    onShare: () -> Unit,
) {
    ScreenColumn {
        Header(state.date)
        when (state.phase) {
            TodayState.Phase.LOADING -> Unit
            TodayState.Phase.READY -> Dashboard(state, onOpenHealthConnect, isPro, onCoach, onShare)
            TodayState.Phase.CONNECT -> ConnectCard(onConnect)
            TodayState.Phase.UNAVAILABLE -> HealthIssueCard(HealthIssue.UNAVAILABLE, onRetry)
            TodayState.Phase.NEEDS_UPDATE -> HealthIssueCard(HealthIssue.NEEDS_UPDATE, onRetry)
            TodayState.Phase.FAILED -> HealthIssueCard(HealthIssue.FAILED, onRetry)
        }
        if (onSample != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                // Debug builds only: no translation, never seen in a store build.
                TextButton(onClick = onSample) { Text("Write a sample year to Health Connect (debug)") }
            }
        }
    }
}

@Composable
private fun Header(date: LocalDate) {
    val locale = LocalLocale.current.platformLocale
    val pattern = DateFormat.getBestDateTimePattern(locale, "EEEdMMM")
    ScreenHeader(stringResource(R.string.today), date.format(DateTimeFormatter.ofPattern(pattern, locale)))
}

@Composable
private fun Dashboard(
    state: TodayState,
    onOpenHealthConnect: () -> Unit,
    isPro: Boolean,
    onCoach: () -> Unit,
    onShare: () -> Unit,
) {
    val today = state.today ?: return
    val history = state.history ?: return
    val goal = state.goal
    val progress = if (goal > 0) today.steps.toFloat() / goal else 0f
    val goalReached = goal > 0 && today.steps >= goal

    val ringLabel = stringResource(R.string.ring_label, today.steps.stepsFormatted(), goal.stepsFormatted())
    val percent = (progress * 100).toInt()
    val ringValue = pluralStringResource(R.plurals.ring_value, percent, percent)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm)
            .clearAndSetSemantics {
                contentDescription = ringLabel
                stateDescription = ringValue
            },
        contentAlignment = Alignment.Center,
    ) {
        ProgressRing(progress, Modifier.size(200.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                today.steps.stepsFormatted(),
                style = DesignTokens.Typography.numeral(DesignTokens.Typography.Numeral.sm),
                color = Palette.Text.primary,
            )
            Text(
                stringResource(R.string.of_goal, goal.stepsFormatted()),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Text.tertiary,
            )
        }
    }

    if (goalReached) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(
                stringResource(R.string.goal_reached),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Palette.primary,
                modifier = Modifier
                    .background(Palette.primarySubtle, CircleShape)
                    .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            )
        }
    }

    Text(
        stringResource(meaningText(Meaning.forSteps(today.steps))),
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.primary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    // No steps anywhere in the last 30 days: most likely nothing writes steps, or reading them is off.
    if (today.steps == 0 && history.recentDays(30).all { it.steps == 0 }) NoDataHint(onOpenHealthConnect)

    StatGrid(state)

    CoachCard(isPro, onCoach)

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.this_week),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.steps_count, history.thisWeekTotal.stepsFormatted()),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Text.tertiary,
            )
        }
        val week = history.weekDays.map { it.steps }
        if (week.all { it == 0 }) {
            Text(stringResource(R.string.no_steps_this_week), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.tertiary)
        } else {
            WeekBars(week, scaleMax = maxOf(week.max(), goal))
        }
    }

    val streak = history.currentStreak(goal)
    if (streak > 0) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        pluralStringResource(R.plurals.streak, streak, streak),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.Text.primary,
                    )
                    val best = maxOf(streak, history.longestStreak(goal))
                    Text(
                        pluralStringResource(R.plurals.best_streak, best, best),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.Text.secondary,
                    )
                }
                // Only ever on the person's own tap; sharing is never suggested.
                IconButton(onClick = onShare) {
                    Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share_progress), tint = Palette.primary)
                }
            }
        }
    }
}

private fun meaningText(meaning: Meaning): Int = when (meaning) {
    Meaning.ZONE -> R.string.meaning_zone
    Meaning.BENEFITS -> R.string.meaning_benefits
    Meaning.ON_YOUR_WAY -> R.string.meaning_on_your_way
    Meaning.BEGIN -> R.string.meaning_begin
}

/** Distance, active minutes, floors and the week's average, two to a row. */
@Composable
private fun StatGrid(state: TodayState) {
    val today = state.today ?: return
    val history = state.history ?: return
    val sources = state.sources
    val chips = buildList<@Composable () -> Unit> {
        if (sources?.distance == true) {
            val value = Units.distance(today.distanceMeters ?: 0.0, state.imperial).oneDecimal()
            val unit = stringResource(if (state.imperial) R.string.unit_mi else R.string.unit_km)
            val label = stringResource(R.string.stat_distance)
            add { StatChip(value, unit, label) }
        }
        if (sources?.activeMinutes == true) {
            val unit = stringResource(R.string.unit_min)
            val label = stringResource(R.string.stat_active)
            add { StatChip((today.activeMinutes ?: 0).toString(), unit, label, accent = true) }
        }
        if (sources?.floors == true) {
            val label = stringResource(R.string.stat_floors)
            add { StatChip((today.floors ?: 0).toString(), null, label) }
        }
        val label = stringResource(R.string.stat_week_avg)
        add { StatChip(history.weekAveragePerDay.stepsFormatted(), null, label) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        chips.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                row.forEach { chip -> Box(Modifier.weight(1f)) { chip() } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The way into the interval walk, as on iOS: open for Pro, with a lock otherwise. */
@Composable
private fun CoachCard(isPro: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(DesignTokens.Radius.lg)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.primary.copy(alpha = 0.10f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_tab_today), contentDescription = null, tint = Palette.primary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.coach_card_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text.primary,
            )
            Text(stringResource(R.string.coach_card_subtitle), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
        }
        Icon(
            painterResource(if (isPro) R.drawable.ic_chevron_right else R.drawable.ic_lock),
            contentDescription = null,
            tint = Palette.Text.tertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun NoDataHint(onOpenHealthConnect: () -> Unit) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                stringResource(R.string.no_data_title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text.primary,
            )
            Text(stringResource(R.string.no_data_message), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
            TextButton(onClick = onOpenHealthConnect, contentPadding = ButtonDefaults.TextButtonContentPadding) {
                Text(stringResource(R.string.open_health_connect), fontWeight = FontWeight.SemiBold, color = Palette.primary)
            }
        }
    }
}

