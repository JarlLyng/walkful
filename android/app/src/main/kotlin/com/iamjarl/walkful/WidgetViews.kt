package com.iamjarl.walkful

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.iamjarl.design.DesignTokens.ColorToken
import com.iamjarl.walkful.core.WidgetSnapshot
import java.time.LocalDate
import java.util.Locale
import java.time.format.TextStyle as DateStyle

/**
 * The widgets' colours, from the design tokens: the brand purple in light and lime in dark, on the
 * plain background, as the iOS widgets.
 */
private object WidgetColors {
    val tint = ColorProvider(day = ColorToken.Light.primary, night = ColorToken.Dark.primary)
    val track = ColorProvider(day = ColorToken.Light.primary.copy(alpha = 0.15f), night = ColorToken.Dark.primary.copy(alpha = 0.15f))
    val belowGoal = ColorProvider(day = ColorToken.Light.primary.copy(alpha = 0.5f), night = ColorToken.Dark.primary.copy(alpha = 0.5f))
    val background = ColorProvider(day = ColorToken.Light.Surface.default, night = ColorToken.Dark.Surface.default)
    val text = ColorProvider(day = ColorToken.Light.Text.primary, night = ColorToken.Dark.Text.primary)
    val secondary = ColorProvider(day = ColorToken.Light.Text.secondary, night = ColorToken.Dark.Text.secondary)
}

/** The sample the widget picker shows, the iOS widgets' placeholder. */
private fun sample() = WidgetSnapshot(
    steps = 4_760,
    goal = Settings.DEFAULT_GOAL,
    date = LocalDate.now(),
    week = listOf(5_200, 6_100, 7_400, 6_800, 8_100, 5_600, 4_760),
)

/** The language the widget's text is in: the app's, as its strings. */
private val Context.locale: Locale get() = resources.configuration.locales[0]

/** The frame every Walkful widget has: the system's rounded background, and a tap opens the app. */
private fun GlanceModifier.widgetFrame(description: String): GlanceModifier = this
    .fillMaxSize()
    .appWidgetBackground()
    .background(WidgetColors.background)
    .cornerRadius(android.R.dimen.system_app_widget_background_radius)
    .clickable(actionStartActivity<MainActivity>())
    .semantics { contentDescription = description }

/** Steps: today's ring, with the steps and the goal in it. */
class StepsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val shown = Widgets.shown(context)
        val goal = Settings(context).dailyGoal
        provideContent {
            val now by shown.collectAsState()
            val snapshot = now?.snapshot
            val today = now?.today ?: LocalDate.now()
            StepsContent(
                steps = snapshot?.stepsOn(today) ?: 0,
                goal = snapshot?.goal ?: goal,
                progress = snapshot?.progressOn(today) ?: 0.0,
            )
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sample = sample()
        provideContent { StepsContent(sample.steps, sample.goal, sample.progress) }
    }
}

@Composable
private fun StepsContent(steps: Int, goal: Int, progress: Double) {
    val context = LocalContext.current
    val locale = context.locale
    val label = context.getString(R.string.ring_label, steps.stepsFormatted(locale), goal.stepsFormatted(locale))
    Box(
        GlanceModifier.widgetFrame(label).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(ring(progress)),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(WidgetColors.tint),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                steps.stepsFormatted(locale),
                style = TextStyle(color = WidgetColors.text, fontSize = 22.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(
                context.getString(R.string.of_goal, goal.stepsFormatted(locale)),
                style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

/**
 * The ring in white, for the widget to tint with the brand colour of the phone's light or dark
 * theme: the track at a fifth of its strength and the progress from the top, clockwise. A widget
 * can't draw, so the ring is a picture.
 */
private fun ring(progress: Double): Bitmap {
    val size = 360
    val stroke = 24f
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val inset = stroke / 2
    val bounds = RectF(inset, inset, size - inset, size - inset)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        color = android.graphics.Color.WHITE
        alpha = 51
    }
    canvas.drawOval(bounds, paint)
    if (progress > 0) {
        paint.alpha = 255
        canvas.drawArc(bounds, -90f, (360 * progress.coerceAtMost(1.0)).toFloat(), false, paint)
    }
    return bitmap
}

/** This week: the last 7 days as bars, with the total and the average per day. */
class WeekWidget : GlanceAppWidget() {
    // The bars take the height the widget has.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val shown = Widgets.shown(context)
        val goal = Settings(context).dailyGoal
        provideContent {
            val now by shown.collectAsState()
            WeekContent(now?.snapshot ?: WidgetSnapshot(steps = 0, goal = goal, date = LocalDate.now()))
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sample = sample()
        provideContent { WeekContent(sample) }
    }
}

@Composable
private fun WeekContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val locale = context.locale
    val total = snapshot.weekTotal.stepsFormatted(locale)
    val average = snapshot.weekAverage.stepsFormatted(locale)
    val label = if (snapshot.week.isEmpty()) {
        context.getString(R.string.widget_week_open)
    } else {
        context.getString(R.string.widget_week_label, total, average)
    }
    Column(GlanceModifier.widgetFrame(label).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    context.getString(R.string.this_week),
                    style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp),
                    maxLines = 1,
                )
                Text(
                    context.getString(R.string.steps_count, total),
                    style = TextStyle(color = WidgetColors.text, fontSize = 20.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    context.getString(R.string.widget_avg_day),
                    style = TextStyle(color = WidgetColors.secondary, fontSize = 11.sp),
                    maxLines = 1,
                )
                Text(
                    average,
                    style = TextStyle(color = WidgetColors.tint, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        if (snapshot.week.isEmpty()) {
            Text(
                context.getString(R.string.widget_week_open),
                style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp),
            )
        } else {
            // The bars take the height the text leaves: 36dp of padding and spacing, and about 60dp of
            // text that grows with the reader's font size. Two rows are taller on some launchers than
            // others, so the bars follow the widget rather than a fixed height.
            val text = 60.dp * context.resources.configuration.fontScale
            WeekBars(snapshot, barHeight = (LocalSize.current.height - 36.dp - text).coerceIn(24.dp, 160.dp))
        }
    }
}

/**
 * Rounded bars, not capsules, as in the iOS widget: a bar barely taller than it is wide would read
 * as a dot. Full strength on a day at the goal, half below it.
 */
@Composable
private fun WeekBars(snapshot: WidgetSnapshot, barHeight: Dp) {
    val scaleMax = maxOf(snapshot.week.maxOrNull() ?: 0, snapshot.goal, 1)
    val locale = LocalContext.current.locale
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        // The gaps are padding in each day, not spacers: Glance draws at most 10 children in a row.
        snapshot.week.zip(snapshot.weekDates).forEach { (steps, date) ->
            Column(
                GlanceModifier.defaultWeight().padding(horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    GlanceModifier.fillMaxWidth().height(barHeight).background(WidgetColors.track).cornerRadius(4.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val fill = barHeight * (minOf(steps, scaleMax).toFloat() / scaleMax)
                    Box(
                        GlanceModifier
                            .fillMaxWidth()
                            .height(maxOf(fill, 3.dp))
                            .background(if (steps >= snapshot.goal) WidgetColors.tint else WidgetColors.belowGoal)
                            .cornerRadius(4.dp),
                    ) {}
                }
                Text(
                    date.dayOfWeek.getDisplayName(DateStyle.NARROW, locale),
                    style = TextStyle(color = WidgetColors.secondary, fontSize = 10.sp),
                    maxLines = 1,
                )
            }
        }
    }
}
