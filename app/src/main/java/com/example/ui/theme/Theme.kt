package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val ObsidianColorScheme = darkColorScheme(
    primary = CrimsonPrimary,
    onPrimary = Color.White,
    primaryContainer = CrimsonDark,
    onPrimaryContainer = Color.White,
    secondary = ImdbGold,
    onSecondary = Color(0xFF1A1200),
    secondaryContainer = Color(0xFF332700),
    onSecondaryContainer = ImdbGoldSoft,
    tertiary = SkyVote,
    onTertiary = Color(0xFF001E2B),
    background = DarkBg,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkCard,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkBg,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkCard,
    surfaceContainerHighest = DarkCardAlt,
    outline = DarkBorder,
    outlineVariant = Color(0xFF1F1F1F),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val AlabasterColorScheme = lightColorScheme(
    primary = CrimsonPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEE2E2),
    onPrimaryContainer = CrimsonDark,
    secondary = ImdbGold,
    onSecondary = Color(0xFF231700),
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightCardAlt,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightBg,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightCardAlt,
    surfaceContainerHighest = Color(0xFFE5E8F0),
    outline = LightBorder,
    outlineVariant = Color(0xFFEDF0F5),
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Immutable
data class CinemaExtendedColors(
    val isDark: Boolean,
    val goldBadge: Color,
    val goldBadgeText: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val cardElevated: Color,
    val mutedText: Color,
    val shimmerBase: Color,
    val shimmerHighlight: Color,
    val successBg: Color,
    val successText: Color,
    val smartBg: Color,
    val smartText: Color
)

private val DarkExtendedColors = CinemaExtendedColors(
    isDark = true,
    goldBadge = ImdbGold,
    goldBadgeText = Color(0xFF110C00),
    glassSurface = Color(0xE00C0C0C),
    glassBorder = Color(0x1FFFFFFF),
    cardElevated = DarkCard,
    mutedText = DarkTextSecondary,
    shimmerBase = Color(0xFF141414),
    shimmerHighlight = Color(0xFF292929),
    successBg = Color(0x2622C55E),
    successText = Color(0xFF86EFAC),
    smartBg = Color(0x2BE50914),
    smartText = Color(0xFFFF8A90)
)

private val LightExtendedColors = CinemaExtendedColors(
    isDark = false,
    goldBadge = ImdbGold,
    goldBadgeText = Color(0xFF110C00),
    glassSurface = Color(0xEBFFFFFF),
    glassBorder = Color(0x140F172A),
    cardElevated = LightCard,
    mutedText = LightTextSecondary,
    shimmerBase = Color(0xFFE9ECF2),
    shimmerHighlight = Color(0xFFF7F8FB),
    successBg = Color(0xFFDCFCE7),
    successText = Color(0xFF166534),
    smartBg = Color(0xFFFFEDD5),
    smartText = Color(0xFF9A3412)
)

val LocalCinemaColors = staticCompositionLocalOf { DarkExtendedColors }

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun AlgDeadTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ObsidianColorScheme else AlabasterColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalCinemaColors provides extendedColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
