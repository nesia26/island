package com.hyperpulse.island.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val HyperCyan = Color(0xFF38BDF8)
val HyperEmerald = Color(0xFF34D399)
val HyperAmber = Color(0xFFFBBF24)
val HyperRose = Color(0xFFFB7185)
val HyperSlateBg = Color(0xFF0B0F17)
val HyperCardDark = Color(0xFF131926)
val HyperCardLight = Color(0xFFFFFFFF)
val HyperLightBg = Color(0xFFF3F6FB)

private val DarkColors = darkColorScheme(
    primary = HyperCyan,
    secondary = HyperEmerald,
    tertiary = HyperAmber,
    background = HyperSlateBg,
    surface = HyperCardDark,
    surfaceVariant = Color(0xFF1C2436),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    secondary = Color(0xFF059669),
    tertiary = Color(0xFFD97706),
    background = HyperLightBg,
    surface = HyperCardLight,
    surfaceVariant = Color(0xFFE6ECF5),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
)

@Composable
fun HyperPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
