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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class CarouselStyle {
    FANNED,
    STANDARD
}

private val CarouselEasing = CubicBezierEasing(0.22f, 0.82f, 0.22f, 1.0f)

private data class StepDecision(
    val virtualCenter: Int,
    val shouldSnap: Boolean,
    val twoCardSideSign: Int,
    val prevTwoCardRestSlots: List<Int>,
    val twoCardRestSlots: List<Int>
)

private class StepHintHolder(var value: Int? = null)

private class CarouselScrollTracker(
    initialCenter: Int,
    initialCardIds: List<String>
) {
    var cardIds: List<String> = initialCardIds
        private set
    var prevCenterIndex: Int = initialCenter
        private set
    var virtualCenter: Int = initialCenter
        private set
    var twoCardSideSign: Int = 1
        private set

    fun advanceTo(
        newCardIds: List<String>,
        newCenterIndex: Int,
        pendingHint: Int?
    ): StepDecision {
        if (newCardIds != cardIds) {
            cardIds = newCardIds
            prevCenterIndex = newCenterIndex
            virtualCenter = newCenterIndex
            twoCardSideSign = 1
            val restSlots = twoCardSlotsFor(virtualCenter, twoCardSideSign)
            return StepDecision(
                virtualCenter = virtualCenter,
                shouldSnap = true,
                twoCardSideSign = twoCardSideSign,
                prevTwoCardRestSlots = restSlots,
                twoCardRestSlots = restSlots
            )
        }
        val prevRestSlots = twoCardSlotsFor(virtualCenter, twoCardSideSign)
        val step = computeUnwrappedStep(
            prevCenter = prevCenterIndex,
            newCenter = newCenterIndex,
            count = newCardIds.size,
            stepHint = pendingHint
        )
        prevCenterIndex = newCenterIndex
        if (step != 0) {
            virtualCenter += step
            if (newCardIds.size == 2) {
                twoCardSideSign = if (step > 0) -1 else 1
            }
        }
        val newRestSlots = twoCardSlotsFor(virtualCenter, twoCardSideSign)
        return StepDecision(
            virtualCenter = virtualCenter,
            shouldSnap = false,
            twoCardSideSign = twoCardSideSign,
            prevTwoCardRestSlots = prevRestSlots,
            twoCardRestSlots = newRestSlots
        )
    }

    private fun twoCardSlotsFor(center: Int, sideSign: Int): List<Int> {
        return if (sideSign >= 0) listOf(center, center + 1) else listOf(center - 1, center)
    }
}

