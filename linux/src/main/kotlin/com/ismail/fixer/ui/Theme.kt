package com.ismail.fixer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Та же визуальная палитра, что и у адаптивного сайта Fixer. */
private val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAF1FF),
    onPrimaryContainer = Color(0xFF1D4ED8),
    secondary = Color(0xFF64748B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EDFF),
    onSecondaryContainer = Color(0xFF1D56C7),
    tertiary = Color(0xFF9A5B06),
    tertiaryContainer = Color(0xFFFFF2D6),
    onTertiaryContainer = Color(0xFF9A5B06),
    background = Color(0xFFF4F7FC),
    onBackground = Color(0xFF1B2638),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B2638),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceTint = Color.Transparent,
    outline = Color(0xFFDFE6F0),
    outlineVariant = Color(0xFFC7D2E1),
    error = Color(0xFFC92A2A),
    onError = Color.White,
    errorContainer = Color(0xFFFFF1F1),
    onErrorContainer = Color(0xFF9F2424),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2F6FDD),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF192C49),
    onPrimaryContainer = Color(0xFFC7DBFF),
    secondary = Color(0xFF9AA9BC),
    onSecondary = Color(0xFF101925),
    secondaryContainer = Color(0xFF192F50),
    onSecondaryContainer = Color(0xFF94B8FF),
    tertiary = Color(0xFFF7C769),
    tertiaryContainer = Color(0xFF392D17),
    onTertiaryContainer = Color(0xFFF7C769),
    background = Color(0xFF0C121C),
    onBackground = Color(0xFFE4EBF5),
    surface = Color(0xFF151E2B),
    onSurface = Color(0xFFE4EBF5),
    surfaceVariant = Color(0xFF151E2B),
    onSurfaceVariant = Color(0xFF9AA9BC),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF2A384A),
    outlineVariant = Color(0xFF40516A),
    error = Color(0xFFFF9696),
    onError = Color(0xFF351D24),
    errorContainer = Color(0xFF391F27),
    onErrorContainer = Color(0xFFFFC2C2),
)

private val FixerShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
)

private val FixerTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 31.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 23.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    ),
)

@Composable
fun fixerCardColors(): CardColors = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surface,
)

@Composable
fun FixerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        shapes = FixerShapes,
        typography = FixerTypography,
        content = content,
    )
}
