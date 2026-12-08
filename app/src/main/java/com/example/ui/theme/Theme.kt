package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.AppThemeMode
import com.example.model.MediaCategory

@Immutable
data class SectionThemePalette(
    val isLight: Boolean,
    val screenBg: Color,
    val panelBg: Color,
    val surfaceElevated: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val subtleBorder: Color,
    val sideCardDim: Color,
    val backdropScrimAlpha: Float,
    val accentFill: Color,
    val onAccentFill: Color,
    val accentFillBorder: Color,
    val accentTint: Color,
    val deepContainer: Color,
    val onDeepContainer: Color,
    val cardOutline: Color,
    val cardOutlineSecondary: Color,
    val cardOutlineCenterAlpha: Float,
    val cardOutlineSideAlpha: Float,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val glowPrimaryAlpha: Float,
    val segmentedTrack: Color,
    val switchCheckedTrack: Color,
    val switchCheckedThumb: Color,
    val switchCheckedBorder: Color,
    val switchUncheckedTrack: Color,
    val onAccentCircleIcon: Color
)

fun sectionThemeFor(
    category: MediaCategory,
    themeMode: AppThemeMode = AppThemeMode.DARK
): SectionThemePalette {
    val isLight = themeMode == AppThemeMode.LIGHT
    return when (category) {
        MediaCategory.ANIME -> if (isLight) {
            SectionThemePalette(
                isLight = true,
                screenBg = LightAnimeScreenBg,
                panelBg = LightPanel,
                surfaceElevated = LightAnimeSurface,
                primaryText = LightInk,
                secondaryText = LightMutedSlate,
                subtleBorder = LightInk.copy(alpha = 0.12f),
                sideCardDim = LightPanel.copy(alpha = 0.22f),
                backdropScrimAlpha = 0.48f,
                accentFill = AnimeSkyBlue,
                onAccentFill = ObsidianBackground,
                accentFillBorder = Color.Transparent,
                accentTint = LightAnimeTint,
                deepContainer = LightAnimeDeepContainer,
                onDeepContainer = LightInk,
                cardOutline = AnimeSkyOutlineLight,
                cardOutlineSecondary = AnimeSkyOutlineDeep,
                cardOutlineCenterAlpha = 0.94f,
                cardOutlineSideAlpha = 0.62f,
                glowPrimary = AnimeSkyBlue,
                glowSecondary = AnimeSkyOutlineDeep,
                glowPrimaryAlpha = 0.40f,
                segmentedTrack = LightAnimeSurface,
                switchCheckedTrack = AnimeSkyBlue,
                switchCheckedThumb = ObsidianBackground,
                switchCheckedBorder = Color.Transparent,
                switchUncheckedTrack = LightAnimeSurface,
                onAccentCircleIcon = LightAnimeTint
            )
        } else {
            SectionThemePalette(
                isLight = false,
                screenBg = ObsidianBackground,
                panelBg = GlassPanel,
                surfaceElevated = ObsidianBackground,
                primaryText = CrispText,
                secondaryText = MutedGrey,
                subtleBorder = MutedGrey.copy(alpha = 0.22f),
                sideCardDim = ObsidianBackground.copy(alpha = 0.28f),
                backdropScrimAlpha = 0.78f,
                accentFill = AnimeSkyBlue,
                onAccentFill = ObsidianBackground,
                accentFillBorder = Color.Transparent,
                accentTint = AnimeSkyBlue,
                deepContainer = AnimeSkyDeep,
                onDeepContainer = CrispText,
                cardOutline = AnimeSkyOutlineLight,
                cardOutlineSecondary = AnimeSkyOutlineDeep,
                cardOutlineCenterAlpha = 0.94f,
                cardOutlineSideAlpha = 0.58f,
                glowPrimary = AnimeSkyBlue,
                glowSecondary = AnimeSkyOutlineDeep,
                glowPrimaryAlpha = 0.46f,
                segmentedTrack = ObsidianBackground,
                switchCheckedTrack = AnimeSkyBlue,
                switchCheckedThumb = ObsidianBackground,
                switchCheckedBorder = Color.Transparent,
                switchUncheckedTrack = ObsidianBackground,
                onAccentCircleIcon = AnimeSkyBlue
            )
        }

        MediaCategory.SERIES -> if (isLight) {
            SectionThemePalette(
                isLight = true,
                screenBg = LightSeriesScreenBg,
                panelBg = LightPanel,
                surfaceElevated = LightSeriesSurface,
                primaryText = LightInk,
                secondaryText = LightMutedSlate,
                subtleBorder = LightInk.copy(alpha = 0.12f),
                sideCardDim = LightPanel.copy(alpha = 0.22f),
                backdropScrimAlpha = 0.48f,
                accentFill = SeriesPurple,
                onAccentFill = CrispText,
                accentFillBorder = Color.Transparent,
                accentTint = LightSeriesTint,
                deepContainer = LightSeriesDeepContainer,
                onDeepContainer = LightInk,
                cardOutline = SeriesPurpleOutline,
                cardOutlineSecondary = SeriesPurpleLight,
                cardOutlineCenterAlpha = 0.92f,
                cardOutlineSideAlpha = 0.54f,
                glowPrimary = SeriesPurpleOutline,
                glowSecondary = SeriesPurpleLight,
                glowPrimaryAlpha = 0.38f,
                segmentedTrack = LightSeriesSurface,
                switchCheckedTrack = SeriesPurple,
                switchCheckedThumb = CrispText,
                switchCheckedBorder = Color.Transparent,
                switchUncheckedTrack = LightSeriesSurface,
                onAccentCircleIcon = SeriesPurple
            )
        } else {
            SectionThemePalette(
                isLight = false,
                screenBg = ObsidianBackground,
                panelBg = GlassPanel,
                surfaceElevated = ObsidianBackground,
                primaryText = CrispText,
                secondaryText = MutedGrey,
                subtleBorder = MutedGrey.copy(alpha = 0.22f),
                sideCardDim = ObsidianBackground.copy(alpha = 0.28f),
                backdropScrimAlpha = 0.78f,
                accentFill = SeriesPurple,
                onAccentFill = CrispText,
                accentFillBorder = SeriesPurpleLight.copy(alpha = 0.50f),
                accentTint = SeriesPurpleOutline,
                deepContainer = SeriesPurpleDeep,
                onDeepContainer = CrispText,
                cardOutline = SeriesPurpleOutline,
                cardOutlineSecondary = SeriesPurpleLight,
                cardOutlineCenterAlpha = 0.94f,
                cardOutlineSideAlpha = 0.56f,
                glowPrimary = SeriesPurple,
                glowSecondary = SeriesPurpleLight,
                glowPrimaryAlpha = 0.46f,
                segmentedTrack = ObsidianBackground,
                switchCheckedTrack = SeriesPurple,
                switchCheckedThumb = CrispText,
                switchCheckedBorder = SeriesPurpleLight.copy(alpha = 0.55f),
                switchUncheckedTrack = ObsidianBackground,
                onAccentCircleIcon = SeriesPurple
            )
        }

        MediaCategory.MOVIE -> if (isLight) {
            SectionThemePalette(
                isLight = true,
                screenBg = LightMovieScreenBg,
                panelBg = LightPanel,
                surfaceElevated = LightMovieSurface,
                primaryText = LightInk,
                secondaryText = LightMutedSlate,
                subtleBorder = LightInk.copy(alpha = 0.14f),
                sideCardDim = LightPanel.copy(alpha = 0.22f),
                backdropScrimAlpha = 0.48f,
                accentFill = MovieJetBlack,
                onAccentFill = CrispText,
                accentFillBorder = Color.Transparent,
                accentTint = LightInk,
                deepContainer = LightMovieDeepContainer,
                onDeepContainer = LightInk,
                cardOutline = MovieBlackOutline,
                cardOutlineSecondary = MovieCharcoal,
                cardOutlineCenterAlpha = 0.96f,
                cardOutlineSideAlpha = 0.78f,
                glowPrimary = MovieLightGlowPrimary,
                glowSecondary = MovieLightGlowSecondary,
                glowPrimaryAlpha = 0.34f,
                segmentedTrack = LightMovieSurface,
                switchCheckedTrack = MovieJetBlack,
                switchCheckedThumb = CrispText,
                switchCheckedBorder = Color.Transparent,
                switchUncheckedTrack = LightMovieSurface,
                onAccentCircleIcon = MovieJetBlack
            )
        } else {
            SectionThemePalette(
                isLight = false,
                screenBg = ObsidianBackground,
                panelBg = GlassPanel,
                surfaceElevated = ObsidianBackground,
                primaryText = CrispText,
                secondaryText = MutedGrey,
                subtleBorder = MutedGrey.copy(alpha = 0.22f),
                sideCardDim = ObsidianBackground.copy(alpha = 0.28f),
                backdropScrimAlpha = 0.78f,
                accentFill = MovieJetBlack,
                onAccentFill = CrispText,
                accentFillBorder = MovieSilverTint.copy(alpha = 0.55f),
                accentTint = MovieSilverTint,
                deepContainer = MovieCharcoal,
                onDeepContainer = CrispText,
                cardOutline = MovieBlackOutline,
                cardOutlineSecondary = MovieCharcoal,
                cardOutlineCenterAlpha = 0.98f,
                cardOutlineSideAlpha = 0.88f,
                glowPrimary = MovieSmokeGlow,
                glowSecondary = MovieCharcoal,
                glowPrimaryAlpha = 0.42f,
                segmentedTrack = MovieSmokeTrack,
                switchCheckedTrack = MovieJetBlack,
                switchCheckedThumb = CrispText,
                switchCheckedBorder = MovieSilverTint.copy(alpha = 0.72f),
                switchUncheckedTrack = MovieCharcoal,
                onAccentCircleIcon = ObsidianBackground
            )
        }

        MediaCategory.ANIMATED -> if (isLight) {
            SectionThemePalette(
                isLight = true,
                screenBg = LightAnimatedScreenBg,
                panelBg = LightPanel,
                surfaceElevated = LightAnimatedSurface,
                primaryText = LightInk,
                secondaryText = LightMutedSlate,
                subtleBorder = LightInk.copy(alpha = 0.12f),
                sideCardDim = LightPanel.copy(alpha = 0.22f),
                backdropScrimAlpha = 0.48f,
                accentFill = AnimatedOrange,
                onAccentFill = ObsidianBackground,
                accentFillBorder = Color.Transparent,
                accentTint = LightAnimatedTint,
                deepContainer = LightAnimatedDeepContainer,
                onDeepContainer = LightInk,
                cardOutline = AnimatedOrangeOutline,
                cardOutlineSecondary = AnimatedOrangeDeepGlow,
                cardOutlineCenterAlpha = 0.94f,
                cardOutlineSideAlpha = 0.60f,
                glowPrimary = AnimatedOrangeOutline,
                glowSecondary = AnimatedOrangeDeepGlow,
                glowPrimaryAlpha = 0.40f,
                segmentedTrack = LightAnimatedSurface,
                switchCheckedTrack = AnimatedOrange,
                switchCheckedThumb = ObsidianBackground,
                switchCheckedBorder = Color.Transparent,
                switchUncheckedTrack = LightAnimatedSurface,
                onAccentCircleIcon = LightAnimatedTint
            )
        } else {
            SectionThemePalette(
                isLight = false,
                screenBg = ObsidianBackground,
                panelBg = GlassPanel,
                surfaceElevated = ObsidianBackground,
                primaryText = CrispText,
                secondaryText = MutedGrey,
                subtleBorder = MutedGrey.copy(alpha = 0.22f),
                sideCardDim = ObsidianBackground.copy(alpha = 0.28f),
                backdropScrimAlpha = 0.78f,
                accentFill = AnimatedOrange,
                onAccentFill = ObsidianBackground,
                accentFillBorder = Color.Transparent,
                accentTint = AnimatedOrangeOutline,
                deepContainer = AnimatedOrangeDeep,
                onDeepContainer = CrispText,
                cardOutline = AnimatedOrangeOutline,
                cardOutlineSecondary = AnimatedOrangeDeepGlow,
                cardOutlineCenterAlpha = 0.94f,
                cardOutlineSideAlpha = 0.58f,
                glowPrimary = AnimatedOrange,
                glowSecondary = AnimatedOrangeDeepGlow,
                glowPrimaryAlpha = 0.46f,
                segmentedTrack = ObsidianBackground,
                switchCheckedTrack = AnimatedOrange,
                switchCheckedThumb = ObsidianBackground,
                switchCheckedBorder = Color.Transparent,
                switchUncheckedTrack = ObsidianBackground,
                onAccentCircleIcon = AnimatedOrangeOutline
            )
        }
    }
}

