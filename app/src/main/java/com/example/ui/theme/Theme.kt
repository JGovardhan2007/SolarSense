package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = SolarAmber,
    onPrimary = SolarOnyx,
    primaryContainer = SolarWarmCream,
    onPrimaryContainer = SolarOnyx,
    secondary = SolarGold,
    onSecondary = SolarOnyx,
    secondaryContainer = SolarWarmCream,
    onSecondaryContainer = SolarOnyx,
    tertiary = SolarElectricGlow,
    onTertiary = SolarOnyx,
    background = SolarWhite,
    onBackground = SolarOnyx,
    surface = SolarWhite,
    onSurface = SolarOnyx,
    surfaceVariant = SolarSlate,
    onSurfaceVariant = SolarCharcoal,
    outline = SolarCardBorder,
    error = SolarWarningOrange,
    onError = SolarWhite
)

private val DarkColorScheme = darkColorScheme(
    primary = SolarGold,
    onPrimary = SolarOnyx,
    primaryContainer = SolarOnyx,
    onPrimaryContainer = SolarWarmCream,
    secondary = SolarAmber,
    onSecondary = SolarOnyx,
    background = SolarOnyx,
    onBackground = SolarWhite,
    surface = Color(0xFF1E2430),
    onSurface = SolarWhite,
    surfaceVariant = Color(0xFF283040),
    onSurfaceVariant = Color(0xFFD1D5DB),
    outline = Color(0x33FFFFFF)
)

@Composable
fun SolarSenseTheme(
    darkTheme: Boolean = false, // Default to crisp high-contrast white & gold per requirements
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = colorScheme.background.toArgb()
                window.navigationBarColor = colorScheme.background.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
