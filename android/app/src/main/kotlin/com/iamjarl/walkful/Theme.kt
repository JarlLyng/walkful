package com.iamjarl.walkful

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.iamjarl.design.DesignTokens
import com.iamjarl.design.DesignTokens.ColorToken

/**
 * Walkful's look on Android: the IAMJARL design tokens (com.iamjarl.design.DesignTokens, copied
 * unedited from iamjarl-design v1.41.0) with Material 3 carrying them, and the Aurora layer on top.
 */
@Composable
fun WalkfulTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = ColorToken.Dark.primary,
            onPrimary = ColorToken.Dark.onPrimary,
            background = ColorToken.Dark.Background.app,
            onBackground = ColorToken.Dark.Text.primary,
            surface = ColorToken.Dark.Surface.default,
            onSurface = ColorToken.Dark.Text.primary,
            onSurfaceVariant = ColorToken.Dark.Text.secondary,
            outline = ColorToken.Dark.Border.default,
            outlineVariant = ColorToken.Dark.Border.subtle,
            error = ColorToken.Dark.State.error,
        )
    } else {
        lightColorScheme(
            primary = ColorToken.Light.primary,
            onPrimary = ColorToken.Light.onPrimary,
            background = ColorToken.Light.Background.app,
            onBackground = ColorToken.Light.Text.primary,
            surface = ColorToken.Light.Surface.default,
            onSurface = ColorToken.Light.Text.primary,
            onSurfaceVariant = ColorToken.Light.Text.secondary,
            outline = ColorToken.Light.Border.default,
            outlineVariant = ColorToken.Light.Border.subtle,
            error = ColorToken.Light.State.error,
        )
    }
    MaterialTheme(colorScheme = colors, typography = DesignTokens.Typography.material3(), content = content)
}

/**
 * The Aurora layer: the gradients and glow drawn from the brand colours, the same values as the
 * iOS app's Tokens.Gradient (Walkful/Core/Theme/WalkfulTheme.swift). The first stop of each is the
 * brand primary from the tokens; the others are Aurora's own derived stops, as on iOS.
 */
object Aurora {
    private val pink = Color(0xFFE0529C)
    private val teal = Color(0xFF5DE0A6)
    private val blue = Color(0xFF37B6E9)

    /** The ring and hero accent. Light: purple to pink. Dark: lime to teal to blue. */
    @Composable
    fun ring(): List<Color> = DesignTokens.pick(
        listOf(ColorToken.Light.primary, pink, pink),
        listOf(ColorToken.Dark.primary, teal, blue),
        isSystemInDarkTheme(),
    )

    /** The fill of bars, top to bottom. */
    @Composable
    fun bars(): Brush = Brush.verticalGradient(
        DesignTokens.pick(
            listOf(ColorToken.Light.primary, pink),
            listOf(ColorToken.Dark.primary, blue),
            isSystemInDarkTheme(),
        ),
    )

    /** The screen's backdrop, a faint tint at the top fading to the app background. */
    @Composable
    fun backdrop(): Brush = Brush.verticalGradient(
        DesignTokens.pick(
            listOf(Color(0xFFFBF6FF), ColorToken.Light.Background.app),
            listOf(Color(0xFF15101F), ColorToken.Dark.Background.app),
            isSystemInDarkTheme(),
        ),
    )

    /** The bars on a shared image, from [top] to [bottom]: the dark colours always, as on iOS. */
    fun exportBars(top: Float, bottom: Float): Brush =
        Brush.verticalGradient(listOf(ColorToken.Dark.primary, blue), startY = top, endY = bottom)

    /** A shared image's backdrop, corner to corner: the dark colours always, as on iOS. */
    fun exportBackdrop(size: Size): Brush = Brush.linearGradient(
        listOf(Color(0xFF15101F), ColorToken.black),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )

    /** The ring's track: a derived UI value, black at 8% in light and white at 12% in dark. */
    @Composable
    fun ringTrack(): Color = DesignTokens.adaptive(
        ColorToken.black.copy(alpha = 0.08f),
        ColorToken.white.copy(alpha = 0.12f),
    )
}
