package com.moneylens.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class FinColors(
    val income: Color,
    val expense: Color,
    val warning: Color,
    val transfer: Color,
    val investment: Color,
    val debt: Color,
    val muted: Color,
    val card: Color,
    val cardHigh: Color,
)

private val DarkFin = FinColors(
    income = Color(0xFF3DD68C), expense = Color(0xFFFF7A6B), warning = Color(0xFFF5B83D), transfer = Color(0xFF8AB4F8),
    investment = Color(0xFFB18CFF), debt = Color(0xFFFFA26B), muted = Color(0xFF98A2B3), card = Color(0xFF161B22), cardHigh = Color(0xFF1E2530),
)
private val LightFin = FinColors(
    income = Color(0xFF0F9D58), expense = Color(0xFFD64535), warning = Color(0xFFB7791F), transfer = Color(0xFF2B6CB0),
    investment = Color(0xFF6B46C1), debt = Color(0xFFC05621), muted = Color(0xFF667085), card = Color(0xFFFFFFFF), cardHigh = Color(0xFFF1F3F6),
)

val LocalFin = staticCompositionLocalOf { DarkFin }
/** When true, all amounts render as ₹ •••• (privacy mode). */
val LocalPrivacy = staticCompositionLocalOf { false }

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF2BC4A3), onPrimary = Color(0xFF00201A), primaryContainer = Color(0xFF0D3B33), onPrimaryContainer = Color(0xFFB4F2E2),
    secondary = Color(0xFF8AB4F8), background = Color(0xFF0E1116), onBackground = Color(0xFFE9EDF2),
    surface = Color(0xFF0E1116), onSurface = Color(0xFFE9EDF2), surfaceVariant = Color(0xFF1E2530), onSurfaceVariant = Color(0xFFB4BCC8),
    surfaceContainer = Color(0xFF161B22), surfaceContainerHigh = Color(0xFF1E2530), surfaceContainerLow = Color(0xFF12161C),
    outline = Color(0xFF3A4350), outlineVariant = Color(0xFF262D38), error = Color(0xFFFF6B6B),
)
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0F8F78), onPrimary = Color.White, primaryContainer = Color(0xFFCFF5EC), onPrimaryContainer = Color(0xFF00382E),
    secondary = Color(0xFF2B6CB0), background = Color(0xFFF7F8FA), onBackground = Color(0xFF101828),
    surface = Color(0xFFF7F8FA), onSurface = Color(0xFF101828), surfaceVariant = Color(0xFFEAECF0), onSurfaceVariant = Color(0xFF475467),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF1F3F6), surfaceContainerLow = Color(0xFFFAFBFC),
    outline = Color(0xFFD0D5DD), outlineVariant = Color(0xFFEAECF0),
)

private val base = Typography()
private val AppTypography = base.copy(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = base.labelSmall.copy(letterSpacing = 0.6.sp),
)

val NumberStyle = TextStyle(fontFamily = FontFamily.Default, fontFeatureSettings = "tnum")

@Composable
fun MoneyLensTheme(privacy: Boolean = false, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalFin provides (if (dark) DarkFin else LightFin), LocalPrivacy provides privacy) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = AppTypography, content = content)
    }
}
