package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PosterBoxColorScheme = darkColorScheme(
    primary = AccentGreen,
    onPrimary = ObsidianBackground,
    primaryContainer = DeepGreen,
    onPrimaryContainer = CrispText,
    secondary = DeepGreen,
    onSecondary = CrispText,
    secondaryContainer = GlassPanel,
    onSecondaryContainer = CrispText,
    background = ObsidianBackground,
    onBackground = CrispText,
    surface = GlassPanel,
    onSurface = CrispText,
    surfaceVariant = GlassPanel,
    onSurfaceVariant = MutedGrey,
    outline = AccentGreen,
    outlineVariant = MutedGrey
)

private val PosterBoxShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun PosterBoxTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PosterBoxColorScheme,
        typography = PosterBoxTypography,
        shapes = PosterBoxShapes,
        content = content
    )
}
