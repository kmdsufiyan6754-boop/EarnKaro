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

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color(0xFF021A12),
    primaryContainer = EmeraldMuted,
    onPrimaryContainer = EmeraldBright,
    secondary = GoldHighlight,
    onSecondary = Color(0xFF1F1200),
    secondaryContainer = GoldMuted,
    onSecondaryContainer = GoldBright,
    tertiary = StatusInfo,
    background = ObsidianBlack,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    outline = ObsidianCardBorder,
    error = StatusDanger,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFFD97706),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = Color(0xFF0284C7),
    background = AlabasterBg,
    onBackground = TextPrimaryLight,
    surface = AlabasterSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = AlabasterBorder,
    error = StatusDanger,
    onError = Color.White
)

@Immutable
data class EarnKaroExtendedColors(
    val isDark: Boolean,
    val glassGradientTop: Color,
    val glassGradientBottom: Color,
    val glassBorder: Color,
    val goldAccent: Color,
    val emeraldGlow: Color,
    val success: Color,
    val warning: Color,
    val danger: Color
)

val LocalEarnKaroColors = staticCompositionLocalOf {
    EarnKaroExtendedColors(
        isDark = true,
        glassGradientTop = Color(0xCC111F1A),
        glassGradientBottom = Color(0xB309110E),
        glassBorder = Color(0x4010B981),
        goldAccent = GoldBright,
        emeraldGlow = EmeraldPrimary,
        success = StatusSuccess,
        warning = StatusWarning,
        danger = StatusDanger
    )
}

val EarnKaroShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun EarnKaroTheme(
    themeMode: String = "dark",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extended = if (darkTheme) {
        EarnKaroExtendedColors(
            isDark = true,
            glassGradientTop = Color(0xCC13221C),
            glassGradientBottom = Color(0xB80A120F),
            glassBorder = Color(0x4410B981),
            goldAccent = GoldBright,
            emeraldGlow = EmeraldPrimary,
            success = StatusSuccess,
            warning = StatusWarning,
            danger = StatusDanger
        )
    } else {
        EarnKaroExtendedColors(
            isDark = false,
            glassGradientTop = Color(0xF2FFFFFF),
            glassGradientBottom = Color(0xE6EDF5F1),
            glassBorder = Color(0x3D059669),
            goldAccent = Color(0xFFD97706),
            emeraldGlow = EmeraldDeep,
            success = StatusSuccess,
            warning = StatusWarning,
            danger = StatusDanger
        )
    }

    CompositionLocalProvider(LocalEarnKaroColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = EarnKaroTypography,
            shapes = EarnKaroShapes,
            content = content
        )
    }
}
