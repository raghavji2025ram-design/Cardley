package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CrispText
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.MutedGrey
import com.example.ui.theme.ObsidianBackground
import kotlinx.coroutines.launch

/**
 * Interactive pill slider at the bottom of a Watching card's front face.
 * Dragging from ANYWHERE inside the pill slides the circular knob synchronously
 * without recomposing the parent carousel; crossing ~85% locks into "Add ho gaya"
 * and triggers [onSwipedToFavorite].
 */
@Composable
fun SwipeToFavorite(
    cardId: String,
    cardWidth: Dp,
    promptText: String,
    doneText: String,
    reducedMotion: Boolean,
    onSwipedToFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val latestOnSwiped by rememberUpdatedState(onSwipedToFavorite)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    val pillHeight = (cardWidth * 0.24f).coerceIn(34.dp, 42.dp)
    val knobPadding = 3.dp
    val knobSize = pillHeight - (knobPadding * 2)
    val labelFontSize = (cardWidth.value * 0.056f).coerceIn(8.5f, 11.2f).sp

    var isCompleted by remember(cardId) { mutableStateOf(false) }
    var isActivelyDragging by remember(cardId) { mutableStateOf(false) }
    var dragKnobOffsetPx by remember(cardId) { mutableFloatStateOf(0f) }
    val animKnobOffsetPx = remember(cardId) { Animatable(0f) }

    LaunchedEffect(cardId) {
        isCompleted = false
        isActivelyDragging = false
        dragKnobOffsetPx = 0f
        animKnobOffsetPx.snapTo(0f)
    }

    val sectionTheme = LocalSectionTheme.current
    val pillBgColor by animateColorAsState(
        targetValue = if (isCompleted) sectionTheme.accentFill else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else tween(220),
        label = "pill_bg"
    )

    val borderColor = if (isCompleted) {
        sectionTheme.accentTint
    } else {
        MutedGrey.copy(alpha = 0.45f)
    }

    val pillBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(ObsidianBackground, GlassPanel)
        )
    }

    // Full 48.dp touch container handles pointer events so touches near the pill edge
    // never leak through to FlipCard's tap-to-flip or Carousel's horizontal swipe.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(cardId, knobSize) {
                val knobSizePx = with(density) { knobSize.toPx() }
                val knobPaddingPx = with(density) { knobPadding.toPx() }
                val knobHalfPx = knobSizePx * 0.5f
                val dragSlopPx = with(density) { 4.dp.toPx() }
                val catchUpDistancePx = with(density) { 24.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Main
                    )
                    down.consume()
                    if (isCompleted) return@awaitEachGesture

                    val maxTravelPx = (size.width - knobSizePx - (knobPaddingPx * 2f)).coerceAtLeast(1f)
                    val startX = down.position.x
                    val startedOnKnob = startX <= (knobSizePx + knobPaddingPx * 3f)
                    var totalDragX = 0f
                    var hasCrossedSlop = false
                    var completedDuringGesture = false

                    scope.launch { animKnobOffsetPx.stop() }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()

                        if (!change.pressed) {
                            break
                        }

                        if (!completedDuringGesture) {
                            val dx = change.position.x - change.previousPosition.x
                            totalDragX = (totalDragX + dx).coerceAtLeast(0f)

                            if (!hasCrossedSlop && totalDragX > dragSlopPx) {
                                hasCrossedSlop = true
                                isActivelyDragging = true
                            }

                            if (hasCrossedSlop) {
                                val rawDragOffset = totalDragX.coerceIn(0f, maxTravelPx)
                                val nextOffset = if (startedOnKnob) {
                                    rawDragOffset
                                } else {
                                    // When starting anywhere inside the pill, smoothly catch the knob
                                    // up to the finger position so swiping right from the middle/right
                                    // reaches 85%+ cleanly without jumping on a pure tap.
                                    val pointerTarget = (change.position.x - knobHalfPx).coerceIn(0f, maxTravelPx)
                                    val blend = (totalDragX / catchUpDistancePx).coerceIn(0f, 1f)
                                    maxOf(rawDragOffset, pointerTarget * blend)
                                }
                                dragKnobOffsetPx = nextOffset

                                if (nextOffset >= maxTravelPx * 0.85f) {
                                    completedDuringGesture = true
                                    isCompleted = true
                                    isActivelyDragging = false
                                    scope.launch {
                                        animKnobOffsetPx.snapTo(nextOffset)
                                        if (latestReducedMotion) {
                                            animKnobOffsetPx.snapTo(maxTravelPx)
                                        } else {
                                            animKnobOffsetPx.animateTo(
                                                targetValue = maxTravelPx,
                                                animationSpec = tween(140)
                                            )
                                        }
                                    }
                                    latestOnSwiped()
                                }
                            }
                        }
                    }

                    if (!completedDuringGesture && !isCompleted) {
                        val releaseOffset = if (isActivelyDragging) dragKnobOffsetPx else animKnobOffsetPx.value
                        isActivelyDragging = false
                        dragKnobOffsetPx = 0f
                        scope.launch {
                            animKnobOffsetPx.snapTo(releaseOffset)
                            if (latestReducedMotion) {
                                animKnobOffsetPx.snapTo(0f)
                            } else {
                                animKnobOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    }
                }
            }
            .testTag("swipe_to_favorite_$cardId"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pillHeight)
                .clip(CircleShape)
                .background(brush = pillBrush)
                .background(pillBgColor)
                .border(width = 1.dp, color = borderColor, shape = CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            // Centered label
            Text(
                text = if (isCompleted) doneText else promptText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = labelFontSize,
                    fontWeight = FontWeight.Bold
                ),
                color = if (isCompleted) sectionTheme.onAccentFill else CrispText.copy(alpha = 0.92f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(
                        start = if (isCompleted) 10.dp else knobSize + 6.dp,
                        end = if (isCompleted) knobSize + 6.dp else 8.dp
                    )
            )

            // Circular knob transformed via graphicsLayer to avoid recomposition
            Box(
                modifier = Modifier
                    .padding(start = knobPadding)
                    .size(knobSize)
                    .graphicsLayer {
                        translationX = if (isActivelyDragging) {
                            dragKnobOffsetPx
                        } else {
                            animKnobOffsetPx.value
                        }
                    }
                    .clip(CircleShape)
                    .background(if (isCompleted) sectionTheme.onAccentFill else CrispText),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCompleted) {
                        Icons.Rounded.Check
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = null,
                    tint = if (isCompleted) sectionTheme.onAccentCircleIcon else ObsidianBackground,
                    modifier = Modifier.fillMaxSize(0.58f)
                )
            }
        }
    }
}
