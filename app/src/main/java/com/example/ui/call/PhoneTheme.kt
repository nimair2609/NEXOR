package com.example.ui.call

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Original Dark Navy & Electric Blue Material 3 palette for NEXOR's Phone, Contacts,
 * Recents, Keypad, Quick Call, and In-Call Calling Experience.
 */
object PhoneColors {
    val NavyBg = Color(0xFF050B1A)
    val NavyBgElevated = Color(0xFF081126)
    val NavySurface = Color(0xFF0B152C)
    val NavyCard = Color(0xFF102042)
    val NavyCardPressed = Color(0xFF162C59)
    val ElectricBlue = Color(0xFF2979FF)
    val ElectricBlueSoft = Color(0xFF448AFF)
    val AquaCyan = Color(0xFF00D2FF)
    val Border = Color(0xFF1E3769)
    val BorderBright = Color(0xFF2E549E)
    val TextPrimary = Color(0xFFF0F6FF)
    val TextSecondary = Color(0xFFB7C9E6)
    val TextMuted = Color(0xFF8CA3C7)
    val Green = Color(0xFF10E88A)
    val Red = Color(0xFFFF3D5A)
    val Amber = Color(0xFFFFB74D)
}

private val NexorPhoneColorScheme = darkColorScheme(
    primary = PhoneColors.ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = PhoneColors.NavyCard,
    onPrimaryContainer = PhoneColors.TextPrimary,
    secondary = PhoneColors.AquaCyan,
    onSecondary = PhoneColors.NavyBg,
    secondaryContainer = Color(0xFF0D284D),
    onSecondaryContainer = PhoneColors.AquaCyan,
    tertiary = PhoneColors.Green,
    onTertiary = PhoneColors.NavyBg,
    background = PhoneColors.NavyBg,
    onBackground = PhoneColors.TextPrimary,
    surface = PhoneColors.NavySurface,
    onSurface = PhoneColors.TextPrimary,
    surfaceVariant = PhoneColors.NavyCard,
    onSurfaceVariant = PhoneColors.TextMuted,
    outline = PhoneColors.Border,
    outlineVariant = PhoneColors.BorderBright,
    error = PhoneColors.Red,
    onError = Color.White
)

private val NexorPhoneTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        color = PhoneColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = PhoneColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = PhoneColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = PhoneColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = PhoneColors.TextMuted
    )
)

@Composable
fun NexorPhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NexorPhoneColorScheme,
        typography = NexorPhoneTypography,
        content = content
    )
}
