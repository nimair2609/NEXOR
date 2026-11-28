package com.example.ui.theme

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

private val NexorDarkColorScheme = darkColorScheme(
    primary = NexorCyan,
    onPrimary = NexorObsidian,
    primaryContainer = NexorSurfaceCard,
    onPrimaryContainer = NexorCyanGlow,
    secondary = NexorElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = NexorSurfaceLightCard,
    onSecondaryContainer = NexorCyan,
    tertiary = NexorViolet,
    onTertiary = Color.White,
    background = NexorObsidian,
    onBackground = NexorTextPrimary,
    surface = NexorSurfaceDark,
    onSurface = NexorTextPrimary,
    surfaceVariant = NexorSurfaceCard,
    onSurfaceVariant = NexorTextSecondary,
    outline = NexorSurfaceCardBorder,
    error = NexorCrimson,
    onError = Color.White
)

private val NexorLightColorScheme = lightColorScheme(
    primary = NexorLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF004B7A),
    secondary = NexorCobalt,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = NexorCobalt,
    tertiary = NexorViolet,
    onTertiary = Color.White,
    background = NexorLightBackground,
    onBackground = NexorLightText,
    surface = NexorLightSurface,
    onSurface = NexorLightText,
    surfaceVariant = Color(0xFFEAF2FF),
    onSurfaceVariant = Color(0xFF334155),
    outline = Color(0xFF94A3B8),
    error = NexorCrimson,
    onError = Color.White
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true, // Default to futuristic dark aesthetic
    dynamicColor: Boolean = false, // Keep signature NEXOR cyan/electric brand aesthetic
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> NexorDarkColorScheme
        else -> NexorLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
