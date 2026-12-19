package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.unit.dp

@Immutable
data class StockPulseExtendedColors(
    val headerBg: Color,
    val headerAccentText: Color,
    val brandSoft: Color,
    val brandBadgeText: Color,
    val bulkBlue: Color,
    val bulkSoft: Color,
    val bulkBadgeText: Color,
    val warn: Color,
    val warnSoft: Color,
    val warnBorder: Color,
    val warnBadgeText: Color,
    val sellerBg: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerTileBg: Color,
    val dangerBorder: Color,
    val dangerBadgeText: Color,
    val whatsapp: Color,
    val cardBorder: Color,
    val surfaceAlt: Color,
    val mutedText: Color,
    val mutedBadgeBg: Color,
    val mutedBadgeText: Color,
)

private val LightExtendedColors = StockPulseExtendedColors(
    headerBg = EmeraldDark,
    headerAccentText = EmeraldMintText,
    brandSoft = EmeraldSoft,
    brandBadgeText = EmeraldBadgeText,
    bulkBlue = BlueBulk,
    bulkSoft = BlueSoft,
    bulkBadgeText = BlueBadgeText,
    warn = AmberWarn,
    warnSoft = AmberSoft,
    warnBorder = AmberBorder,
    warnBadgeText = AmberBadgeText,
    sellerBg = AmberSeller,
    danger = RedDanger,
    dangerSoft = RedSoft,
    dangerTileBg = RedTileBg,
    dangerBorder = RedBorder,
    dangerBadgeText = RedBadgeText,
    whatsapp = WhatsAppGreen,
    cardBorder = SlateBorder,
    surfaceAlt = SlateSurfaceAlt,
    mutedText = SlateMuted,
    mutedBadgeBg = SlateBorder,
    mutedBadgeText = SlateBadgeText,
)

private val DarkExtendedColors = StockPulseExtendedColors(
    headerBg = Color(0xFF042F24),
    headerAccentText = EmeraldMintText,
    brandSoft = Color(0xFF0D3326),
    brandBadgeText = Color(0xFF6EE7B7),
    bulkBlue = Color(0xFF3B82F6),
    bulkSoft = Color(0xFF172554),
    bulkBadgeText = Color(0xFF93C5FD),
    warn = Color(0xFFF59E0B),
    warnSoft = Color(0xFF3B2606),
    warnBorder = Color(0xFFB45309),
    warnBadgeText = Color(0xFFFCD34D),
    sellerBg = AmberSeller,
    danger = Color(0xFFEF4444),
    dangerSoft = Color(0xFF3F1515),
    dangerTileBg = Color(0xFF2B1414),
    dangerBorder = Color(0xFF991B1B),
    dangerBadgeText = Color(0xFFFCA5A5),
    whatsapp = Color(0xFF22C55E),
    cardBorder = DarkBorder,
    surfaceAlt = DarkSurfaceAlt,
    mutedText = DarkMuted,
    mutedBadgeBg = Color(0xFF243B32),
    mutedBadgeText = Color(0xFFB9CFC6),
)

val LocalStockPulseColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = EmeraldDark,
    secondary = BlueBulk,
    onSecondary = Color.White,
    secondaryContainer = BlueSoft,
    onSecondaryContainer = BlueBadgeText,
    tertiary = AmberWarn,
    onTertiary = Color.White,
    tertiaryContainer = AmberSoft,
    onTertiaryContainer = AmberBadgeText,
    error = RedDanger,
    onError = Color.White,
    errorContainer = RedSoft,
    onErrorContainer = RedBadgeText,
    background = SlateBg,
    onBackground = SlateText,
    surface = SlateSurface,
    onSurface = SlateText,
    surfaceVariant = SlateSurfaceAlt,
    onSurfaceVariant = SlateMuted,
    outline = SlateBorder,
    outlineVariant = SlateBorder,
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = EmeraldMintText,
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E3A8A),
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    background = DarkBg,
    onBackground = DarkText,
    surface = DarkSurface,
    onSurface = DarkText,
    surfaceVariant = DarkSurfaceAlt,
    onSurfaceVariant = DarkMuted,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
)

val StockPulseShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
)

@Composable
fun StockPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalStockPulseColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StockPulseTypography,
            shapes = StockPulseShapes,
            content = content,
        )
    }
}

object StockPulseColors {
    val extended: StockPulseExtendedColors
        @Composable get() = LocalStockPulseColors.current
}
