package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SightGuardDarkScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = CyberVoidBg,
    primaryContainer = CyberCardElevated,
    onPrimaryContainer = NeonCyan,
    secondary = NeonViolet,
    onSecondary = TextPrimary,
    secondaryContainer = CyberPanelBg,
    onSecondaryContainer = NeonViolet,
    tertiary = HazardAmber,
    onTertiary = CyberVoidBg,
    error = HazardCrimson,
    onError = TextPrimary,
    background = CyberVoidBg,
    onBackground = TextPrimary,
    surface = CyberPanelBg,
    onSurface = TextPrimary,
    surfaceVariant = CyberCardBg,
    onSurfaceVariant = TextSecondary,
    outline = DividerSubtle
)

private val SightGuardHighContrastScheme = darkColorScheme(
    primary = HighContrastCyan,
    onPrimary = HighContrastBg,
    primaryContainer = HighContrastCard,
    onPrimaryContainer = HighContrastCyan,
    secondary = NeonViolet,
    onSecondary = HighContrastText,
    secondaryContainer = HighContrastCard,
    onSecondaryContainer = HighContrastText,
    tertiary = HazardAmber,
    onTertiary = HighContrastBg,
    error = HazardCrimson,
    onError = HighContrastText,
    background = HighContrastBg,
    onBackground = HighContrastText,
    surface = HighContrastBg,
    onSurface = HighContrastText,
    surfaceVariant = HighContrastCard,
    onSurfaceVariant = HighContrastText,
    outline = HighContrastCyan
)

val SightGuardShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SightGuardTheme(
    highContrast: Boolean = false,
    largeText: Boolean = false,
    content: @Composable () -> Unit
) {
    val scheme = if (highContrast) SightGuardHighContrastScheme else SightGuardDarkScheme
    val typography = buildSightGuardTypography(scale = if (largeText) 1.18f else 1.0f)

    MaterialTheme(
        colorScheme = scheme,
        typography = typography,
        shapes = SightGuardShapes,
        content = content
    )
}
