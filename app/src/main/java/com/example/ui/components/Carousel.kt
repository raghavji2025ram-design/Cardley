package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.model.PosterCard
import com.example.ui.theme.LocalSectionTheme
import kotlin.math.abs

enum class CarouselStyle {
    FANNED,
    STANDARD
}

private val CarouselEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

/**
 * High-performance 3-visible-card Carousel supporting:
 * - FANNED mode (Favorites): center card straight & large, side cards ~22deg outward, pushed down, dimmed/blurred.
 * - STANDARD mode (Watching): center card straight & large, one smaller blurred card on each side.
 * - Computes exact 2:3 card dimensions from container height so it fits any phone without scrolling.
 * - Reads animated offsets exclusively in the graphicsLayer draw phase so slides cause zero recompositions.
 */
@Composable
fun Carousel(
    cards: List<PosterCard>,
    centerIndex: Int,
    isCenterFlipped: Boolean,
    style: CarouselStyle,
    heightFraction: Float,
    enableSideBlur: Boolean,
    defaultBackgroundResId: Int? = null,
    reducedMotion: Boolean,
    testTagPrefix: String,
    onSelectIndex: (Int) -> Unit,
    onSwipeSelectIndex: (Int) -> Unit = onSelectIndex,
    onFlipCenter: () -> Unit,
    onInteractionChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    centerFrontOverlay: @Composable BoxScope.(card: PosterCard, cardWidth: Dp) -> Unit = { _, _ -> }
) {
    if (cards.isEmpty()) return

    val sectionTheme = LocalSectionTheme.current
    val density = LocalDensity.current
    val safeCenterIndex = centerIndex.coerceIn(0, cards.lastIndex)
    var dragDeltaPx by remember { mutableFloatStateOf(0f) }
    var isDraggingCarousel by remember { mutableStateOf(false) }
    var heldCardId by remember { mutableStateOf<String?>(null) }
    val heldCard = remember(cards, heldCardId) { cards.firstOrNull { it.id == heldCardId } }

    LaunchedEffect(heldCardId, heldCard) {
        if (heldCardId != null && heldCard == null) {
            heldCardId = null
        }
    }

    LaunchedEffect(isDraggingCarousel, heldCard != null) {
        onInteractionChange(isDraggingCarousel || heldCard != null)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(cards.size, safeCenterIndex) {
                val swipeThresholdPx = with(density) { 42.dp.toPx() }
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragDeltaPx = 0f
                        isDraggingCarousel = true
                    },
                    onDragEnd = {
                        if (cards.size > 1) {
                            if (dragDeltaPx < -swipeThresholdPx) {
                                onSwipeSelectIndex((safeCenterIndex + 1) % cards.size)
                            } else if (dragDeltaPx > swipeThresholdPx) {
                                onSwipeSelectIndex((safeCenterIndex - 1 + cards.size) % cards.size)
                            }
                        }
                        dragDeltaPx = 0f
                        isDraggingCarousel = false
                    },
                    onDragCancel = {
                        dragDeltaPx = 0f
                        isDraggingCarousel = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragDeltaPx += dragAmount
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val availableHeight = maxHeight
        val availableWidth = maxWidth

        // Compute exact 2:3 poster dimensions from section height, clamped so tilted side cards fit unclipped
        val maxCardWidthForViewport = availableWidth * (if (style == CarouselStyle.FANNED) 0.37f else 0.39f)
        val desiredCardHeight = (availableHeight * heightFraction).coerceAtLeast(96.dp)
        val rawCardWidth = desiredCardHeight * (2f / 3f)
        val cardWidth = minOf(rawCardWidth, maxCardWidthForViewport)
        val cardHeight = cardWidth * 1.5f

        val cardWidthPx = with(density) { cardWidth.toPx() }
        val cardHeightPx = with(density) { cardHeight.toPx() }

        cards.forEachIndexed { index, card ->
            key(card.id) {
                val targetOffset = computeCircularOffset(
                    index = index,
                    centerIndex = safeCenterIndex,
                    count = cards.size
                )

                val animatedOffset = remember { Animatable(targetOffset.toFloat()) }

                LaunchedEffect(targetOffset, cards.size) {
                    val diff = abs(targetOffset.toFloat() - animatedOffset.value)
                    if (reducedMotion || (diff > 2.2f && abs(animatedOffset.value) > 1.5f)) {
                        // Snap ring wrap-around transitions while invisible offscreen
                        animatedOffset.snapTo(targetOffset.toFloat())
                    } else {
                        animatedOffset.animateTo(
                            targetValue = targetOffset.toFloat(),
                            animationSpec = tween(durationMillis = 500, easing = CarouselEasing)
                        )
                    }
                }

                // Only compose cards in or transitioning through the 3-card + fade window
                val isVisible by remember(targetOffset) {
                    derivedStateOf {
                        abs(animatedOffset.value) <= 1.85f || abs(targetOffset) <= 1
                    }
                }
                if (isVisible) {
                    val isCenter = targetOffset == 0
                    val isSideCard = abs(targetOffset) == 1
                    val cardFlipped = if (isCenter) isCenterFlipped else true
                    val isThisCardHeld = heldCardId == card.id

                    val blurModifier = if (
                        enableSideBlur && isSideCard && !isThisCardHeld &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ) {
                        Modifier.blur(3.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .zIndex(
                                when {
                                    isThisCardHeld -> 4f
                                    isCenter -> 3f
                                    isSideCard -> 2f
                                    else -> 1f
                                }
                            )
                            .graphicsLayer {
                                val currentOffset = animatedOffset.value
                                val absOffset = abs(currentOffset)
                                val scale = 1f - (absOffset.coerceAtMost(1f) * 0.22f)
                                scaleX = scale
                                scaleY = scale
                                alpha = if (absOffset <= 1f) {
                                    1f - (absOffset * (if (style == CarouselStyle.FANNED) 0.36f else 0.42f))
                                } else {
                                    (1f - ((absOffset - 1f) / 0.85f)).coerceIn(0f, 1f) * 0.58f
                                }
                                if (style == CarouselStyle.FANNED) {
                                    rotationZ = currentOffset.coerceIn(-1.4f, 1.4f) * 20f
                                    translationX = currentOffset * (cardWidthPx * 0.64f)
                                    translationY = (absOffset.coerceAtMost(1.2f) * 0.08f - 0.02f) * cardHeightPx
                                } else {
                                    rotationZ = 0f
                                    translationX = currentOffset * (cardWidthPx * 0.80f)
                                    translationY = 0f
                                }
                            }
                            .then(blurModifier)
                            .testTag("${testTagPrefix}_card_$index")
                    ) {
                        FlipCard(
                            card = card,
                            isFlipped = cardFlipped,
                            isCenter = isCenter,
                            cardWidth = cardWidth,
                            cardHeight = cardHeight,
                            defaultBackgroundResId = defaultBackgroundResId,
                            reducedMotion = reducedMotion,
                            onClick = {
                                if (isCenter) {
                                    onFlipCenter()
                                } else {
                                    onSelectIndex(index)
                                }
                            },
                            onLongPressChange = { holding ->
                                heldCardId = if (holding) {
                                    card.id
                                } else if (heldCardId == card.id) {
                                    null
                                } else {
                                    heldCardId
                                }
                            },
                            frontOverlay = {
                                if (isCenter) {
                                    centerFrontOverlay(card, cardWidth)
                                }
                            }
                        )

                        if (!isCenter && !isThisCardHeld) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(sectionTheme.sideCardDim)
                            )
                        }
                    }
                }
            }
        }

        val heldTitleText = heldCard?.let { card ->
            when {
                card.title.isNotBlank() -> card.title
                card.frontPath != null || card.backPath != null -> stringResource(R.string.poster_name_custom)
                else -> stringResource(R.string.poster_name_default)
            }
        }.orEmpty()

        PosterNameFloatingPill(
            visible = heldCard != null && heldTitleText.isNotBlank(),
            title = heldTitleText,
            reducedMotion = reducedMotion,
            testTag = "${testTagPrefix}_poster_name_pill",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp, start = 16.dp, end = 16.dp)
                .zIndex(10f)
        )
    }
}

@Composable
fun PosterNameFloatingPill(
    visible: Boolean,
    title: String,
    reducedMotion: Boolean,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    val pillShape = RoundedCornerShape(16.dp)
    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(140)) + scaleIn(
            initialScale = 0.92f,
            animationSpec = tween(140)
        ),
        exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(110)) + scaleOut(
            targetScale = 0.94f,
            animationSpec = tween(110)
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 110.dp, max = 300.dp)
                .shadow(10.dp, pillShape, clip = false)
                .clip(pillShape)
                .background(sectionTheme.panelBg.copy(alpha = 0.96f))
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            sectionTheme.cardOutlineSecondary,
                            sectionTheme.cardOutline
                        )
                    ),
                    shape = pillShape
                )
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(sectionTheme.accentTint)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = sectionTheme.primaryText,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun computeCircularOffset(index: Int, centerIndex: Int, count: Int): Int {
    if (count <= 1) return 0
    if (count == 2) {
        return if (index == centerIndex) 0 else 1
    }
    var diff = index - centerIndex
    val half = count / 2
    if (diff > half) diff -= count
    if (diff < -half) diff += count
    return diff
}
