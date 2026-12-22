package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = WdPrimary,
    onPrimary = Color.White,
    primaryContainer = WdPrimaryContainer,
    onPrimaryContainer = WdOnPrimaryContainer,
    secondary = WdSecondary,
    onSecondary = Color.White,
    secondaryContainer = WdSecondaryContainer,
    tertiary = WdTertiary,
    error = WdError,
    onError = Color.White,
    background = WdDarkBackground,
    onBackground = WdDarkOnSurface,
    surface = WdDarkSurface,
    onSurface = WdDarkOnSurface,
    surfaceVariant = WdDarkSurfaceContainer,
    onSurfaceVariant = WdDarkOnSurfaceVariant,
    surfaceContainer = WdDarkSurfaceContainer,
    outline = WdDarkOutline,
    outlineVariant = WdDarkOutline
)

private val LightColorScheme = lightColorScheme(
    primary = WdPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = WdSecondary,
    onSecondary = Color.White,
    tertiary = WdTertiary,
    error = WdError,
    background = WdLightBackground,
    onBackground = WdLightOnSurface,
    surface = WdLightSurface,
    onSurface = WdLightOnSurface,
    surfaceVariant = WdLightSurfaceContainer,
    onSurfaceVariant = WdLightOnSurfaceVariant,
    surfaceContainer = WdLightSurfaceContainer,
    outline = WdLightOutline,
    outlineVariant = WdLightOutline
)

@Composable
fun WdNotesTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