/**
 * High-performance unwrapped slot-based Carousel supporting:
 * - FANNED mode (Favorites): center card straight & large, side cards ~20deg outward, pushed down, dimmed/blurred.
 * - STANDARD mode (Watching): center card straight & large, one smaller blurred card on each side.
 * - Uses continuous virtual slot indices so ring wrap-arounds (2, 3, 4+ cards) always glide cleanly in
 *   the swipe/shuffle direction without backwards crossing or abrupt snaps.
 * - Reads animated offsets exclusively in graphicsLayer / derivedStateOf thresholds to avoid per-frame recomposition.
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
    val cardIds = remember(cards) { cards.map { it.id } }

    var dragDeltaPx by remember { mutableFloatStateOf(0f) }
    var isDraggingCarousel by remember { mutableStateOf(false) }
    var heldSlot by remember { mutableStateOf<Int?>(null) }
    var heldCardId by remember { mutableStateOf<String?>(null) }
    val heldCard = remember(cards, heldCardId) { cards.firstOrNull { it.id == heldCardId } }

    val latestCenterIndex by rememberUpdatedState(safeCenterIndex)
    val latestOnSwipeSelectIndex by rememberUpdatedState(onSwipeSelectIndex)
    val latestOnSelectIndex by rememberUpdatedState(onSelectIndex)

    val pendingStepHint = remember { StepHintHolder() }
    val scrollTracker = remember { CarouselScrollTracker(safeCenterIndex, cardIds) }
    val stepDecision = remember(cardIds, safeCenterIndex) {
        val decision = scrollTracker.advanceTo(
            newCardIds = cardIds,
            newCenterIndex = safeCenterIndex,
            pendingHint = pendingStepHint.value
        )
        pendingStepHint.value = null
        decision
    }

    val scrollAnimatable = remember { Animatable(stepDecision.virtualCenter.toFloat()) }
    var settledDeckSignature by remember { mutableStateOf(cardIds to stepDecision.virtualCenter) }
    val needsImmediateSnap = stepDecision.shouldSnap &&
        settledDeckSignature != (cardIds to stepDecision.virtualCenter)

    LaunchedEffect(cardIds, stepDecision.virtualCenter, reducedMotion) {
        if (stepDecision.shouldSnap || reducedMotion) {
            scrollAnimatable.snapTo(stepDecision.virtualCenter.toFloat())
            settledDeckSignature = cardIds to stepDecision.virtualCenter
        } else {
            settledDeckSignature = cardIds to stepDecision.virtualCenter
            scrollAnimatable.animateTo(
                targetValue = stepDecision.virtualCenter.toFloat(),
                animationSpec = tween(durationMillis = 420, easing = CarouselEasing)
            )
        }
    }

    LaunchedEffect(heldCardId, heldCard) {
        if (heldCardId != null && heldCard == null) {
            heldCardId = null
            heldSlot = null
        }
    }

    LaunchedEffect(cardIds) {
        heldCardId = null
        heldSlot = null
    }

    LaunchedEffect(isDraggingCarousel, heldCard != null) {
        onInteractionChange(isDraggingCarousel || heldCard != null)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(cards.size) {
                val swipeThresholdPx = with(density) { 42.dp.toPx() }
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragDeltaPx = 0f
                        isDraggingCarousel = true
                    },
                    onDragEnd = {
                        if (cards.size > 1) {
                            val currentCenter = latestCenterIndex
                            if (dragDeltaPx < -swipeThresholdPx) {
                                pendingStepHint.value = 1
                                latestOnSwipeSelectIndex((currentCenter + 1) % cards.size)
                            } else if (dragDeltaPx > swipeThresholdPx) {
                                pendingStepHint.value = -1
                                latestOnSwipeSelectIndex((currentCenter - 1 + cards.size) % cards.size)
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

        val targetVirtualCenter = stepDecision.virtualCenter
        val prevTwoCardRestSlots = stepDecision.prevTwoCardRestSlots
        val twoCardRestSlots = stepDecision.twoCardRestSlots
        val cardCount = cards.size

        val visibleSlots by remember(
            cardCount,
            targetVirtualCenter,
            prevTwoCardRestSlots,
            twoCardRestSlots,
            needsImmediateSnap
        ) {
            derivedStateOf {
                val animPos = if (needsImmediateSnap) targetVirtualCenter.toFloat() else scrollAnimatable.value
                val isMoving = abs(animPos - targetVirtualCenter.toFloat()) > 0.005f
                when {
                    cardCount <= 1 -> listOf(targetVirtualCenter)
                    cardCount == 2 -> computeTwoCardVisibleSlots(
                        prevRestSlots = prevTwoCardRestSlots,
                        targetRestSlots = twoCardRestSlots,
                        animPos = animPos,
                        isMoving = isMoving
                    )
                    else -> {
                        val minSlot = minOf(floor(animPos).toInt(), targetVirtualCenter) - 1
                        val maxSlot = maxOf(ceil(animPos).toInt(), targetVirtualCenter) + 1
                        (minSlot..maxSlot).filter { slot ->
                            abs(slot.toFloat() - animPos) <= 1.85f || abs(slot - targetVirtualCenter) <= 1
                        }
                    }
                }
            }
        }

        visibleSlots.forEach { slot ->
            val cardIndex = ((slot % cardCount) + cardCount) % cardCount
            val card = cards[cardIndex]
            key(slot) {
                val isTargetCenter = slot == targetVirtualCenter
                val cardFlipped = if (isTargetCenter) isCenterFlipped else true
                val isThisCardHeld = heldSlot == slot && heldCardId == card.id

                val visualLayer by remember(slot, targetVirtualCenter, needsImmediateSnap) {
                    derivedStateOf {
                        val animPos = if (needsImmediateSnap) {
                            targetVirtualCenter.toFloat()
                        } else {
                            scrollAnimatable.value
                        }
                        val dist = abs(slot.toFloat() - animPos)
                        when {
                            dist < 0.48f -> 3f
                            dist < 1.48f -> 2f
                            else -> 1f
                        }
                    }
                }

                val shouldBlurSide by remember(slot, targetVirtualCenter, enableSideBlur, needsImmediateSnap) {
                    derivedStateOf {
                        if (!enableSideBlur || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            false
                        } else {
                            val animPos = if (needsImmediateSnap) {
                                targetVirtualCenter.toFloat()
                            } else {
                                scrollAnimatable.value
                            }
                            abs(slot.toFloat() - animPos) >= 0.48f
                        }
                    }
                }

                val blurModifier = if (shouldBlurSide && !isThisCardHeld) {
                    Modifier.blur(3.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                }

                Box(
                    modifier = Modifier
                        .zIndex(if (isThisCardHeld) 4f else visualLayer)
                        .graphicsLayer {
                            val animPos = if (needsImmediateSnap) {
                                targetVirtualCenter.toFloat()
                            } else {
                                scrollAnimatable.value
                            }
                            val currentOffset = slot.toFloat() - animPos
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
                        .testTag("${testTagPrefix}_card_$cardIndex")
                ) {
                    FlipCard(
                        card = card,
                        isFlipped = cardFlipped,
                        isCenter = isTargetCenter,
                        cardWidth = cardWidth,
                        cardHeight = cardHeight,
                        defaultBackgroundResId = defaultBackgroundResId,
                        reducedMotion = reducedMotion,
                        onClick = {
                            if (isTargetCenter) {
                                onFlipCenter()
                            } else {
                                pendingStepHint.value = if (slot < targetVirtualCenter) -1 else 1
                                latestOnSelectIndex(cardIndex)
                            }
                        },
                        onLongPressChange = { holding ->
                            if (holding) {
                                heldSlot = slot
                                heldCardId = card.id
                            } else if (heldSlot == slot && heldCardId == card.id) {
                                heldSlot = null
                                heldCardId = null
                            }
                        },
                        frontOverlay = {
                            if (isTargetCenter) {
                                centerFrontOverlay(card, cardWidth)
                            }
                        }
                    )

                    if (!isThisCardHeld) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    val animPos = if (needsImmediateSnap) {
                                        targetVirtualCenter.toFloat()
                                    } else {
                                        scrollAnimatable.value
                                    }
                                    alpha = (abs(slot.toFloat() - animPos) / 0.85f).coerceIn(0f, 1f)
                                }
                                .clip(RoundedCornerShape(18.dp))
                                .background(sectionTheme.sideCardDim)
                        )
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

/**
 * Computes the signed unwrapped carousel delta from [prevCenter] to [newCenter] so wrap-arounds
 * (especially for N = 2, 3, 4 cards) always shift cards in the intended direction rather than
 * jumping across the center in reverse.
 */
