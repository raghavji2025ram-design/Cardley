package com.example.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.PosterCard
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import java.io.File

private val FlipEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)
private val CardShape = RoundedCornerShape(18.dp)

/**
 * 2:3 flippable 3D poster card with distinct Front and Back faces.
 * - Shows uploaded face photo (object-fit cover) if present.
 * - Falls back to [defaultBackgroundResId] if provided.
 * - Otherwise renders the dark glass card with top-edge section glow & soft white light-leak.
 */
@Composable
fun FlipCard(
    card: PosterCard,
    isFlipped: Boolean,
    isCenter: Boolean,
    cardWidth: Dp,
    cardHeight: Dp,
    defaultBackgroundResId: Int? = null,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPressChange: (Boolean) -> Unit = {},
    frontOverlay: @Composable BoxScope.() -> Unit = {}
) {
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val sectionTheme = LocalSectionTheme.current
    val glowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
    val glowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
    val glowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)
    val isCenterState = rememberUpdatedState(isCenter)
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongPressChange by rememberUpdatedState(onLongPressChange)

    var isHolding by remember(card.id) { mutableStateOf(false) }

    DisposableEffect(card.id) {
        onDispose {
            if (isHolding) {
                isHolding = false
                latestOnLongPressChange(false)
            }
        }
    }

    val holdScale by animateFloatAsState(
        targetValue = if (isHolding) 1.035f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(stiffness = Spring.StiffnessMediumLow),
        label = "hold_scale"
    )

    val rotationYState = animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = 380, easing = FlipEasing)
        },
        label = "flip_rotation_y"
    )

    val showingBack by remember { derivedStateOf { rotationYState.value > 90f } }
    val borderAlpha = if (isCenter || isHolding) {
        sectionTheme.cardOutlineCenterAlpha
    } else {
        sectionTheme.cardOutlineSideAlpha
    }
    val borderBrush = remember(sectionTheme, borderAlpha) {
        Brush.linearGradient(
            colors = listOf(
                sectionTheme.cardOutlineSecondary.copy(alpha = borderAlpha),
                sectionTheme.cardOutline.copy(alpha = borderAlpha)
            )
        )
    }

    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(card.id, card.frontPath, card.backPath) {
        val loader = coil.Coil.imageLoader(context)
        card.frontPath?.let { path ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(File(path))
                    .build()
            )
        }
        card.backPath?.let { path ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(File(path))
                    .build()
            )
        }
    }

    Box(
        modifier = modifier
            .size(width = cardWidth, height = cardHeight)
            // Soft outer section-matched aura cached across frames without heavy blur shadows
            .drawWithCache {
                val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                val auraRadius = size.maxDimension * 0.56f
                val primaryGlow = glowPrimaryState.value
                val secondaryGlow = glowSecondaryState.value
                val baseAlpha = glowAlphaState.value
                val auraBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to primaryGlow.copy(alpha = (baseAlpha * 1.15f).coerceAtMost(0.62f)),
                        0.50f to primaryGlow.copy(alpha = (baseAlpha * 0.58f)),
                        0.80f to secondaryGlow.copy(alpha = (baseAlpha * 0.18f)),
                        1.00f to Color.Transparent
                    ),
                    center = centerOffset,
                    radius = auraRadius
                )
                onDrawBehind {
                    if (isCenterState.value) {
                        drawCircle(
                            brush = auraBrush,
                            radius = auraRadius,
                            center = centerOffset
                        )
                    }
                }
            }
            .graphicsLayer {
                scaleX = holdScale
                scaleY = holdScale
                rotationY = rotationYState.value
                cameraDistance = 12f * density
            }
            .clip(CardShape)
            .background(sectionTheme.panelBg)
            .border(
                width = if (isCenter || isHolding) 1.7.dp else 1.2.dp,
                brush = borderBrush,
                shape = CardShape
            )
            .pointerInput(card.id) {
                detectTapGestures(
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            if (isHolding) {
                                isHolding = false
                                latestOnLongPressChange(false)
                            }
                        }
                    },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        isHolding = true
                        latestOnLongPressChange(true)
                    },
                    onTap = {
                        latestOnClick()
                    }
                )
            }
    ) {
        if (!showingBack) {
            // FRONT FACE
            Box(modifier = Modifier.fillMaxSize()) {
                PosterCardFace(
                    faceImagePath = card.frontPath,
                    defaultBackgroundResId = defaultBackgroundResId,
                    contentDescription = stringResource(R.string.cd_poster_front)
                )
                frontOverlay()
            }
        } else {
            // BACK FACE (counter-rotated 180deg so contents are not mirrored)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = 180f }
            ) {
                PosterCardFace(
                    faceImagePath = card.backPath,
                    defaultBackgroundResId = defaultBackgroundResId,
                    contentDescription = stringResource(R.string.cd_poster_back)
                )
            }
        }
    }
}

@Composable
private fun PosterCardFace(
    faceImagePath: String?,
    defaultBackgroundResId: Int?,
    contentDescription: String
) {
    val sectionTheme = LocalSectionTheme.current
    if (faceImagePath != null) {
        val context = LocalContext.current
        val request = remember(faceImagePath, context) {
            ImageRequest.Builder(context)
                .data(File(faceImagePath))
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else if (defaultBackgroundResId != null) {
        Image(
            painter = painterResource(id = defaultBackgroundResId),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        // Fallback glass card with top-edge section light leak
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        sectionTheme.panelBg,
                        sectionTheme.screenBg
                    )
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        sectionTheme.glowPrimary.copy(alpha = 0.36f),
                        sectionTheme.glowSecondary.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.02f),
                    radius = size.width * 0.95f
                ),
                radius = size.width * 0.95f,
                center = Offset(size.width * 0.5f, size.height * 0.02f)
            )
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
