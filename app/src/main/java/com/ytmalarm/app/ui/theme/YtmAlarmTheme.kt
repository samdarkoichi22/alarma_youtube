package com.ytmalarm.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object YtmAlarmColors {
    val Background = Color(0xFF0B0D12)
    val Surface = Color(0xFF151922)
    val SurfaceElevated = Color(0xFF1E2433)
    val PrimaryAccent = Color(0xFFFF4D5A)
    val SecondaryAccent = Color(0xFF3DDC97)
    val WarningAmber = Color(0xFFFFB020)
    val TextPrimary = Color(0xFFF3F5F9)
    val TextSecondary = Color(0xFF9AA4B2)
    val Outline = Color(0xFF2A3142)
}

private val YtmAlarmDarkColorScheme = darkColorScheme(
    primary = YtmAlarmColors.PrimaryAccent,
    onPrimary = YtmAlarmColors.TextPrimary,
    secondary = YtmAlarmColors.SecondaryAccent,
    onSecondary = YtmAlarmColors.Background,
    tertiary = YtmAlarmColors.WarningAmber,
    onTertiary = YtmAlarmColors.Background,
    background = YtmAlarmColors.Background,
    onBackground = YtmAlarmColors.TextPrimary,
    surface = YtmAlarmColors.Surface,
    onSurface = YtmAlarmColors.TextPrimary,
    surfaceVariant = YtmAlarmColors.SurfaceElevated,
    onSurfaceVariant = YtmAlarmColors.TextSecondary,
    outline = YtmAlarmColors.Outline,
    outlineVariant = YtmAlarmColors.Outline,
)

private val YtmAlarmTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 72.sp,
        lineHeight = 76.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
)

@Composable
fun YtmAlarmTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = YtmAlarmDarkColorScheme,
        typography = YtmAlarmTypography,
        content = content,
    )
}
