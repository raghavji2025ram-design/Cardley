package com.example.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.PosterCard
import com.example.ui.theme.AccentGreen
import com.example.ui.theme.CrispText
import com.example.ui.theme.DeepGreen
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.ObsidianBackground
import java.io.File

private val FlipEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

/**
 * 2:3 flippable 3D poster card with distinct Front and Back faces.
 * - Shows uploaded face photo (object-fit cover) if present.
 * - Falls back to section custom background image if configured.
 * - Otherwise renders the dark glass card with top-edge radial green & soft white light-leak.
 */
@Composable
fun FlipCard(
    card: PosterCard,
    isFlipped: Boolean,
    isCenter: Boolean,
    cardWidth: Dp,
    cardHeight: Dp,
    customBackgroundPath: String?,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    frontOverlay: @Composable BoxScope.() -> Unit = {}
) {
    val density = LocalDensity.current.density
    val shape = remember { RoundedCornerShape(18.dp) }

    val rotationY by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = 600, easing = FlipEasing)
        },
        label = "flip_rotation_y"
    )

    val showingBack = rotationY > 90f
    val borderAlpha = if (isCenter) 0.82f else 0.42f

    Box(
        modifier = modifier
            .size(width = cardWidth, height = cardHeight)
            // Soft outer green aura drawn cheaply without heavy blur shadows
            .drawBehind {
                if (isCenter) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AccentGreen.copy(alpha = 0.22f),
                                DeepGreen.copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = size.maxDimension * 0.72f
                        ),
                        radius = size.maxDimension * 0.72f,
                        center = center
                    )
                }
            }
            .graphicsLayer {
                this.rotationY = rotationY
                cameraDistance = 12f * density
            }
            .clip(shape)
            .background(ObsidianBackground)
            .border(
                width = if (isCenter) 1.4.dp else 1.dp,
                color = AccentGreen.copy(alpha = borderAlpha),
                shape = shape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        if (!showingBack) {
            // FRONT FACE
            Box(modifier = Modifier.fillMaxSize()) {
                PosterCardFace(
                    faceImagePath = card.frontPath,
                    customBackgroundPath = customBackgroundPath,
                    contentDescription = stringResource(R.string.cd_poster_front)
                )
                frontOverlay()
            }
        } else {
            // BACK FACE (counter-rotated 180deg so contents are not mirrored)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.rotationY = 180f }
            ) {
                PosterCardFace(
                    faceImagePath = card.backPath,
                    customBackgroundPath = customBackgroundPath,
                    contentDescription = stringResource(R.string.cd_poster_back)
                )
            }
        }
    }
}

@Composable
private fun PosterCardFace(
    faceImagePath: String?,
    customBackgroundPath: String?,
    contentDescription: String
) {
    val resolvedPath = faceImagePath ?: customBackgroundPath

    if (resolvedPath != null) {
        AsyncImage(
            model = File(resolvedPath),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        // Empty default face: dark glass card with top-edge light leak (no text, no logo)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        GlassPanel,
                        ObsidianBackground
                    )
                )
            )
            // Radial green light leak from top center edge
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AccentGreen.copy(alpha = 0.36f),
                        DeepGreen.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.02f),
                    radius = size.width * 0.95f
                ),
                radius = size.width * 0.95f,
                center = Offset(size.width * 0.5f, size.height * 0.02f)
            )
            // Soft white light blob at the top edge
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CrispText.copy(alpha = 0.28f),
                        CrispText.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = size.width * 0.48f
                ),
                radius = size.width * 0.48f,
                center = Offset(size.width * 0.5f, 0f)
            )
        }
    }
}
