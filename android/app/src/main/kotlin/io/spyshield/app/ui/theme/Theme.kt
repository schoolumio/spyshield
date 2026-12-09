package io.spyshield.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SpyColors {
    val Navy = Color(0xFF0A1128)
    val NavyDeep = Color(0xFF060B1C)
    val Surface = Color(0xFF111B3A)
    val SurfaceHigh = Color(0xFF18254D)
    val Electric = Color(0xFF2F80FF)
    val ElectricSoft = Color(0xFF7DB0FF)
    val Green = Color(0xFF35D07F)
    val Yellow = Color(0xFFFFC53D)
    val Red = Color(0xFFFF5A5F)
    val Text = Color(0xFFEAF0FF)
    val Muted = Color(0xFFA3B3D9)
    val Outline = Color(0xFF2A3A6B)
    val Background = Brush.verticalGradient(listOf(NavyDeep, Navy, Color(0xFF0D1737)))
}

private val scheme = darkColorScheme(
    primary = SpyColors.Electric, onPrimary = Color.White,
    secondary = SpyColors.ElectricSoft, background = SpyColors.Navy, onBackground = SpyColors.Text,
    surface = SpyColors.Surface, onSurface = SpyColors.Text, surfaceVariant = SpyColors.SurfaceHigh,
    onSurfaceVariant = SpyColors.Muted, outline = SpyColors.Outline, error = SpyColors.Red,
)

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
)

/** The product is deliberately dark-only: a security surface with consistent contrast. */
@Composable
fun SpyShieldTheme(content: @Composable () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val unused = isSystemInDarkTheme()
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
