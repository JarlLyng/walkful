package com.iamjarl.walkful

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iamjarl.design.DesignTokens.ColorToken
import java.util.Locale

/**
 * A shareable image of the person's own progress, the iOS app's ShareCardView (#117): today, this
 * week, the streak, and with Pro the year. Drawn on the phone, and it leaves the phone only if the
 * person sends it somewhere.
 *
 * It looks the same for everyone: fixed colours, and a fixed scale, so neither dark mode, the
 * phone's screen nor its text size changes the picture.
 *
 * It says what happened and never that the person owes the app anything.
 */
data class ShareCard(
    val steps: Int,
    val goal: Int,
    /** This week's days so far, oldest first. */
    val week: List<Int>,
    val streak: Int,
    /** A year of days for the grid, oldest first, or empty to leave it out. */
    val year: List<Int>,
) {
    /** 4:5 with the year, square without it, or the free card would be mostly empty. */
    private val height = if (year.isEmpty()) 360 else 450

    /** The card at three times its size: 1080 by 1350, or 1080 by 1080. */
    fun render(context: Context): Bitmap {
        val density = Density(SCALE, fontScale = 1f)
        val size = Size(WIDTH * SCALE, height * SCALE)
        val image = ImageBitmap(size.width.toInt(), size.height.toInt())
        val measurer = TextMeasurer(createFontFamilyResolver(context), LocaleList(Locale.getDefault().toLanguageTag()), density, LayoutDirection.Ltr)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), size) {
            draw(context, measurer)
        }
        return image.asAndroidBitmap()
    }

    private fun DrawScope.draw(context: Context, measurer: TextMeasurer) {
        val res = context.resources
        fun text(value: String, size: Int, weight: FontWeight, alpha: Float, spacing: Float = 0f) = measurer.measure(
            value,
            TextStyle(
                color = ColorToken.white.copy(alpha = alpha),
                fontSize = size.sp,
                fontWeight = weight,
                letterSpacing = spacing.sp,
            ),
            softWrap = false,
        )

        val left = PADDING.dp.toPx()
        val content = size.width - left * 2
        val gap = 18.dp.toPx()
        drawRect(Aurora.exportBackdrop(size))

        // Today's steps, with "steps" on the same baseline.
        var y = left
        val number = text(steps.stepsFormatted(), 56, FontWeight.SemiBold, 1f)
        val unit = text(res.getString(R.string.card_steps), 20, FontWeight.Medium, 0.6f)
        drawText(number, topLeft = Offset(left, y))
        drawText(unit, topLeft = Offset(left + number.size.width + 6.dp.toPx(), y + number.firstBaseline - unit.firstBaseline))
        y += number.size.height + gap

        // How far that is towards the goal.
        val progress = if (goal > 0) (steps.toFloat() / goal).coerceIn(0f, 1f) else 0f
        val bar = 8.dp.toPx()
        drawRoundRect(ColorToken.white.copy(alpha = 0.12f), Offset(left, y), Size(content, bar), CornerRadius(bar / 2))
        if (progress > 0f) {
            val width = maxOf(content * progress, bar)
            drawRoundRect(Aurora.exportBars(y, y + bar), Offset(left, y), Size(width, bar), CornerRadius(bar / 2))
        }
        y += bar + gap
        val status = if (progress >= 1f) res.getString(R.string.card_goal_reached) else res.getString(R.string.of_goal, goal.stepsFormatted())
        y = line(text(status, 15, FontWeight.Medium, 0.7f), left, y) + gap

        if (week.isNotEmpty()) {
            y = line(text(res.getString(R.string.card_week), 11, FontWeight.SemiBold, 0.45f, spacing = 1f), left, y) + 6.dp.toPx()
            val chart = 54.dp.toPx()
            val space = 6.dp.toPx()
            val width = (content - space * (week.size - 1)) / week.size
            val scale = maxOf(week.max(), goal, 1)
            week.forEachIndexed { i, value ->
                val h = maxOf(4.dp.toPx(), chart * value / scale)
                drawRoundRect(
                    Aurora.exportBars(y + chart - h, y + chart),
                    Offset(left + i * (width + space), y + chart - h),
                    Size(width, h),
                    CornerRadius(3.dp.toPx()),
                )
            }
            y += chart + gap
        }

        if (year.isNotEmpty()) {
            val atGoal = year.count { it >= goal }
            val label = res.getQuantityString(R.plurals.card_days_at_goal, atGoal, atGoal)
            y = line(text(label, 11, FontWeight.SemiBold, 0.45f, spacing = 1f), left, y) + 6.dp.toPx()
            // One column per week, seven rows.
            val columns = (year.size + 6) / 7
            val space = 1.dp.toPx()
            val cell = (content - space * (columns - 1)) / columns
            year.forEachIndexed { i, value ->
                drawRoundRect(
                    cellColor(value),
                    Offset(left + (i / 7) * (cell + space), y + (i % 7) * (cell + space)),
                    Size(cell, cell),
                    CornerRadius(0.5.dp.toPx()),
                )
            }
        }

        val name = text("Walkful", 14, FontWeight.SemiBold, 0.75f)
        val bottom = size.height - left - name.size.height
        drawText(name, topLeft = Offset(size.width - left - name.size.width, bottom))
        if (streak > 0) {
            val label = text(res.getQuantityString(R.plurals.streak, streak, streak), 13, FontWeight.Medium, 0.6f)
            drawText(label, topLeft = Offset(left, bottom + name.firstBaseline - label.firstBaseline))
        }
    }

    /** Draws one line of text and returns where the next thing can start. */
    private fun DrawScope.line(text: TextLayoutResult, x: Float, y: Float): Float {
        drawText(text, topLeft = Offset(x, y))
        return y + text.size.height
    }

    private fun cellColor(steps: Int): Color = when {
        steps >= goal -> ColorToken.Dark.primary
        steps >= goal / 2 -> ColorToken.Dark.primary.copy(alpha = 0.35f)
        else -> ColorToken.white.copy(alpha = 0.09f)
    }

    private companion object {
        const val WIDTH = 360
        const val PADDING = 28
        const val SCALE = 3f
    }
}
