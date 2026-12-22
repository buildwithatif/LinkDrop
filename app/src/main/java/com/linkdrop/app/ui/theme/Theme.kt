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

private val OledDarkColors = darkColorScheme(
    primary = SignalGreen,
    onPrimary = Color(0xFF04210F),
    primaryContainer = SignalGreenContainer,
    onPrimaryContainer = SignalGreenOnContainer,
    secondary = OledTextPrimary,
    onSecondary = OledBg,
    secondaryContainer = OledSurfaceHigh,
    onSecondaryContainer = OledTextPrimary,
    tertiary = SignalAmber,
    background = OledBg,
    onBackground = OledTextPrimary,
    surface = OledBg,
    onSurface = OledTextPrimary,
    surfaceVariant = OledSurfaceHigh,
    onSurfaceVariant = OledTextMuted,
    surfaceContainerLowest = OledBg,
    surfaceContainerLow = OledSurface,
    surfaceContainer = OledSurface,
    surfaceContainerHigh = OledSurfaceHigh,
    surfaceContainerHighest = Color(0xFF232329),
    outline = OledBorder,
    outlineVariant = OledBorder,
    error = SignalRed,
    onError = Color.White,
    errorContainer = SignalRedContainer,
    onErrorContainer = SignalRedOnContainer
)

private val CrispLightColors = lightColorScheme(
    primary = SignalGreenDark,
    onPrimary = Color.White,
    primaryContainer = LightGreenContainer,
    onPrimaryContainer = LightGreenOnContainer,
    secondary = LightTextPrimary,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceHigh,
    onSecondaryContainer = LightTextPrimary,
    tertiary = SignalAmber,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightBg,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightTextMuted,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceHigh,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFEAEAEF),
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = LightRed,
    onError = Color.White,
    errorContainer = LightRedContainer,
    onErrorContainer = LightRedOnContainer
)

@Composable
fun LinkDropTheme(
    themeMode: AppThemeMode = AppThemeMode.OLED_DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current

    val colorScheme = when (themeMode) {
        AppThemeMode.OLED_DARK -> OledDarkColors
        AppThemeMode.LIGHT -> CrispLightColors
        AppThemeMode.SYSTEM -> if (systemDark) OledDarkColors else CrispLightColors
        AppThemeMode.MATERIAL_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) OledDarkColors else CrispLightColors
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LinkDropTypography,
        content = content
    )
}
