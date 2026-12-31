package com.moneylens.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneylens.app.R

/*
 * MoneyLens design system ("Midnight Lens").
 * Midnight navy base, one mint brand accent, lavender for intelligence/AI, and a fixed semantic palette
 * for money: income green, spending coral, transfers blue, investments lavender, EMIs amber.
 * The same semantic colours are used in every chart, pill and avatar so meaning never shifts between screens.
 */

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
    val brand: Color,
    val brandDeep: Color,
    val lavender: Color,
    val info: Color,
    val stroke: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val glow: Color,
    val canvasTop: Color,
    val dark: Boolean,
)

/** RupeeThread brand tokens (docs/brand/BRAND_BOOK.md). Contrast checked against Midnight and Card. */
object Palette {
    val Midnight = Color(0xFF0B1525)      // Midnight background
    val Midnight2 = Color(0xFF101C2E)     // Secondary background
    val Surface = Color(0xFF162235)       // Elevated card
    val SurfaceHigh = Color(0xFF1C2B42)   // Raised card (derived)
    val Stroke = Color(0xFF294052)        // Border (decorative)
    val Mint = Color(0xFF4CE5BA)          // Primary mint, "Thread"
    val Teal = Color(0xFF0D9488)          // Deep emerald
    val Accent = Color(0xFF7FFFE2)        // Bright accent (sparingly)
    val Lavender = Color(0xFFA89CFF)      // Supporting lavender
    val Ink = Color(0xFF0B1525)
    val Cloud = Color(0xFFF8FAFC)         // Primary text
    val Slate = Color(0xFF9EB8C9)         // Secondary text
}

private val DarkFin = FinColors(
    income = Color(0xFF34D399), expense = Color(0xFFFB7185), warning = Color(0xFFFBBF24), transfer = Color(0xFF60A5FA),
    investment = Palette.Lavender, debt = Color(0xFFFFB86B), muted = Palette.Slate,
    card = Palette.Surface, cardHigh = Palette.SurfaceHigh,
    brand = Palette.Mint, brandDeep = Palette.Teal, lavender = Palette.Lavender, info = Color(0xFF6FD3F7),
    stroke = Palette.Stroke, heroStart = Color(0xFF0E3A38), heroEnd = Color(0xFF14213A), glow = Color(0x334CE5BA),
    canvasTop = Palette.Midnight2, dark = true,
)
private val LightFin = FinColors(
    // Tones darkened to keep ≥ 4.5:1 contrast for small text on white (WCAG AA).
    income = Color(0xFF006947), expense = Color(0xFFAD213B), warning = Color(0xFF7F4A09), transfer = Color(0xFF2357C0),
    investment = Color(0xFF5A43BC), debt = Color(0xFFA14B0E), muted = Color(0xFF4D5E73),
    card = Color(0xFFFFFFFF), cardHigh = Color(0xFFF1F4F9),
    brand = Color(0xFF00684F), brandDeep = Color(0xFF07654E), lavender = Color(0xFF5A43BC), info = Color(0xFF005F7B),
    stroke = Color(0xFFE3E8F0), heroStart = Color(0xFFDDF7EE), heroEnd = Color(0xFFEEF1FF), glow = Color(0x220E9F7A),
    canvasTop = Color(0xFFEFF5F4), dark = false,
)

val LocalFin = staticCompositionLocalOf { DarkFin }
/** When true, all amounts render as ₹ •••• (privacy mode). */
val LocalPrivacy = staticCompositionLocalOf { false }
/** Compact density shrinks paddings and row heights. */
val LocalCompact = staticCompositionLocalOf { false }

