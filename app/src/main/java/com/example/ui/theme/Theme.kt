package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ModPorterDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = AmberSecondary,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = AmberOnContainer,
    tertiary = DiamondTertiary,
    onTertiary = DiamondOnTertiary,
    tertiaryContainer = DiamondContainer,
    onTertiaryContainer = DiamondOnContainer,
    error = RedstoneError,
    onError = RedstoneOnError,
    errorContainer = RedstoneContainer,
    onErrorContainer = RedstoneOnContainer,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle
)

private val ModPorterLightColorScheme = lightColorScheme(
    primary = EmeraldLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0F7E2),
    onPrimaryContainer = Color(0xFF052E18),
    secondary = AmberLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE4C2),
    onSecondaryContainer = Color(0xFF331B00),
    tertiary = DiamondLightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD2EEFC),
    onTertiaryContainer = Color(0xFF00253A),
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightOutline
)

val ModPorterShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ModPorterTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ModPorterDarkColorScheme else ModPorterLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ModPorterTypography,
        shapes = ModPorterShapes,
        content = content
    )
}
