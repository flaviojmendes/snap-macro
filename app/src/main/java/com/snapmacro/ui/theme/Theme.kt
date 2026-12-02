package com.snapmacro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = BrutalRed,
    onPrimary = Color.White,
    primaryContainer = BrutalRedSoft,
    onPrimaryContainer = BrutalInk,
    secondary = BrutalUmber,
    onSecondary = Color.White,
    secondaryContainer = BrutalUmberSoft,
    onSecondaryContainer = BrutalInk,
    tertiary = BrutalInk,
    onTertiary = BrutalPaper,
    tertiaryContainer = BrutalSlate,
    onTertiaryContainer = BrutalInk,
    background = BrutalCanvas,
    onBackground = BrutalInk,
    surface = BrutalPaper,
    onSurface = BrutalInk,
    surfaceVariant = BrutalSlate,
    onSurfaceVariant = BrutalUmber,
    outline = BrutalInk,
    outlineVariant = BrutalUmber,
    error = BrutalRed,
    onError = Color.White,
    errorContainer = BrutalRedSoft,
    onErrorContainer = BrutalInk,
)

private val DarkColors = darkColorScheme(
    primary = BrutalRed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1B1C),
    onPrimaryContainer = Color(0xFFFFDAD9),
    secondary = Color(0xFFB7A5A8),
    onSecondary = BrutalInk,
    secondaryContainer = BrutalUmber,
    onSecondaryContainer = Color(0xFFF5ECEC),
    tertiary = BrutalCanvas,
    onTertiary = BrutalInk,
    tertiaryContainer = BrutalDarkSurfaceAlt,
    onTertiaryContainer = BrutalCanvas,
    background = BrutalDarkCanvas,
    onBackground = Color(0xFFF2F5F5),
    surface = BrutalDarkSurface,
    onSurface = Color(0xFFF2F5F5),
    surfaceVariant = BrutalDarkSurfaceAlt,
    onSurfaceVariant = BrutalSlate,
    outline = BrutalCanvas,
    outlineVariant = BrutalUmber,
    error = Color(0xFFFF6B6D),
    onError = BrutalInk,
    errorContainer = Color(0xFF4A1B1C),
    onErrorContainer = Color(0xFFFFDAD9),
)

@Composable
fun SnapMacroTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = SnapMacroTypography,
        content = content,
    )
}
