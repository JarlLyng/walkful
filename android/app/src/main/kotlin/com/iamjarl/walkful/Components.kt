package com.iamjarl.walkful

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iamjarl.design.DesignTokens
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing

// Building blocks shared by Today and Insights, as the iOS app's Core/Theme/Components.swift.

/** A screen's scrolling column: inside the system bars, one readable column on wide screens. */
@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            content = content,
        )
    }
}

/** A screen's title, with an optional line under it. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = Palette.Text.primary,
            modifier = Modifier.semantics { heading() },
        )
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.Text.tertiary)
        }
    }
}

/** A section's title inside a screen. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = Palette.Text.primary,
        modifier = modifier.semantics { heading() },
    )
}

/** Why there is nothing to show: Health Connect is missing, needs an update, or didn't answer. */
enum class HealthIssue { UNAVAILABLE, NEEDS_UPDATE, FAILED }

@Composable
fun HealthIssueCard(issue: HealthIssue, onRetry: () -> Unit) {
    when (issue) {
        HealthIssue.UNAVAILABLE -> InfoCard(stringResource(R.string.unavailable_title), stringResource(R.string.unavailable_message))
        HealthIssue.NEEDS_UPDATE -> InfoCard(stringResource(R.string.update_title), stringResource(R.string.update_message))
        HealthIssue.FAILED -> InfoCard(
            stringResource(R.string.failed_title),
            stringResource(R.string.failed_message),
            action = stringResource(R.string.try_again) to onRetry,
        )
    }
}

/**
 * Bars for a run of values with a line at their average, as the iOS TrendChartView. Decorative:
 * the caption above it says the average in words.
 */
@Composable
fun TrendChart(values: List<Int>, height: Dp = 96.dp) {
    val brush = Aurora.bars()
    val line = Palette.primary.copy(alpha = 0.55f)
    Canvas(Modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        if (values.isEmpty()) return@Canvas
        val scaleMax = maxOf(values.max(), 1).toFloat()
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (values.size - 1)) / values.size
        val radius = CornerRadius(3.dp.toPx())
        values.forEachIndexed { i, v ->
            val h = maxOf(3.dp.toPx(), size.height * v / scaleMax)
            drawRoundRect(
                brush = brush,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
        val average = values.sum() / values.size
        val y = size.height - size.height * average / scaleMax
        drawRect(line, topLeft = Offset(0f, y - 0.5.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
    }
}

@Composable
fun StatChip(value: String, unit: String?, label: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    val shape = RoundedCornerShape(DesignTokens.Radius.md)
    val fg = if (accent) Palette.primary else Palette.Text.primary
    val secondary = if (accent) Palette.primary else Palette.Text.tertiary
    Column(
        modifier
            .fillMaxWidth()
            .background(if (accent) Palette.primarySubtle else Palette.Background.card, shape)
            .border(0.5.dp, Palette.Border.subtle, shape)
            .padding(Spacing.md)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg)
            if (unit != null) Text(unit, style = MaterialTheme.typography.bodySmall, color = secondary)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = secondary)
    }
}

/** Days or weeks as bars, oldest first. Decorative: the screen says the total in words. */
@Composable
fun WeekBars(values: List<Int>, scaleMax: Int, height: Dp = 56.dp) {
    val brush = Aurora.bars()
    Row(
        Modifier.fillMaxWidth().height(height).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEach { v ->
            val h = maxOf(4.dp, height * (v.toFloat() / maxOf(scaleMax, 1)))
            Box(
                Modifier
                    .weight(1f)
                    .height(h)
                    .background(brush, RoundedCornerShape(DesignTokens.Radius.sm)),
            )
        }
    }
}

@Composable
fun Card(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(DesignTokens.Radius.lg)
    Box(
        Modifier
            .fillMaxWidth()
            .background(Palette.Background.card, shape)
            .border(0.5.dp, Palette.Border.subtle, shape)
            .padding(Spacing.lg),
    ) { content() }
}

/** What the connect card does: [ask] opens Health Connect's dialog, [openSettings] its own settings. */
class Connect(val refused: Boolean, val ask: () -> Unit, val openSettings: () -> Unit)

/**
 * Asks for Health Connect's permission to read steps. After two refusals Health Connect shows no
 * dialog, and the button would do nothing, so once it has been refused the card opens Health Connect.
 */
@Composable
fun ConnectCard(connect: Connect) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text(
                stringResource(R.string.connect_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text.primary,
            )
            Text(
                stringResource(if (connect.refused) R.string.connect_refused else R.string.connect_message),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Text.secondary,
            )
            Button(
                onClick = if (connect.refused) connect.openSettings else connect.ask,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                shape = RoundedCornerShape(DesignTokens.Radius.md),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.primary, contentColor = Palette.onPrimary),
            ) { Text(stringResource(if (connect.refused) R.string.open_health_connect else R.string.continue_button)) }
        }
    }
}

/** The one filled button on a screen. */
@Composable
fun PrimaryButton(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DesignTokens.Radius.md),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.primary, contentColor = Palette.onPrimary),
    ) { Text(title, modifier = Modifier.padding(vertical = Spacing.xs)) }
}

@Composable
fun InfoCard(title: String, message: String, action: Pair<String, () -> Unit>? = null) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Palette.Text.primary)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
            if (action != null) {
                TextButton(onClick = action.second) {
                    Text(action.first, fontWeight = FontWeight.SemiBold, color = Palette.primary)
                }
            }
        }
    }
}

/** A small − or + button, read out as its [description] rather than as the symbol. */
@Composable
fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(DesignTokens.Radius.md),
        modifier = Modifier.padding(start = Spacing.sm),
    ) {
        // The button reads as its description, "Fewer rounds", not as the symbol.
        Text(
            symbol,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) Palette.Text.primary else Palette.Text.tertiary,
            modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        )
    }
}

/** The ring: a track and a gradient arc from the top, as the iOS ProgressRing. Decorative: say the value in words. */
@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier) {
    // Compose follows the system's animation scale, so "Remove animations" stops this too.
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = "ring")
    val colors = Aurora.ring()
    val track = Aurora.ringTrack()
    Canvas(modifier) {
        val stroke = 12.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawCircle(track, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
        if (animated > 0f) {
            drawArc(
                brush = Brush.linearGradient(colors, start = Offset.Zero, end = Offset(size.width, size.height)),
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
    }
}
