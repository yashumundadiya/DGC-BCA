package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

private val LightColorScheme = lightColorScheme(
    primary = OxfordNavy,
    onPrimary = Color.White,
    primaryContainer = OxfordNavySoft,
    onPrimaryContainer = OxfordNavyDeep,
    secondary = AntiqueGoldDark,
    onSecondary = Color.White,
    secondaryContainer = AntiqueGoldWash,
    onSecondaryContainer = Color(0xFF4D3809),
    tertiary = OxfordNavyMuted,
    onTertiary = Color.White,
    background = AcademicIvory,
    onBackground = CharcoalInk,
    surface = AcademicWhite,
    onSurface = CharcoalInk,
    surfaceVariant = AcademicWarmSurface,
    onSurfaceVariant = SlateText,
    outline = AcademicBorder,
    outlineVariant = AcademicBorderSubtle,
    error = StatusDangerCrimson,
    onError = Color.White,
    errorContainer = StatusDangerWash,
    onErrorContainer = StatusDangerCrimson
)

private val DarkColorScheme = darkColorScheme(
    primary = AntiqueGoldLight,
    onPrimary = OxfordNavyDeep,
    primaryContainer = Color(0xFF213654),
    onPrimaryContainer = ParchmentText,
    secondary = AntiqueGold,
    onSecondary = OxfordNavyDeep,
    secondaryContainer = Color(0xFF332914),
    onSecondaryContainer = AntiqueGoldLight,
    tertiary = CoolSlateText,
    onTertiary = MidnightBg,
    background = MidnightBg,
    onBackground = ParchmentText,
    surface = MidnightSurface,
    onSurface = ParchmentText,
    surfaceVariant = MidnightSurfaceElevated,
    onSurfaceVariant = CoolSlateText,
    outline = MidnightBorder,
    outlineVariant = Color(0xFF1F2F46),
    error = Color(0xFFE68383),
    onError = Color(0xFF3D0C0D),
    errorContainer = Color(0xFF4D1D1E),
    onErrorContainer = Color(0xFFFFD6D6)
)

private val DgcShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun DgcBcaTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DgcTypography,
        shapes = DgcShapes,
        content = content
    )
}
