package lk.csetracker.pro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object CseColors {
    val Bg = Color(0xFF0B1620)
    val Card = Color(0xFF13222F)
    val CardElevated = Color(0xFF182C3D)
    val Line = Color(0xFF22364A)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF87A0B6)
    val Up = Color(0xFF3FCF9A)
    val Down = Color(0xFFFF7A7A)
    val Warn = Color(0xFFF2B84B)
    val Accent = Color(0xFF5AA9FF)
    val Violet = Color(0xFFB48CFF)
    val Cyan = Color(0xFF4FD1D9)
    val Orange = Color(0xFFFF9D5C)

    val AllocationPalette = listOf(Accent, Up, Warn, Down, Violet, Cyan, Orange)
}

private val CseDarkColorScheme = darkColorScheme(
    primary = CseColors.Accent,
    onPrimary = Color(0xFF04121F),
    primaryContainer = Color(0xFF193550),
    onPrimaryContainer = CseColors.Text,
    secondary = CseColors.Up,
    onSecondary = Color(0xFF042117),
    secondaryContainer = Color(0xFF14352B),
    onSecondaryContainer = CseColors.Up,
    tertiary = CseColors.Warn,
    onTertiary = Color(0xFF201500),
    background = CseColors.Bg,
    onBackground = CseColors.Text,
    surface = CseColors.Card,
    onSurface = CseColors.Text,
    surfaceVariant = CseColors.CardElevated,
    onSurfaceVariant = CseColors.Muted,
    outline = CseColors.Line,
    error = CseColors.Down,
    onError = Color(0xFF2B0909)
)

private val CseTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = CseColors.Text
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = CseColors.Text
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = CseColors.Accent
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = CseColors.Text
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = CseColors.Muted
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun CseTrackerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CseDarkColorScheme,
        typography = CseTypography,
        content = content
    )
}
