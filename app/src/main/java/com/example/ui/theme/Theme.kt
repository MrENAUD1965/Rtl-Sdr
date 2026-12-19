package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = ObsidDeep,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanSoft,
    secondary = AmberPeak,
    onSecondary = ObsidDeep,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = AmberSoft,
    tertiary = VioletAccent,
    onTertiary = TextPrimaryDark,
    tertiaryContainer = VioletContainer,
    onTertiaryContainer = TextPrimaryDark,
    background = ObsidDeep,
    onBackground = TextPrimaryDark,
    surface = ObsidSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidDeep,
    surfaceContainerLow = ObsidSurface,
    surfaceContainer = ObsidSurfaceVariant,
    surfaceContainerHigh = ObsidSurfaceElevated,
    outline = ObsidOutline,
    outlineVariant = ObsidOutlineSubtle,
    error = CoralAlert,
    onError = TextPrimaryDark,
    errorContainer = CoralContainer,
    onErrorContainer = CoralAlert
)

private val LightColorScheme = lightColorScheme(
    primary = CyanLabPrimary,
    onPrimary = LabLightSurface,
    primaryContainer = CyanSoft,
    onPrimaryContainer = ObsidDeep,
    secondary = AmberLabSecondary,
    onSecondary = LabLightSurface,
    secondaryContainer = AmberSoft,
    onSecondaryContainer = ObsidDeep,
    tertiary = VioletLabTertiary,
    onTertiary = LabLightSurface,
    background = LabLightBackground,
    onBackground = TextPrimaryLight,
    surface = LabLightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LabLightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = TextSecondaryLight
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun SpectraSdrTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