val LocalSectionTheme = staticCompositionLocalOf { sectionThemeFor(MediaCategory.ANIME) }

private val PosterBoxShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun PosterBoxTheme(
    activeCategory: MediaCategory = MediaCategory.ANIME,
    themeMode: AppThemeMode = AppThemeMode.DARK,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val target = sectionThemeFor(activeCategory, themeMode)
    val spec = if (reducedMotion) snap<Color>() else tween<Color>(durationMillis = 260)

    val screenBg by animateColorAsState(target.screenBg, spec, label = "theme_screenBg")
    val panelBg by animateColorAsState(target.panelBg, spec, label = "theme_panelBg")
    val surfaceElevated by animateColorAsState(target.surfaceElevated, spec, label = "theme_surfaceElevated")
    val primaryText by animateColorAsState(target.primaryText, spec, label = "theme_primaryText")
    val secondaryText by animateColorAsState(target.secondaryText, spec, label = "theme_secondaryText")
    val subtleBorder by animateColorAsState(target.subtleBorder, spec, label = "theme_subtleBorder")
    val sideCardDim by animateColorAsState(target.sideCardDim, spec, label = "theme_sideCardDim")
    val accentFill by animateColorAsState(target.accentFill, spec, label = "theme_accentFill")
    val onAccentFill by animateColorAsState(target.onAccentFill, spec, label = "theme_onAccentFill")
    val accentFillBorder by animateColorAsState(target.accentFillBorder, spec, label = "theme_accentFillBorder")
    val accentTint by animateColorAsState(target.accentTint, spec, label = "theme_accentTint")
    val deepContainer by animateColorAsState(target.deepContainer, spec, label = "theme_deepContainer")
    val onDeepContainer by animateColorAsState(target.onDeepContainer, spec, label = "theme_onDeepContainer")
    val cardOutline by animateColorAsState(target.cardOutline, spec, label = "theme_cardOutline")
    val cardOutlineSecondary by animateColorAsState(target.cardOutlineSecondary, spec, label = "theme_cardOutlineSec")
    val glowPrimary by animateColorAsState(target.glowPrimary, spec, label = "theme_glowPrimary")
    val glowSecondary by animateColorAsState(target.glowSecondary, spec, label = "theme_glowSecondary")
    val segmentedTrack by animateColorAsState(target.segmentedTrack, spec, label = "theme_segmentedTrack")
    val switchCheckedTrack by animateColorAsState(target.switchCheckedTrack, spec, label = "theme_switchTrack")
    val switchCheckedThumb by animateColorAsState(target.switchCheckedThumb, spec, label = "theme_switchThumb")
    val switchCheckedBorder by animateColorAsState(target.switchCheckedBorder, spec, label = "theme_switchBorder")
    val switchUncheckedTrack by animateColorAsState(target.switchUncheckedTrack, spec, label = "theme_switchUnchecked")
    val onAccentCircleIcon by animateColorAsState(target.onAccentCircleIcon, spec, label = "theme_circleIcon")

    val animatedPalette = target.copy(
        screenBg = screenBg,
        panelBg = panelBg,
        surfaceElevated = surfaceElevated,
        primaryText = primaryText,
        secondaryText = secondaryText,
        subtleBorder = subtleBorder,
        sideCardDim = sideCardDim,
        accentFill = accentFill,
        onAccentFill = onAccentFill,
        accentFillBorder = accentFillBorder,
        accentTint = accentTint,
        deepContainer = deepContainer,
        onDeepContainer = onDeepContainer,
        cardOutline = cardOutline,
        cardOutlineSecondary = cardOutlineSecondary,
        glowPrimary = glowPrimary,
        glowSecondary = glowSecondary,
        segmentedTrack = segmentedTrack,
        switchCheckedTrack = switchCheckedTrack,
        switchCheckedThumb = switchCheckedThumb,
        switchCheckedBorder = switchCheckedBorder,
        switchUncheckedTrack = switchUncheckedTrack,
        onAccentCircleIcon = onAccentCircleIcon
    )

    val dynamicColorScheme = if (target.isLight) {
        lightColorScheme(
            primary = animatedPalette.accentFill,
            onPrimary = animatedPalette.onAccentFill,
            primaryContainer = animatedPalette.deepContainer,
            onPrimaryContainer = animatedPalette.onDeepContainer,
            secondary = animatedPalette.deepContainer,
            onSecondary = animatedPalette.onDeepContainer,
            secondaryContainer = animatedPalette.panelBg,
            onSecondaryContainer = animatedPalette.primaryText,
            background = animatedPalette.screenBg,
            onBackground = animatedPalette.primaryText,
            surface = animatedPalette.panelBg,
            onSurface = animatedPalette.primaryText,
            surfaceVariant = animatedPalette.surfaceElevated,
            onSurfaceVariant = animatedPalette.secondaryText,
            outline = animatedPalette.accentTint,
            outlineVariant = animatedPalette.subtleBorder
        )
    } else {
        darkColorScheme(
            primary = animatedPalette.accentFill,
            onPrimary = animatedPalette.onAccentFill,
            primaryContainer = animatedPalette.deepContainer,
            onPrimaryContainer = animatedPalette.onDeepContainer,
            secondary = animatedPalette.deepContainer,
            onSecondary = animatedPalette.onDeepContainer,
            secondaryContainer = animatedPalette.panelBg,
            onSecondaryContainer = animatedPalette.primaryText,
            background = animatedPalette.screenBg,
            onBackground = animatedPalette.primaryText,
            surface = animatedPalette.panelBg,
            onSurface = animatedPalette.primaryText,
            surfaceVariant = animatedPalette.surfaceElevated,
            onSurfaceVariant = animatedPalette.secondaryText,
            outline = animatedPalette.accentTint,
            outlineVariant = animatedPalette.subtleBorder
        )
    }

    CompositionLocalProvider(LocalSectionTheme provides animatedPalette) {
        MaterialTheme(
            colorScheme = dynamicColorScheme,
            typography = PosterBoxTypography,
            shapes = PosterBoxShapes,
            content = content
        )
    }
}
