package com.iamjarl.walkful

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iamjarl.design.DesignTokens
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing
import com.iamjarl.walkful.core.Insights
import com.iamjarl.walkful.core.LongevityZone
import com.iamjarl.walkful.core.StepHistory
import com.iamjarl.walkful.core.TimeOfDay
import java.time.LocalDate
import java.time.format.TextStyle as DateStyle
import kotlin.math.roundToInt

/**
 * Insights (Pro), as on iOS (Walkful/Features/Insights/InsightsView.swift): trends, the year's
 * consistency, the longevity zone, fitness, brisk minutes, records, the month and the lifetime
 * distance. Walking speed and steadiness are left out: Health Connect has no counterpart. A card
 * whose figure no app writes to Health Connect is left out too.
 */
@Composable
fun InsightsScreen(
    state: InsightsState,
    isPro: Boolean,
    connect: Connect,
    onRetry: () -> Unit,
    /** Turns move reminders on, or null when they are on already or can't work on this phone. */
    onTurnOnReminders: (() -> Unit)?,
    onUnlock: () -> Unit,
    onDebugPro: ((Boolean) -> Unit)?,
) {
    ScreenColumn {
        ScreenHeader(stringResource(R.string.insights))
        when (state.phase) {
            InsightsState.Phase.CONNECT -> ConnectCard(connect)
            InsightsState.Phase.UNAVAILABLE -> HealthIssueCard(HealthIssue.UNAVAILABLE, onRetry)
            InsightsState.Phase.NEEDS_UPDATE -> HealthIssueCard(HealthIssue.NEEDS_UPDATE, onRetry)
            InsightsState.Phase.FAILED -> HealthIssueCard(HealthIssue.FAILED, onRetry)
            InsightsState.Phase.LOADING -> if (isPro) Skeleton() else Locked(state.goal, onUnlock)
            InsightsState.Phase.READY -> if (isPro) Ready(state, onTurnOnReminders) else Locked(state.goal, onUnlock)
        }
        if (onDebugPro != null) {
            // Debug builds only: no translation, never in a store build.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Pro (debug)", style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary, modifier = Modifier.weight(1f))
                Switch(checked = isPro, onCheckedChange = onDebugPro)
            }
        }
    }
}

@Composable
private fun Ready(state: InsightsState, onTurnOnReminders: (() -> Unit)?) {
    val history = state.history ?: return
    val detail = state.detail
    ActionCard(history, state.goal, detail?.bestTime, onTurnOnReminders)
    Trends(history)
    Heatmap(history, state.goal)
    Longevity(history)
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        val streak = history.longestStreak(state.goal)
        StatChip(
            value = detail?.bestTime?.let { stringResource(it.label) } ?: "–",
            unit = null,
            label = stringResource(R.string.chip_best_time),
            modifier = Modifier.weight(1f),
        )
        StatChip(
            value = streak.toString(),
            unit = pluralStringResource(R.plurals.days_unit, streak),
            label = stringResource(R.string.chip_longest_streak),
            modifier = Modifier.weight(1f),
        )
    }
    if (detail != null) {
        Fitness(detail)
        detail.activeMinutesByWeek?.let { BriskMinutes(it) }
    }
    Records(history, state.goal, detail?.mostFloorsInADay)
    Recap(history)
    detail?.lifetimeDistanceMeters?.takeIf { it > 0 }?.let { Lifetime(it, state.imperial) }
}

private val TimeOfDay.label: Int
    get() = when (this) {
        TimeOfDay.NIGHT -> R.string.time_night
        TimeOfDay.MORNING -> R.string.time_morning
        TimeOfDay.AFTERNOON -> R.string.time_afternoon
        TimeOfDay.EVENING -> R.string.time_evening
    }

/** A whole sentence per part of the day, as on iOS: Danish needs a different preposition for each. */
private val TimeOfDay.message: Int
    get() = when (this) {
        TimeOfDay.NIGHT -> R.string.time_night_message
        TimeOfDay.MORNING -> R.string.time_morning_message
        TimeOfDay.AFTERNOON -> R.string.time_afternoon_message
        TimeOfDay.EVENING -> R.string.time_evening_message
    }

