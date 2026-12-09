package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val NexorDarkColorScheme = darkColorScheme(
    primary = NexorNeonGreen,
    onPrimary = NexorBlack,
    primaryContainer = NexorNeonDeep,
    onPrimaryContainer = NexorNeonGlow,
    secondary = NexorEmerald,
    onSecondary = NexorBlack,
    secondaryContainer = NexorSurfaceLightCard,
    onSecondaryContainer = NexorNeonGreen,
    tertiary = NexorEmerald,
    onTertiary = NexorBlack,
    tertiaryContainer = NexorSurfaceCardElevated,
    onTertiaryContainer = NexorNeonGlow,
    background = NexorBlack,
    onBackground = NexorTextPrimary,
    surface = NexorSurfaceDark,
    onSurface = NexorTextPrimary,
    surfaceVariant = NexorSurfaceCard,
    onSurfaceVariant = NexorTextSecondary,
    outline = NexorSurfaceCardBorder,
    outlineVariant = Color(0xFF102A1B),
    error = NexorCrimson,
    onError = Color.White
)

private val NexorLightColorScheme = lightColorScheme(
    primary = NexorLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1F2DF),
    onPrimaryContainer = Color(0xFF003D1A),
    secondary = NexorLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F7EA),
    onSecondaryContainer = NexorLightSecondary,
    tertiary = NexorEmerald,
    onTertiary = Color.White,
    background = NexorLightBackground,
    onBackground = NexorLightText,
    surface = NexorLightSurface,
    onSurface = NexorLightText,
    surfaceVariant = NexorLightSurfaceCard,
    onSurfaceVariant = NexorLightTextSecondary,
    outline = NexorLightOutline,
    outlineVariant = Color(0xFFC5DFCF),
    error = NexorCrimson,
    onError = Color.White
)

val NexorShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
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
        shapes = NexorShapes,
        content = content
    )
}