internal fun computeUnwrappedStep(
    prevCenter: Int,
    newCenter: Int,
    count: Int,
    stepHint: Int? = null
): Int {
    if (count <= 1) return 0
    val safePrev = ((prevCenter % count) + count) % count
    val safeNext = ((newCenter % count) + count) % count
    if (safePrev == safeNext) return 0
    if (stepHint != null && stepHint != 0) {
        val hintedTarget = (((safePrev + stepHint) % count) + count) % count
        if (hintedTarget == safeNext) return stepHint
    }
    if (((safePrev + 1) % count) == safeNext) return 1
    if ((((safePrev - 1) + count) % count) == safeNext) return -1
    var diff = safeNext - safePrev
    val half = count / 2
    if (diff > half) diff -= count
    if (diff < -half) diff += count
    return diff
}

internal fun computeTwoCardVisibleSlots(
    prevRestSlots: List<Int>,
    targetRestSlots: List<Int>,
    animPos: Float,
    isMoving: Boolean
): List<Int> {
    if (!isMoving) return targetRestSlots
    val result = ArrayList<Int>(3)
    for (slot in prevRestSlots) {
        if (slot !in targetRestSlots && abs(slot.toFloat() - animPos) < 1.85f) {
            result.add(slot)
        }
    }
    for (slot in targetRestSlots) {
        if (slot !in result) {
            result.add(slot)
        }
    }
    result.sort()
    return result
}
