package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.UserProfile
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

private val RegisterCardShape = RoundedCornerShape(26.dp)
private val AvatarSquareShape = RoundedCornerShape(24.dp)
private val InputFieldShape = RoundedCornerShape(14.dp)

@Composable
fun RegisterProfileModal(
    isOpen: Boolean,
    userProfile: UserProfile,
    pendingAvatarPath: String?,
    isProcessingAvatar: Boolean,
    isHinglish: Boolean,
    reducedMotion: Boolean,
    onPickSquarePhoto: () -> Unit,
    onClearPendingPhoto: () -> Unit,
    onSubmit: (firstName: String, lastName: String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = isOpen) {
        onDismiss()
    }

    val sectionTheme = LocalSectionTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(34f),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha.coerceAtLeast(0.76f)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("register_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = if (reducedMotion) fadeIn() else scaleIn(initialScale = 0.94f) + fadeIn(),
            exit = if (reducedMotion) fadeOut() else scaleOut(targetScale = 0.94f) + fadeOut()
        ) {
            val keyboardController = LocalSoftwareKeyboardController.current
            val lastNameFocusRequester = remember { FocusRequester() }
            var firstName by remember(isOpen) { mutableStateOf(userProfile.firstName) }
            var lastName by remember(isOpen) { mutableStateOf(userProfile.lastName) }
            var showValidationError by remember(isOpen) { mutableStateOf(false) }

            LaunchedEffect(isOpen, userProfile.firstName, userProfile.lastName) {
                if (isOpen) {
                    firstName = userProfile.firstName
                    lastName = userProfile.lastName
                    showValidationError = false
                }
            }

            fun attemptSubmit() {
                if (firstName.trim().isEmpty() || lastName.trim().isEmpty()) {
                    showValidationError = true
                    return
                }
                keyboardController?.hide()
                onSubmit(firstName, lastName)
            }

            val avatarBorderBrush = remember(sectionTheme) {
                Brush.linearGradient(
                    colors = listOf(
                        sectionTheme.cardOutlineSecondary,
                        sectionTheme.cardOutline
                    )
                )
            }

            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .clip(RegisterCardShape)
                    .background(sectionTheme.panelBg)
                    .border(1.2.dp, sectionTheme.accentTint.copy(alpha = 0.42f), RegisterCardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .testTag("register_modal_card"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            when {
                                userProfile.isRegistered && isHinglish -> R.string.register_edit_title_hi
                                userProfile.isRegistered -> R.string.register_edit_title
                                isHinglish -> R.string.register_title_hi
                                else -> R.string.register_title
                            }
                        ),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable {
                                keyboardController?.hide()
                                onDismiss()
                            }
                            .testTag("register_skip_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(sectionTheme.surfaceElevated)
                                .border(1.dp, sectionTheme.subtleBorder, CircleShape)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(
                                    when {
                                        userProfile.isRegistered && isHinglish -> R.string.register_close_top_hi
                                        userProfile.isRegistered -> R.string.register_close_top
                                        isHinglish -> R.string.register_skip_hi
                                        else -> R.string.register_skip
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = sectionTheme.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(
                        if (isHinglish) R.string.register_subtitle_hi else R.string.register_subtitle
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = sectionTheme.secondaryText,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 1:1 Square Photo Upload Preview
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .aspectRatio(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val context = LocalContext.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(AvatarSquareShape)
                            .background(sectionTheme.surfaceElevated)
                            .border(2.dp, avatarBorderBrush, AvatarSquareShape)
                            .clickable(onClick = onPickSquarePhoto)
                            .testTag("register_avatar_preview"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pendingAvatarPath != null && File(pendingAvatarPath).exists()) {
                            val req = remember(pendingAvatarPath, context) {
                                ImageRequest.Builder(context)
                                    .data(File(pendingAvatarPath))
                                    .crossfade(false)
                                    .build()
                            }
                            AsyncImage(
                                model = req,
                                contentDescription = stringResource(R.string.cd_user_profile_avatar),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = sectionTheme.accentTint,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = stringResource(R.string.register_photo_badge),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = sectionTheme.secondaryText
                                )
                            }
                        }

                        if (isProcessingAvatar) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ObsidianBackground.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = sectionTheme.accentTint,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    if (pendingAvatarPath != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(ObsidianBackground.copy(alpha = 0.88f))
                                .border(1.dp, sectionTheme.subtleBorder, CircleShape)
                                .clickable(onClick = onClearPendingPhoto)
                                .testTag("register_remove_photo_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = CrispText,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (sectionTheme.isLight) sectionTheme.deepContainer
                            else sectionTheme.deepContainer.copy(alpha = 0.55f)
                        )
                        .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.55f), CircleShape)
                        .clickable(onClick = onPickSquarePhoto)
                        .padding(horizontal = 14.dp)
                        .testTag("register_pick_photo_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_photo),
                        contentDescription = null,
                        tint = sectionTheme.accentTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(
                            when {
                                pendingAvatarPath != null && isHinglish -> R.string.register_photo_change_hi
                                pendingAvatarPath != null -> R.string.register_photo_change
                                isHinglish -> R.string.register_photo_pick_hi
                                else -> R.string.register_photo_pick
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.onDeepContainer
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 1st Input: First Name
                RegisterNameField(
                    label = stringResource(R.string.register_first_name_label),
                    value = firstName,
                    placeholder = stringResource(
                        if (isHinglish) R.string.register_first_name_hint_hi else R.string.register_first_name_hint
                    ),
                    imeAction = ImeAction.Next,
                    onValueChange = {
                        firstName = it
                        if (showValidationError) showValidationError = false
                    },
                    onImeAction = { lastNameFocusRequester.requestFocus() },
                    testTag = "register_first_name_input"
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 2nd Input: Last Name
                RegisterNameField(
                    label = stringResource(R.string.register_last_name_label),
                    value = lastName,
                    placeholder = stringResource(
                        if (isHinglish) R.string.register_last_name_hint_hi else R.string.register_last_name_hint
                    ),
                    imeAction = ImeAction.Done,
                    onValueChange = {
                        lastName = it
                        if (showValidationError) showValidationError = false
                    },
                    onImeAction = { attemptSubmit() },
                    modifier = Modifier.focusRequester(lastNameFocusRequester),
                    testTag = "register_last_name_input"
                )

                if (showValidationError) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.register_name_error_hi else R.string.register_name_error
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("register_validation_error")
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Swipe-to-Register pill action
                val isEditingProfile = userProfile.isRegistered
                val canSubmit = firstName.trim().isNotEmpty() && lastName.trim().isNotEmpty()
                val swipePromptText = stringResource(
                    when {
                        isEditingProfile && isHinglish -> R.string.swipe_save_profile_prompt_hi
                        isEditingProfile -> R.string.swipe_save_profile_prompt
                        isHinglish -> R.string.swipe_register_prompt_hi
                        else -> R.string.swipe_register_prompt
                    }
                )
                val swipeDoneText = stringResource(
                    when {
                        isEditingProfile && isHinglish -> R.string.swipe_save_profile_done_hi
                        isEditingProfile -> R.string.swipe_save_profile_done
                        isHinglish -> R.string.swipe_register_done_hi
                        else -> R.string.swipe_register_done
                    }
                )
                SwipeToRegisterPill(
                    resetKey = isOpen,
                    canSubmit = canSubmit,
                    promptText = swipePromptText,
                    doneText = swipeDoneText,
                    reducedMotion = reducedMotion,
                    onSwipeStart = { keyboardController?.hide() },
                    onValidationFail = { showValidationError = true },
                    onSwipedToRegister = { attemptSubmit() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SwipeToRegisterPill(
    resetKey: Boolean,
    canSubmit: Boolean,
    promptText: String,
    doneText: String,
    reducedMotion: Boolean,
    onSwipeStart: () -> Unit,
    onValidationFail: () -> Unit,
    onSwipedToRegister: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestCanSubmit by rememberUpdatedState(canSubmit)
    val latestOnSwipeStart by rememberUpdatedState(onSwipeStart)
    val latestOnValidationFail by rememberUpdatedState(onValidationFail)
    val latestOnSwiped by rememberUpdatedState(onSwipedToRegister)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    val pillHeight = 54.dp
    val knobPadding = 4.dp
    val knobSize = pillHeight - (knobPadding * 2)
    val knobSizePx = with(density) { knobSize.toPx() }
    val knobPaddingPx = with(density) { knobPadding.toPx() }

    var pillWidthPx by remember(resetKey) { mutableIntStateOf(0) }
    var isCompleted by remember(resetKey) { mutableStateOf(false) }
    var isActivelyDragging by remember(resetKey) { mutableStateOf(false) }
    var dragKnobOffsetPx by remember(resetKey) { mutableFloatStateOf(0f) }
    val animKnobOffsetPx = remember(resetKey) { Animatable(0f) }

    LaunchedEffect(resetKey) {
        isCompleted = false
        isActivelyDragging = false
        dragKnobOffsetPx = 0f
        animKnobOffsetPx.snapTo(0f)
    }

    val sectionTheme = LocalSectionTheme.current
    val pillBgColor by animateColorAsState(
        targetValue = if (isCompleted) sectionTheme.accentFill else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else tween(220),
        label = "register_pill_bg"
    )

    val borderColor = if (isCompleted) {
        sectionTheme.accentTint
    } else {
        sectionTheme.accentTint.copy(alpha = 0.55f)
    }

    val trackBrush = remember(sectionTheme) {
        Brush.horizontalGradient(
            colors = if (sectionTheme.isLight) {
                listOf(
                    sectionTheme.surfaceElevated,
                    sectionTheme.deepContainer
                )
            } else {
                listOf(
                    sectionTheme.surfaceElevated,
                    sectionTheme.deepContainer.copy(alpha = 0.8f)
                )
            }
        )
    }

    val knobColor = when {
        isCompleted -> sectionTheme.onAccentFill
        sectionTheme.isLight -> sectionTheme.accentFill
        else -> CrispText
    }
    val knobIconTint = when {
        isCompleted -> sectionTheme.onAccentCircleIcon
        sectionTheme.isLight -> sectionTheme.onAccentFill
        else -> ObsidianBackground
    }

    val maxTravelPx = (pillWidthPx - knobSizePx - (knobPaddingPx * 2f)).coerceAtLeast(1f)
    val currentKnobOffset = if (isActivelyDragging) dragKnobOffsetPx else animKnobOffsetPx.value
    val dragProgress = (currentKnobOffset / maxTravelPx).coerceIn(0f, 1f)
    val promptAlpha = if (isCompleted) 1f else (1f - dragProgress * 1.45f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(pillHeight)
            .onSizeChanged { pillWidthPx = it.width }
            .pointerInput(resetKey, knobSize) {
                val knobHalfPx = knobSizePx * 0.5f
                val dragSlopPx = with(density) { 6.dp.toPx() }
                val catchUpDistancePx = with(density) { 26.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Main
                    )
                    if (isCompleted) return@awaitEachGesture

                    val travelPx = (size.width - knobSizePx - (knobPaddingPx * 2f)).coerceAtLeast(1f)
                    val startX = down.position.x
                    val startedOnKnob = startX <= (knobSizePx + knobPaddingPx * 3f)
                    var totalDragX = 0f
                    var totalAbsY = 0f
                    var axisLocked: Boolean? = null
                    var completedDuringGesture = false
                    var invalidTriggeredInGesture = false

                    scope.launch { animKnobOffsetPx.stop() }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        val dx = change.position.x - change.previousPosition.x
                        val dy = change.position.y - change.previousPosition.y
                        totalDragX = (totalDragX + dx).coerceAtLeast(0f)
                        totalAbsY += abs(dy)

                        if (axisLocked == null) {
                            val absX = abs(change.position.x - startX)
                            if (absX > dragSlopPx || totalAbsY > dragSlopPx) {
                                axisLocked = (change.position.x - startX) > dragSlopPx && absX >= totalAbsY
                                if (axisLocked == true) {
                                    isActivelyDragging = true
                                    latestOnSwipeStart()
                                }
                            }
                        }

                        if (axisLocked == false) {
                            break
                        }

                        if (axisLocked == true && !completedDuringGesture) {
                            change.consume()
                            val rawDragOffset = totalDragX.coerceIn(0f, travelPx)
                            val nextOffset = if (startedOnKnob) {
                                rawDragOffset
                            } else {
                                val pointerTarget = (change.position.x - knobHalfPx).coerceIn(0f, travelPx)
                                val blend = (totalDragX / catchUpDistancePx).coerceIn(0f, 1f)
                                maxOf(rawDragOffset, pointerTarget * blend)
                            }
                            dragKnobOffsetPx = nextOffset

                            if (nextOffset >= travelPx * 0.82f) {
                                if (latestCanSubmit) {
                                    completedDuringGesture = true
                                    isCompleted = true
                                    isActivelyDragging = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        animKnobOffsetPx.snapTo(nextOffset)
                                        if (latestReducedMotion) {
                                            animKnobOffsetPx.snapTo(travelPx)
                                        } else {
                                            animKnobOffsetPx.animateTo(
                                                targetValue = travelPx,
                                                animationSpec = tween(140)
                                            )
                                        }
                                    }
                                    latestOnSwiped()
                                } else if (!invalidTriggeredInGesture) {
                                    invalidTriggeredInGesture = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnValidationFail()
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
            .clip(CircleShape)
            .background(brush = trackBrush)
            .background(pillBgColor)
            .border(width = 1.2.dp, color = borderColor, shape = CircleShape)
            .testTag("register_swipe_pill"),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = if (isCompleted) doneText else promptText,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.25.sp,
                fontSize = 12.5.sp
            ),
            color = if (isCompleted) sectionTheme.onAccentFill else sectionTheme.primaryText,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = knobSize + 10.dp)
                .graphicsLayer { alpha = promptAlpha }
        )

        Box(
            modifier = Modifier
                .padding(start = knobPadding)
                .size(knobSize)
                .graphicsLayer {
                    translationX = currentKnobOffset
                }
                .clip(CircleShape)
                .background(knobColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isCompleted) {
                    Icons.Rounded.Check
                } else {
                    Icons.AutoMirrored.Rounded.ArrowForward
                },
                contentDescription = null,
                tint = knobIconTint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun RegisterNameField(
    label: String,
    value: String,
    placeholder: String,
    imeAction: ImeAction,
    onValueChange: (String) -> Unit,
    onImeAction: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = sectionTheme.secondaryText
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(InputFieldShape)
                .background(sectionTheme.surfaceElevated)
                .border(1.2.dp, sectionTheme.accentTint.copy(alpha = 0.42f), InputFieldShape)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = sectionTheme.secondaryText.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = sectionTheme.primaryText),
                cursorBrush = SolidColor(sectionTheme.accentTint),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onImeAction() },
                    onDone = { onImeAction() }
                ),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
    }
}