/**
 * One suggestion, as iOS's actionableInsight: turn on reminders when they are off, named by the
 * quietest weekday; else keep a streak of 3 or more going; else walk at the best time of day.
 */
@Composable
private fun ActionCard(history: StepHistory, goal: Int, bestTime: TimeOfDay?, onTurnOnReminders: (() -> Unit)?) {
    val current = history.currentStreak(goal)
    val longest = history.longestStreak(goal)
    val quietest = history.weakestWeekday()
    if (onTurnOnReminders != null && quietest != null) {
        // The weekday stands alone as a noun in the sentence, so it reads in English and Danish alike.
        val day = quietest.getDisplayName(DateStyle.FULL, LocalConfiguration.current.locales[0])
        InfoCard(
            stringResource(R.string.action_reminders_title),
            stringResource(R.string.action_reminders, day),
            action = stringResource(R.string.action_reminders_button) to onTurnOnReminders,
        )
        return
    }
    val (title, message) = when {
        current >= 3 -> stringResource(R.string.action_streak_title) to
            if (current < longest) {
                stringResource(R.string.action_streak, current, longest)
            } else {
                stringResource(R.string.action_streak_best, current)
            }
        bestTime != null -> stringResource(R.string.action_best_time_title) to stringResource(bestTime.message)
        else -> return
    }
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Palette.Text.primary)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
        }
    }
}

private enum class Range(val label: Int) { WEEK(R.string.range_week), MONTH(R.string.range_month), YEAR(R.string.range_year) }

@Composable
private fun Trends(history: StepHistory) {
    var range by rememberSaveable { mutableStateOf(Range.MONTH) }
    val values = when (range) {
        Range.WEEK -> history.recentDays(7).map { it.steps }
        Range.MONTH -> history.recentDays(30).map { it.steps }
        Range.YEAR -> history.monthlyTotals(12)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Range.entries.forEachIndexed { i, r ->
                SegmentedButton(
                    selected = range == r,
                    onClick = { range = r },
                    shape = SegmentedButtonDefaults.itemShape(i, Range.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = Palette.primarySubtle,
                        activeContentColor = Palette.primary,
                    ),
                    icon = {},
                ) { Text(stringResource(r.label)) }
            }
        }
        val caption = if (values.isEmpty()) {
            stringResource(R.string.trend_no_data)
        } else {
            val average = (values.sum() / values.size).stepsFormatted()
            stringResource(if (range == Range.YEAR) R.string.trend_avg_month else R.string.trend_avg_day, average)
        }
        Text(caption, style = MaterialTheme.typography.bodySmall, color = Palette.Text.tertiary)
        TrendChart(values)
    }
}

private const val HEATMAP_DAYS = 364
private const val HEATMAP_COLUMNS = 28

