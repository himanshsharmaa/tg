package com.astr.uncle.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = BrandWhite, // Primary button bg in dark is white
    onPrimary = BrandNavy, // Primary button text in dark is Navy
    secondary = BrandDarkElevated, // Secondary button bg
    onSecondary = BrandWhite, // Secondary button text
    tertiary = ColorAccentDark,
    background = BrandDarkBg,
    surface = BrandDarkCard,
    surfaceVariant = BrandDarkSecondaryBg,
    onBackground = BrandDarkTextPrimary,
    onSurface = BrandDarkTextPrimary,
    onSurfaceVariant = BrandDarkTextSecondary,
    error = ColorError,
    onError = BrandWhite,
    outline = BrandDarkBorder
)

private val LightColorScheme = lightColorScheme(
    primary = BrandNavy, // Primary button bg in light is Navy
    onPrimary = BrandWhite, // Primary button text
    secondary = BrandLightSecondaryBtn, // Secondary button bg
    onSecondary = BrandNavy, // Secondary button text
    tertiary = ColorAccentLight,
    background = BrandLightBg,
    surface = BrandLightCard,
    surfaceVariant = BrandLightSecondaryBtn,
    onBackground = BrandNavy,
    onSurface = BrandNavy,
    onSurfaceVariant = BrandLightTextSecondary,
    error = ColorError,
    onError = BrandWhite,
    outline = BrandLightBorder
)

@Composable
fun UncleTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val targetColors = if (darkTheme) DarkColorScheme else LightColorScheme
    
    // Smooth transition mapping for all colors
    val primary by animateColorAsState(targetColors.primary, tween(300), label = "primary")
    val onPrimary by animateColorAsState(targetColors.onPrimary, tween(300), label = "onPrimary")
    val secondary by animateColorAsState(targetColors.secondary, tween(300), label = "secondary")
    val onSecondary by animateColorAsState(targetColors.onSecondary, tween(300), label = "onSecondary")
    val tertiary by animateColorAsState(targetColors.tertiary, tween(300), label = "tertiary")
    val background by animateColorAsState(targetColors.background, tween(300), label = "background")
    val surface by animateColorAsState(targetColors.surface, tween(300), label = "surface")
    val surfaceVariant by animateColorAsState(targetColors.surfaceVariant, tween(300), label = "surfaceVariant")
    val onBackground by animateColorAsState(targetColors.onBackground, tween(300), label = "onBackground")
    val onSurface by animateColorAsState(targetColors.onSurface, tween(300), label = "onSurface")
    val onSurfaceVariant by animateColorAsState(targetColors.onSurfaceVariant, tween(300), label = "onSurfaceVariant")
    val error by animateColorAsState(targetColors.error, tween(300), label = "error")
    val onError by animateColorAsState(targetColors.onError, tween(300), label = "onError")
    val outline by animateColorAsState(targetColors.outline, tween(300), label = "outline")

    val colorScheme = ColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = targetColors.primaryContainer,
        onPrimaryContainer = targetColors.onPrimaryContainer,
        inversePrimary = targetColors.inversePrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = targetColors.secondaryContainer,
        onSecondaryContainer = targetColors.onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = targetColors.onTertiary,
        tertiaryContainer = targetColors.tertiaryContainer,
        onTertiaryContainer = targetColors.onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = targetColors.surfaceTint,
        inverseSurface = targetColors.inverseSurface,
        inverseOnSurface = targetColors.inverseOnSurface,
        error = error,
        onError = onError,
        errorContainer = targetColors.errorContainer,
        onErrorContainer = targetColors.onErrorContainer,
        outline = outline,
        outlineVariant = targetColors.outlineVariant,
        scrim = targetColors.scrim,
        surfaceBright = targetColors.surfaceBright,
        surfaceContainer = targetColors.surfaceContainer,
        surfaceContainerHigh = targetColors.surfaceContainerHigh,
        surfaceContainerHighest = targetColors.surfaceContainerHighest,
        surfaceContainerLow = targetColors.surfaceContainerLow,
        surfaceContainerLowest = targetColors.surfaceContainerLowest,
        surfaceDim = targetColors.surfaceDim
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = Shapes,
        content = content
    )
}