private val DarkScheme = darkColorScheme(
    primary = Palette.Mint, onPrimary = Color(0xFF00281E), primaryContainer = Color(0xFF0D3B33), onPrimaryContainer = Color(0xFFB4F5E2),
    secondary = Palette.Lavender, onSecondary = Color(0xFF1C1250), secondaryContainer = Color(0xFF2A2456), onSecondaryContainer = Color(0xFFE3DEFF),
    tertiary = Color(0xFF7AA7FF),
    background = Palette.Midnight, onBackground = Palette.Cloud,
    surface = Palette.Midnight, onSurface = Palette.Cloud, surfaceVariant = Palette.SurfaceHigh, onSurfaceVariant = Color(0xFFB4BFD2),
    surfaceContainerLowest = Color(0xFF070D19), surfaceContainerLow = Color(0xFF0F1828), surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.SurfaceHigh, surfaceContainerHighest = Color(0xFF22304C),
    outline = Color(0xFF3A4A68), outlineVariant = Palette.Stroke, error = Color(0xFFFF6B7A), onError = Color(0xFF3A0008),
    inverseSurface = Palette.Cloud, inverseOnSurface = Palette.Ink, scrim = Color(0xCC000000),
)
private val LightScheme = lightColorScheme(
    primary = Color(0xFF00684F), onPrimary = Color.White, primaryContainer = Color(0xFFCFF5E8), onPrimaryContainer = Color(0xFF00382B),
    secondary = Color(0xFF6E56CF), onSecondary = Color.White, secondaryContainer = Color(0xFFE9E4FF), onSecondaryContainer = Color(0xFF22145E),
    tertiary = Color(0xFF2F6FE0),
    background = Color(0xFFF5F7FB), onBackground = Palette.Ink,
    surface = Color(0xFFF5F7FB), onSurface = Palette.Ink, surfaceVariant = Color(0xFFEAEEF5), onSurfaceVariant = Color(0xFF475467),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAFBFD), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF1F4F9), surfaceContainerHighest = Color(0xFFE6EBF3),
    outline = Color(0xFFCBD3DF), outlineVariant = Color(0xFFE3E8F0), error = Color(0xFFD92D3F),
)

/** Plus Jakarta Sans (SIL Open Font License), bundled as static weights. */
val Jakarta = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

private fun t(size: Int, weight: FontWeight, line: Int, tracking: Double = 0.0) =
    TextStyle(fontFamily = Jakarta, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.sp)

/** Type scale: expressive display for money, crisp body for lists, small caps-like labels. */
val AppTypography = Typography(
    // Four roles with separate sizes for totals, section titles, reading and captions.
    displayLarge = t(36, FontWeight.Bold, 44, -0.8),
    displayMedium = t(32, FontWeight.Bold, 40, -0.6),
    displaySmall = t(32, FontWeight.Bold, 40, -0.6),
    headlineLarge = t(24, FontWeight.Bold, 32, -0.3),
    headlineMedium = t(24, FontWeight.Bold, 32, -0.3),
    headlineSmall = t(20, FontWeight.Bold, 26),
    titleLarge = t(20, FontWeight.Bold, 26),
    titleMedium = t(16, FontWeight.Bold, 22),
    titleSmall = t(14, FontWeight.Bold, 20),
    bodyLarge = t(16, FontWeight.Normal, 24),
    bodyMedium = t(14, FontWeight.Normal, 20),
    bodySmall = t(13, FontWeight.Normal, 18),
    labelLarge = t(14, FontWeight.Bold, 20),
    labelMedium = t(12, FontWeight.Bold, 16),
    labelSmall = t(12, FontWeight.Normal, 16),
)

/** Tabular figures so amounts align in columns. Merge into any style that shows money. */
val NumberStyle = TextStyle(fontFamily = Jakarta, fontFeatureSettings = "tnum")

/** 4-point spacing scale. */
object Space {
    val xxs: Dp = 4.dp; val xs: Dp = 8.dp; val sm: Dp = 12.dp; val md: Dp = 16.dp; val lg: Dp = 20.dp; val xl: Dp = 24.dp; val xxl: Dp = 32.dp
    /** Horizontal screen margin. */
    val screen: Dp = 16.dp
}

object Radius {
    val chip = RoundedCornerShape(50)
    val sm = RoundedCornerShape(12.dp)
    val md = RoundedCornerShape(16.dp)
    val lg = RoundedCornerShape(24.dp)
    val xl = RoundedCornerShape(24.dp)
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(24.dp),
)

enum class ThemeMode(val label: String) { SYSTEM("Match phone"), DARK("Dark"), LIGHT("Light") }

@Composable
fun MoneyLensTheme(
    privacy: Boolean = false,
    themeMode: ThemeMode = ThemeMode.DARK,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    CompositionLocalProvider(
        LocalFin provides (if (dark) DarkFin else LightFin),
        LocalPrivacy provides privacy,
        LocalCompact provides compact,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