/** Every day of the last year in rows of four weeks, oldest first, coloured by the goal. */
@Composable
private fun Heatmap(history: StepHistory, goal: Int) {
    val days = history.recentDays(HEATMAP_DAYS)
    val atGoal = history.daysAtGoal(HEATMAP_DAYS, goal)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.consistency), Modifier.weight(1f))
            Text(
                maxOf(days.size, 1).let { total -> pluralStringResource(R.plurals.days_at_goal, total, atGoal, total) },
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Text.tertiary,
            )
        }
        val full = Palette.primary
        val half = Palette.primary.copy(alpha = 0.35f)
        val empty = Palette.Background.muted
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 2.dp
            val cell = (maxWidth - gap * (HEATMAP_COLUMNS - 1)) / HEATMAP_COLUMNS
            val rows = (days.size + HEATMAP_COLUMNS - 1) / HEATMAP_COLUMNS
            Canvas(Modifier.fillMaxWidth().height(cell * rows + gap * maxOf(rows - 1, 0)).clearAndSetSemantics {}) {
                val c = cell.toPx()
                val g = gap.toPx()
                val radius = CornerRadius(1.5.dp.toPx())
                days.forEachIndexed { i, day ->
                    val color = when {
                        day.steps >= goal -> full
                        day.steps >= goal / 2 -> half
                        else -> empty
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset((i % HEATMAP_COLUMNS) * (c + g), (i / HEATMAP_COLUMNS) * (c + g)),
                        size = Size(c, c),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}

/** Where the last 7 days' average sits on the Lancet step and mortality curve. */
@Composable
private fun Longevity(history: StepHistory) {
    val average = history.recentAverage(7)
    if (average <= 0) return
    val zone = LongevityZone.forAverage(average)
    val (title, detail) = when (zone) {
        LongevityZone.BASE -> R.string.longevity_base to R.string.longevity_base_detail
        LongevityZone.BENEFITS -> R.string.longevity_benefits to R.string.longevity_benefits_detail
        LongevityZone.STRONG -> R.string.longevity_strong to R.string.longevity_strong_detail
        LongevityZone.PLATEAU -> R.string.longevity_plateau to R.string.longevity_plateau_detail
    }
    Card {
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                stringResource(R.string.longevity_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text.primary,
            )
            Text(
                stringResource(R.string.longevity_summary, average.stepsFormatted(), stringResource(title)),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Palette.primary,
            )
            CurveBar(LongevityZone.position(average).toFloat())
            Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
            Text(stringResource(R.string.longevity_footnote), style = MaterialTheme.typography.bodySmall, color = Palette.Text.tertiary)
        }
    }
}

/** A bar fading into the brand colour with a marker at [position], 0 to 1. Decorative. */
@Composable
private fun CurveBar(position: Float) {
    val primary = Palette.primary
    val ring = Palette.Background.app
    Canvas(Modifier.fillMaxWidth().height(16.dp).clearAndSetSemantics {}) {
        val barHeight = 8.dp.toPx()
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(primary.copy(alpha = 0.18f), primary)),
            topLeft = Offset(0f, (size.height - barHeight) / 2),
            size = Size(size.width, barHeight),
            cornerRadius = CornerRadius(barHeight / 2),
        )
        val r = 7.dp.toPx()
        val x = (size.width * position).coerceIn(r, size.width - r)
        drawCircle(primary, radius = r, center = Offset(x, size.height / 2))
        drawCircle(ring, radius = r, center = Offset(x, size.height / 2), style = Stroke(2.dp.toPx()))
    }
}

/** VO2max and resting heart rate, when a watch or another app writes them. */
@Composable
private fun Fitness(detail: Health.Detail) {
    val chips = buildList<@Composable (Modifier) -> Unit> {
        detail.vo2Max?.let { vo2 ->
            add { m -> StatChip(vo2.roundToInt().toString(), null, stringResource(R.string.vo2_label), m) }
        }
        detail.restingHeartRate?.let { hr ->
            add { m -> StatChip(hr.toString(), stringResource(R.string.unit_bpm), stringResource(R.string.resting_hr_label), m) }
        }
    }
    if (chips.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SectionTitle(stringResource(R.string.fitness_title))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            chips.forEach { it(Modifier.weight(1f)) }
            if (chips.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun BriskMinutes(weeks: List<Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SectionTitle(stringResource(R.string.brisk_title))
        if (weeks.all { it == 0 }) {
            Text(stringResource(R.string.brisk_empty), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.tertiary)
        } else {
            WeekBars(weeks, scaleMax = weeks.max(), height = 48.dp)
        }
    }
}

@Composable
private fun Records(history: StepHistory, goal: Int, mostFloors: Int?) {
    val streak = history.longestStreak(goal)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SectionTitle(stringResource(R.string.records))
        Column {
            RecordRow(stringResource(R.string.record_best_day), (history.days.maxOfOrNull { it.steps } ?: 0).stepsFormatted())
            RecordRow(stringResource(R.string.record_best_week), history.bestWeekTotal.stepsFormatted())
            RecordRow(stringResource(R.string.record_best_month), (history.monthlyTotals(120).maxOrNull() ?: 0).stepsFormatted())
            RecordRow(stringResource(R.string.record_longest_streak), pluralStringResource(R.plurals.days_count, streak, streak))
            if (mostFloors != null) RecordRow(stringResource(R.string.record_most_floors), mostFloors.toString())
        }
    }
}

@Composable
private fun RecordRow(label: String, value: String) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = Spacing.sm).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.Text.primary, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Palette.primary)
        }
        HorizontalDivider(thickness = 0.5.dp, color = Palette.Border.subtle)
    }
}

