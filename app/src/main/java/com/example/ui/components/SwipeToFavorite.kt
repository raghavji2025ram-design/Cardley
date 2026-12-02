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
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentGreen
import com.example.ui.theme.CrispText
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.MutedGrey
import com.example.ui.theme.ObsidianBackground
import kotlinx.coroutines.launch

/**
 * Interactive pill slider at the bottom of a Watching card's front face.
 * Dragging from ANYWHERE inside the pill slides the circular knob without
 * recomposing the parent carousel; crossing ~85% locks into "Add ho gaya"
 * and triggers [onSwipedToFavorite].
 */
@Composable
fun SwipeToFavorite(
    cardId: String,
    cardWidth: Dp,
    reducedMotion: Boolean,
    onSwipedToFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val pillHeight = (cardWidth * 0.23f).coerceIn(32.dp, 42.dp)
    val knobPadding = 3.dp
    val knobSize = pillHeight - (knobPadding * 2)
    val labelFontSize = (cardWidth.value * 0.068f).coerceIn(9.5f, 12.5f).sp

    var isCompleted by remember(cardId) { mutableStateOf(false) }
    val knobOffsetPx = remember(cardId) { Animatable(0f) }

    LaunchedEffect(cardId) {
        isCompleted = false
        knobOffsetPx.snapTo(0f)
    }

    val pillBgColor by animateColorAsState(
        targetValue = if (isCompleted) AccentGreen else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else tween(220),
        label = "pill_bg"
    )

    val borderColor = if (isCompleted) AccentGreen else MutedGrey.copy(alpha = 0.45f)

    // Outer 48.dp touch container ensures comfortable touch target height
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("swipe_to_favorite_$cardId"),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(pillHeight)
                .clip(CircleShape)
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(ObsidianBackground, GlassPanel)
                    )
                )
                .background(pillBgColor)
                .border(width = 1.dp, color = borderColor, shape = CircleShape)
                .pointerInput(cardId, isCompleted) {
                    if (isCompleted) return@pointerInput
                    val maxTravelPx = with(density) {
                        (size.width - knobSize.toPx() - (knobPadding * 2).toPx()).coerceAtLeast(1f)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        var completedDuringDrag = false
                        horizontalDrag(down.id) { change ->
                            change.consume()
                            if (!completedDuringDrag) {
                                val deltaX = change.positionChange().x
                                val next = (knobOffsetPx.value + deltaX).coerceIn(0f, maxTravelPx)
                                scope.launch {
                                    knobOffsetPx.snapTo(next)
                                }
                                if (next >= maxTravelPx * 0.85f) {
                                    completedDuringDrag = true
                                    isCompleted = true
                                    scope.launch {
                                        if (reducedMotion) {
                                            knobOffsetPx.snapTo(maxTravelPx)
                                        } else {
                                            knobOffsetPx.animateTo(
                                                targetValue = maxTravelPx,
                                                animationSpec = tween(140)
                                            )
                                        }
                                    }
                                    onSwipedToFavorite()
                                }
                            }
                        }

                        if (!completedDuringDrag && !isCompleted) {
                            scope.launch {
                                if (reducedMotion) {
                                    knobOffsetPx.snapTo(0f)
                                } else {
                                    knobOffsetPx.animateTo(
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
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Centered Hinglish label
            Text(
                text = if (isCompleted) {
                    stringResource(R.string.swipe_favorite_done)
                } else {
                    stringResource(R.string.swipe_favorite_prompt)
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = labelFontSize,
                    fontWeight = FontWeight.Bold
                ),
                color = if (isCompleted) ObsidianBackground else CrispText.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(
                        start = if (isCompleted) 10.dp else knobSize + 8.dp,
                        end = if (isCompleted) knobSize + 8.dp else 10.dp
                    )
            )

            // Circular knob transformed via graphicsLayer to avoid recomposition
            Box(
                modifier = Modifier
                    .padding(start = knobPadding)
                    .size(knobSize)
                    .graphicsLayer {
                        translationX = knobOffsetPx.value
                    }
                    .clip(CircleShape)
                    .background(if (isCompleted) ObsidianBackground else CrispText),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCompleted) {
                        Icons.Rounded.Check
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = null,
                    tint = if (isCompleted) AccentGreen else ObsidianBackground,
                    modifier = Modifier.fillMaxSize(0.58f)
                )
            }
        }
    }
}
