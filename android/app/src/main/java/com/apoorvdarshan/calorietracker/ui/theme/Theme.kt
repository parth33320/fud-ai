package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

private fun lightColors(themeColor: AppThemeColor) = lightColorScheme(
    primary = themeColor.start,
    onPrimary = AppColors.OnDark,
    secondary = themeColor.start,
    onSecondary = AppColors.OnDark,
    tertiary = themeColor.start,
    onTertiary = AppColors.OnDark,
    background = AppColors.AppBackgroundLight,
    onBackground = AppColors.OnLight,
    surface = AppColors.AppCardLight,
    onSurface = AppColors.OnLight,
    surfaceVariant = AppColors.AppCardLight,
    onSurfaceVariant = AppColors.MutedLight,
    outline = AppColors.DividerLight,
    outlineVariant = AppColors.DividerLight,
    // Closer to iPhone's red than Material's brick red, and still easy to read as text.
    error = Color(0xFFD92D20)
).withoutPurple()

private fun darkColors(themeColor: AppThemeColor, gray: Boolean) = darkColorScheme(
    primary = themeColor.start,
    onPrimary = AppColors.OnDark,
    secondary = themeColor.start,
    onSecondary = AppColors.OnDark,
    tertiary = themeColor.start,
    onTertiary = AppColors.OnDark,
    background = if (gray) Color(0xFF202124) else AppColors.AppBackgroundDark,
    onBackground = AppColors.OnDark,
    surface = if (gray) Color(0xFF303136) else AppColors.AppCardDark,
    onSurface = AppColors.OnDark,
    surfaceVariant = if (gray) Color(0xFF303136) else AppColors.AppCardDark,
    onSurfaceVariant = AppColors.MutedDark,
    outline = if (gray) Color(0xFF777980) else AppColors.DividerDark,
    outlineVariant = if (gray) Color(0xFF45464C) else AppColors.DividerDark,
    // Material's dark error colour is a pale pink; deleting should look red, as on iPhone.
    error = Color(0xFFFF453A),
    onError = AppColors.OnDark,
    errorContainer = Color(0xFF4A1E1C),
    onErrorContainer = AppColors.OnDark
).withoutPurple()

/** Material's own calendars, clocks, fields and progress bars are lavender unless these colours are set too. */
private fun ColorScheme.withoutPurple(): ColorScheme {
    val field = onSurface.copy(alpha = 0.06f).compositeOver(surface)
    val soft = primary.copy(alpha = 0.16f).compositeOver(surface)
    return copy(
        primaryContainer = soft,
        onPrimaryContainer = onSurface,
        secondaryContainer = soft,
        onSecondaryContainer = onSurface,
        tertiaryContainer = soft,
        onTertiaryContainer = onSurface,
        surfaceBright = surface,
        surfaceDim = background,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = field
    )
}

/**
 * Flare Mode: near-black surfaces and warm off-white text, with no blue-white glare for light
 * sensitivity. Text contrast is above 12:1 on every surface, past the 7:1 AAA level.
 */
private fun flareColors() = darkColorScheme(
    primary = Color(0xFFFFB454),
    onPrimary = Color(0xFF111111),
    secondary = Color(0xFFFFB454),
    onSecondary = Color(0xFF111111),
    tertiary = Color(0xFFFFB454),
    onTertiary = Color(0xFF111111),
    background = Color(0xFF0A0A0A),
    onBackground = Color(0xFFEFE8D8),
    surface = Color(0xFF181818),
    onSurface = Color(0xFFEFE8D8),
    surfaceVariant = Color(0xFF181818),
    onSurfaceVariant = Color(0xFFD2CABA),
    outline = Color(0xFF9A9486),
    outlineVariant = Color(0xFF5E5A50),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF111111),
    errorContainer = Color(0xFF4A1E1C),
    onErrorContainer = Color(0xFFEFE8D8)
).withoutPurple()
/**
 * Flare Mode on or off, provided at the root. Static on purpose: changing it recomposes the whole
 * screen, so everything that reads the accent from [AppColors] picks up the amber at once.
 */
val LocalFlareMode = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun FudAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeColor: AppThemeColor = AppThemeColor.FUD_PINK,
    grayDarkTheme: Boolean = false,
    flareMode: Boolean = false,
    content: @Composable () -> Unit
) {
    AppColors.setThemeColor(themeColor)
    AppColors.setFlareMode(flareMode)
    val colorScheme = when {
        flareMode -> flareColors()
        darkTheme -> darkColors(themeColor, grayDarkTheme)
        else -> lightColors(themeColor)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