/** This month's steps against last month's. */
@Composable
private fun Recap(history: StepHistory) {
    val (lastMonth, thisMonth) = history.monthlyTotals(2)
    if (thisMonth <= 0) return
    val change = Insights.monthChange(thisMonth, lastMonth)
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(stringResource(R.string.this_month), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
            Text(
                stringResource(R.string.steps_count, thisMonth.stepsFormatted()),
                style = DesignTokens.Typography.numeral(DesignTokens.Typography.Numeral.sm),
                color = Palette.primary,
            )
            Text(
                when {
                    change == null -> stringResource(R.string.recap_first)
                    change.up -> stringResource(R.string.recap_up, change.percent)
                    else -> stringResource(R.string.recap_down, change.percent)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Text.primary,
            )
        }
    }
}

@Composable
private fun Lifetime(meters: Double, imperial: Boolean) {
    val marathons = Insights.marathons(meters / 1_000)
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(stringResource(R.string.lifetime_title), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
            Text(
                stringResource(
                    R.string.distance_value,
                    Units.distance(meters, imperial).toInt().stepsFormatted(),
                    stringResource(if (imperial) R.string.unit_mi else R.string.unit_km),
                ),
                style = DesignTokens.Typography.numeral(DesignTokens.Typography.Numeral.sm),
                color = Palette.primary,
            )
            if (marathons >= 1) {
                Text(
                    pluralStringResource(R.plurals.marathons, marathons, marathons),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.Text.primary,
                )
            }
        }
    }
}

/** Grey blocks where the first cards will be, while the year is read. */
@Composable
private fun Skeleton() {
    val pulse = rememberInfiniteTransition(label = "skeleton")
    val alpha by pulse.animateFloat(0.75f, 0.35f, infiniteRepeatable(tween(1_100), RepeatMode.Reverse), label = "alpha")
    val description = stringResource(R.string.loading_insights)
    Column(
        Modifier.clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
    ) {
        listOf(84, 176, 108, 64).forEach { h ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(h.dp)
                    .background(Palette.Background.muted.copy(alpha = alpha), RoundedCornerShape(DesignTokens.Radius.lg)),
            )
        }
    }
}

/**
 * Insights without Pro: the real trend chart and heatmap drawn from a made-up year, softly blurred
 * and marked as an example, above what Pro holds and the way to it, as on iOS.
 */
@Composable
private fun Locked(goal: Int, onUnlock: () -> Unit) {
    val sample = remember { LocalDate.now().let { StepHistory(Insights.sampleYear(it), it) } }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        Box(Modifier.heightIn(max = 340.dp).clipToBounds()) {
            Column(
                Modifier.blur(2.5.dp).clearAndSetSemantics {},
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    Text(stringResource(R.string.trend_by_month), style = MaterialTheme.typography.bodySmall, color = Palette.Text.tertiary)
                    TrendChart(sample.monthlyTotals(12))
                }
                Heatmap(sample, goal)
            }
            Text(
                stringResource(R.string.example),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Text.tertiary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(Palette.Background.muted, CircleShape)
                    .padding(horizontal = Spacing.sm, vertical = 2.dp)
                    .clearAndSetSemantics {},
            )
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Icon(
                    painterResource(R.drawable.ic_tab_insights),
                    contentDescription = null,
                    tint = Palette.primary,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    stringResource(R.string.locked_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.Text.primary,
                )
                Text(stringResource(R.string.locked_body), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
                PrimaryButton(stringResource(R.string.pro_unlock), onClick = onUnlock)
            }
        }
    }
}
