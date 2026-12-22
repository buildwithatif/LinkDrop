package com.linkdrop.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.linkdrop.app.domain.model.AppThemeMode

private val MinimalDarkColors = darkColorScheme(
    primary = MonoBlackText,
    onPrimary = MonoBlackBg,
    primaryContainer = MonoBlackSurfaceHigh,
    onPrimaryContainer = MonoBlackText,
    secondary = MonoBlackText,
    onSecondary = MonoBlackBg,
    secondaryContainer = MonoBlackSurfaceHigh,
    onSecondaryContainer = MonoBlackText,
    tertiary = StatusLive,
    background = MonoBlackBg,
    onBackground = MonoBlackText,
    surface = MonoBlackBg,
    onSurface = MonoBlackText,
    surfaceVariant = MonoBlackSurfaceHigh,
    onSurfaceVariant = MonoBlackMuted,
    surfaceContainerLowest = MonoBlackBg,
    surfaceContainerLow = MonoBlackSurface,
    surfaceContainer = MonoBlackSurface,
    surfaceContainerHigh = MonoBlackSurfaceHigh,
    surfaceContainerHighest = Color(0xFF222226),
    outline = MonoBlackLine,
    outlineVariant = MonoBlackLine,
    error = StatusErrorDark,
    onError = Color.Black,
    errorContainer = Color(0xFF1F1214),
    onErrorContainer = StatusErrorDark
)

private val MinimalLightColors = lightColorScheme(
    primary = MonoLightText,
    onPrimary = MonoLightBg,
    primaryContainer = MonoLightSurface,
    onPrimaryContainer = MonoLightText,
    secondary = MonoLightText,
    onSecondary = MonoLightBg,
    secondaryContainer = MonoLightSurface,
    onSecondaryContainer = MonoLightText,
    tertiary = StatusLive,
    background = MonoLightBg,
    onBackground = MonoLightText,
    surface = MonoLightBg,
    onSurface = MonoLightText,
    surfaceVariant = MonoLightSurface,
    onSurfaceVariant = MonoLightMuted,
    surfaceContainerLowest = MonoLightBg,
    surfaceContainerLow = MonoLightSurface,
    surfaceContainer = MonoLightSurface,
    surfaceContainerHigh = MonoLightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFE4E4E7),
    outline = MonoLightLine,
    outlineVariant = MonoLightLine,
    error = StatusErrorLight,
    onError = Color.White,
    errorContainer = Color(0xFFFEF2F2),
    onErrorContainer = StatusErrorLight
)

@Composable
fun LinkDropTheme(
    themeMode: AppThemeMode = AppThemeMode.OLED_DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current

    val colorScheme = when (themeMode) {
        AppThemeMode.OLED_DARK -> MinimalDarkColors
        AppThemeMode.LIGHT -> MinimalLightColors
        AppThemeMode.SYSTEM -> if (systemDark) MinimalDarkColors else MinimalLightColors
        AppThemeMode.MATERIAL_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) MinimalDarkColors else MinimalLightColors
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LinkDropTypography,
        content = content
    )
}
