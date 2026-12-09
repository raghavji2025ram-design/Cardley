package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.model.MediaCategory
import com.example.model.PosterSearchResult
import com.example.model.PosterVariant
import com.example.model.SearchResultsState
import com.example.ui.theme.CrispText
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.MutedGrey
import com.example.ui.theme.ObsidianBackground
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private val SearchSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SearchCardShape = RoundedCornerShape(18.dp)
private val SearchStateBoxShape = RoundedCornerShape(20.dp)

@Composable
fun PosterSearchSheet(
    isOpen: Boolean,
    isHinglish: Boolean,
    searchCategory: MediaCategory,
    searchQuery: String,
    resultsState: SearchResultsState,
    addedIds: Set<String>,
    addingIds: Set<String>,
    selectedVariantTarget: PosterSearchResult? = null,
    posterVariants: List<PosterVariant> = emptyList(),
    selectedVariantUrl: String = "",
    isLoadingVariants: Boolean = false,
    reducedMotion: Boolean,
    onDismiss: () -> Unit,
    onCategoryChange: (MediaCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onAddPosterToWatching: (PosterSearchResult) -> Unit,
    onOpenVariants: (PosterSearchResult) -> Unit = {},
    onSelectVariant: (String) -> Unit = {},
    onCloseVariants: () -> Unit = {},
    onAddSelectedVariant: () -> Unit = {},
    onPickGalleryPhoto: (() -> Unit)? = null
) {
    BackHandler(enabled = isOpen && selectedVariantTarget == null) {
        onDismiss()
    }

    val sectionTheme = LocalSectionTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(22f),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("search_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            val topRimTintState = rememberUpdatedState(sectionTheme.accentTint)
            val density = LocalDensity.current
            val scope = rememberCoroutineScope()
            val keyboardController = LocalSoftwareKeyboardController.current
            val focusRequester = remember { FocusRequester() }
            var sheetOffsetY by remember { mutableFloatStateOf(0f) }
            var settleJob by remember { mutableStateOf<Job?>(null) }
            var isHandleDragging by remember { mutableStateOf(false) }
            val latestOnDismiss by rememberUpdatedState(onDismiss)
            val dismissThresholdPx = with(density) { 100.dp.toPx() }
            val dismissVelocityPx = with(density) { 750.dp.toPx() }

            LaunchedEffect(isOpen) {
                if (isOpen) {
                    settleJob?.cancel()
                    sheetOffsetY = 0f
                    isHandleDragging = false
                }
            }

            fun settleSheet(velocityY: Float) {
                isHandleDragging = false
                if (sheetOffsetY >= dismissThresholdPx ||
                    (sheetOffsetY > 24f && velocityY >= dismissVelocityPx)
                ) {
                    settleJob?.cancel()
                    keyboardController?.hide()
                    latestOnDismiss()
                } else if (sheetOffsetY > 0f) {
                    settleJob?.cancel()
                    settleJob = scope.launch {
                        animate(
                            initialValue = sheetOffsetY,
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { value, _ ->
                            sheetOffsetY = value
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .statusBarsPadding()
                    .graphicsLayer {
                        translationY = sheetOffsetY
                    }
                    .clip(SearchSheetShape)
                    .background(sectionTheme.panelBg)
                    .drawWithCache {
                        val cornerRadius =
                            28.dp.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
                        val strokePx = 1.dp.toPx()
                        val halfStroke = strokePx * 0.5f
                        val topRimPath = Path().apply {
                            arcTo(
                                rect = Rect(
                                    left = halfStroke,
                                    top = halfStroke,
                                    right = cornerRadius * 2f - halfStroke,
                                    bottom = cornerRadius * 2f - halfStroke
                                ),
                                startAngleDegrees = 180f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = true
                            )
                            lineTo(size.width - cornerRadius, halfStroke)
                            arcTo(
                                rect = Rect(
                                    left = size.width - cornerRadius * 2f + halfStroke,
                                    top = halfStroke,
                                    right = size.width - halfStroke,
                                    bottom = cornerRadius * 2f - halfStroke
                                ),
                                startAngleDegrees = 270f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false
                            )
                        }
                        val topRimBrush = Brush.verticalGradient(
                            0f to topRimTintState.value.copy(alpha = 0.35f),
                            0.72f to topRimTintState.value.copy(alpha = 0.14f),
                            1f to Color.Transparent,
                            startY = 0f,
                            endY = cornerRadius
                        )
                        onDrawWithContent {
                            drawContent()
                            drawPath(
                                path = topRimPath,
                                brush = topRimBrush,
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp)
            ) {
                // Top drag handle + title bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(dismissThresholdPx, dismissVelocityPx) {
                            val tracker = VelocityTracker()
                            var cumulativeDragY = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    settleJob?.cancel()
                                    isHandleDragging = true
                                    cumulativeDragY = sheetOffsetY
                                    tracker.resetTracking()
                                },
                                onDragEnd = {
                                    settleSheet(tracker.calculateVelocity().y)
                                },
                                onDragCancel = {
                                    settleSheet(0f)
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    cumulativeDragY += dragAmount
                                    tracker.addPosition(change.uptimeMillis, Offset(0f, cumulativeDragY))
                                    sheetOffsetY = (sheetOffsetY + dragAmount).coerceAtLeast(0f)
                                }
                            )
                        }
                        .padding(top = 12.dp, bottom = 8.dp)
                        .testTag("search_drag_handle_area")
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = if (isHandleDragging) 52.dp else 44.dp, height = 5.dp)
                            .clip(CircleShape)
                        .background(
                            if (isHandleDragging) sectionTheme.accentTint.copy(alpha = 0.85f)
                            else sectionTheme.secondaryText.copy(alpha = 0.45f)
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.search_title_hi else R.string.search_title
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            color = sectionTheme.primaryText
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onPickGalleryPhoto != null) {
                                IconButton(
                                    onClick = {
                                        keyboardController?.hide()
                                        onPickGalleryPhoto()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (sectionTheme.isLight) sectionTheme.deepContainer
                                            else sectionTheme.deepContainer.copy(alpha = 0.55f)
                                        )
                                        .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.65f), CircleShape)
                                        .testTag("search_gallery_photo_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_photo),
                                        contentDescription = stringResource(R.string.cd_pick_gallery_photo),
                                        tint = sectionTheme.accentTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(sectionTheme.surfaceElevated)
                                    .border(1.dp, sectionTheme.subtleBorder, CircleShape)
                                    .testTag("search_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close_search),
                                    tint = sectionTheme.primaryText
                                )
                            }
                        }
                    }
                }

                // Search input field
                val hintResId = when (searchCategory) {
                    MediaCategory.ANIME -> if (isHinglish) R.string.search_hint_anime_hi else R.string.search_hint_anime
                    MediaCategory.SERIES -> if (isHinglish) R.string.search_hint_series_hi else R.string.search_hint_series
                    MediaCategory.MOVIE -> if (isHinglish) R.string.search_hint_movie_hi else R.string.search_hint_movie
                    MediaCategory.ANIMATED -> if (isHinglish) R.string.search_hint_animated_hi else R.string.search_hint_animated
                }
                SearchInputPill(
                    query = searchQuery,
                    placeholder = stringResource(hintResId),
                    focusRequester = focusRequester,
                    onQueryChange = onQueryChange,
                    onSearchAction = {
                        keyboardController?.hide()
                        onSubmitSearch()
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Locked active section banner: keeps Anime, Series, and Movie strictly separate
                SearchLockedSectionPill(
                    category = searchCategory,
                    isHinglish = isHinglish
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Results area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    when (resultsState) {
                        SearchResultsState.Idle -> {
                            SearchStatusCard(
                                message = stringResource(
                                    if (isHinglish) R.string.search_idle_prompt_hi else R.string.search_idle_prompt
                                ),
                                testTag = "search_idle_state"
                            )
                        }

                        SearchResultsState.Loading -> {
                            CircularProgressIndicator(
                                color = sectionTheme.accentTint,
                                trackColor = sectionTheme.deepContainer.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("search_loading_indicator")
                            )
                        }

                        SearchResultsState.Empty -> {
                            SearchStatusCard(
                                message = stringResource(
                                    if (isHinglish) R.string.search_empty_results_hi else R.string.search_empty_results
                                ),
                                testTag = "search_empty_state"
                            )
                        }

                        SearchResultsState.Error -> {
                            SearchStatusCard(
                                message = stringResource(
                                    if (isHinglish) R.string.search_error_hi else R.string.search_error
                                ),
                                showRetry = true,
                                onRetry = onSubmitSearch,
                                testTag = "search_error_state"
                            )
                        }

                        is SearchResultsState.Success -> {
                            val promptText = stringResource(
                                if (isHinglish) R.string.swipe_watching_prompt_hi else R.string.swipe_watching_prompt
                            )
                            val addingText = stringResource(R.string.swipe_watching_adding)
                            val addedText = stringResource(
                                if (isHinglish) R.string.swipe_watching_added_hi else R.string.swipe_watching_added
                            )
                            var heldSearchResult by remember(resultsState.items) {
                                mutableStateOf<PosterSearchResult?>(null)
                            }

                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("search_results_grid"),
                                    contentPadding = PaddingValues(bottom = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    itemsIndexed(
                                        items = resultsState.items,
                                        key = { _, item -> item.id }
                                    ) { index, item ->
                                        SearchPosterCard(
                                            result = item,
                                            isHinglish = isHinglish,
                                            isAdded = item.id in addedIds,
                                            isAdding = item.id in addingIds,
                                            promptText = promptText,
                                            addingText = addingText,
                                            addedText = addedText,
                                            reducedMotion = reducedMotion,
                                            testTag = "search_result_card_$index",
                                            onOpenVariants = { onOpenVariants(item) },
                                            onLongPressChange = { holding ->
                                                heldSearchResult = if (holding) {
                                                    item
                                                } else if (heldSearchResult?.id == item.id) {
                                                    null
                                                } else {
                                                    heldSearchResult
                                                }
                                            },
                                            onSwipedToWatching = { onAddPosterToWatching(item) }
                                        )
                                    }
                                }

                                PosterNameFloatingPill(
                                    visible = heldSearchResult != null,
                                    title = heldSearchResult?.title.orEmpty(),
                                    reducedMotion = reducedMotion,
                                    testTag = "search_poster_name_pill",
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 6.dp, start = 12.dp, end = 12.dp)
                                        .zIndex(8f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isOpen) {
            PosterVariantsModal(
                target = selectedVariantTarget,
                variants = posterVariants,
                selectedVariantUrl = selectedVariantUrl,
                isLoading = isLoadingVariants,
                isAdded = selectedVariantTarget?.id in addedIds,
                isAdding = selectedVariantTarget?.id in addingIds,
                isHinglish = isHinglish,
                reducedMotion = reducedMotion,
                onSelectVariant = onSelectVariant,
                onDismiss = onCloseVariants,
                onAddSelectedVariant = onAddSelectedVariant
            )
        }
    }
}

@Composable
private fun SearchInputPill(
    query: String,
    placeholder: String,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSearchAction: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(CircleShape)
            .background(sectionTheme.surfaceElevated)
            .border(1.2.dp, sectionTheme.accentTint.copy(alpha = 0.45f), CircleShape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = sectionTheme.accentTint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = sectionTheme.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = sectionTheme.primaryText),
                cursorBrush = SolidColor(sectionTheme.accentTint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("search_query_input")
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .size(40.dp)
                    .testTag("search_clear_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_clear_search),
                    tint = sectionTheme.secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchLockedSectionPill(
    category: MediaCategory,
    isHinglish: Boolean
) {
    val sectionTheme = LocalSectionTheme.current
    val labelRes = when (category) {
        MediaCategory.ANIME -> if (isHinglish) R.string.search_lock_anime_hi else R.string.search_lock_anime
        MediaCategory.SERIES -> if (isHinglish) R.string.search_lock_series_hi else R.string.search_lock_series
        MediaCategory.MOVIE -> if (isHinglish) R.string.search_lock_movie_hi else R.string.search_lock_movie
        MediaCategory.ANIMATED -> if (isHinglish) R.string.search_lock_animated_hi else R.string.search_lock_animated
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (sectionTheme.isLight) sectionTheme.deepContainer
                else sectionTheme.deepContainer.copy(alpha = 0.40f)
            )
            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.48f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .testTag("search_locked_category_pill"),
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
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = sectionTheme.onDeepContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SearchStatusCard(
    message: String,
    showRetry: Boolean = false,
    onRetry: () -> Unit = {},
    testTag: String
) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .widthIn(min = 220.dp, max = 300.dp)
            .clip(SearchStateBoxShape)
            .background(sectionTheme.surfaceElevated)
            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.28f), SearchStateBoxShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = sectionTheme.accentTint,
            modifier = Modifier.size(30.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = sectionTheme.primaryText,
            textAlign = TextAlign.Center
        )
        if (showRetry) {
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(sectionTheme.accentFill)
                    .then(
                        if (sectionTheme.accentFillBorder.alpha > 0f) {
                            Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 20.dp)
                    .testTag("search_retry_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.search_retry),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.onAccentFill
                )
            }
        }
    }
}

@Composable
private fun SearchPosterCard(
    result: PosterSearchResult,
    isHinglish: Boolean,
    isAdded: Boolean,
    isAdding: Boolean,
    promptText: String,
    addingText: String,
    addedText: String,
    reducedMotion: Boolean,
    testTag: String,
    onOpenVariants: () -> Unit = {},
    onLongPressChange: (Boolean) -> Unit = {},
    onSwipedToWatching: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val haptic = LocalHapticFeedback.current
    val latestOnLongPressChange by rememberUpdatedState(onLongPressChange)
    val latestOnOpenVariants by rememberUpdatedState(onOpenVariants)
    var isHolding by remember(result.id) { mutableStateOf(false) }

    DisposableEffect(result.id) {
        onDispose {
            if (isHolding) {
                isHolding = false
                latestOnLongPressChange(false)
            }
        }
    }

    val holdScale by animateFloatAsState(
        targetValue = if (isHolding) 1.025f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(stiffness = Spring.StiffnessMediumLow),
        label = "search_hold_scale"
    )

    val cardOutlineBrush = remember(sectionTheme, isAdded, isHolding) {
        val outlineAlpha = if (isAdded || isHolding) {
            sectionTheme.cardOutlineCenterAlpha
        } else {
            sectionTheme.cardOutlineSideAlpha
        }
        Brush.linearGradient(
            colors = listOf(
                sectionTheme.cardOutlineSecondary.copy(alpha = outlineAlpha),
                sectionTheme.cardOutline.copy(alpha = outlineAlpha)
            )
        )
    }
    val bottomScrimBrush = remember {
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.46f to ObsidianBackground.copy(alpha = 0.16f),
            0.72f to ObsidianBackground.copy(alpha = 0.72f),
            1f to ObsidianBackground.copy(alpha = 0.95f)
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .graphicsLayer {
                scaleX = holdScale
                scaleY = holdScale
            }
            .clip(SearchCardShape)
            .background(ObsidianBackground)
            .border(
                width = if (isAdded || isHolding) 1.7.dp else 1.2.dp,
                brush = cardOutlineBrush,
                shape = SearchCardShape
            )
            .pointerInput(result.id) {
                detectTapGestures(
                    onTap = {
                        latestOnOpenVariants()
                    },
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
                    }
                )
            }
            .testTag(testTag)
    ) {
        val cardWidth = maxWidth
        val context = androidx.compose.ui.platform.LocalContext.current
        val posterRequest = remember(result.posterUrl, context) {
            coil.request.ImageRequest.Builder(context)
                .data(result.posterUrl)
                .crossfade(120)
                .build()
        }

        AsyncImage(
            model = posterRequest,
            contentDescription = result.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Dark bottom scrim so title + swipe-to-watching pill stay crisp over bright artwork
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bottomScrimBrush)
        )

        // Subtle Variants pill badge in top-right corner
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(7.dp)
                .clip(CircleShape)
                .background(ObsidianBackground.copy(alpha = 0.84f))
                .border(0.9.dp, sectionTheme.accentTint.copy(alpha = 0.65f), CircleShape)
                .clickable(onClick = latestOnOpenVariants)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("${testTag}_variants_badge"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_photo),
                contentDescription = stringResource(R.string.cd_open_variants),
                tint = sectionTheme.accentTint,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = stringResource(
                    if (isHinglish) R.string.variants_chip_label_hi else R.string.variants_chip_label
                ),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = CrispText,
                maxLines = 1
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = result.title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    lineHeight = 15.sp
                ),
                color = CrispText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Text(
                text = result.subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MutedGrey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            SwipeToWatchingPill(
                resultId = result.id,
                cardWidth = cardWidth,
                isAdded = isAdded,
                isAdding = isAdding,
                promptText = promptText,
                addingText = addingText,
                addedText = addedText,
                reducedMotion = reducedMotion,
                onSwiped = onSwipedToWatching
            )
        }
    }
}

/**
 * Horizontal swipe pill inside a vertically-scrolling grid card.
 * Axis-locks on horizontal drag (> vertical drag) so vertical scrolling inside
 * LazyVerticalGrid works smoothly without false swipe triggers.
 */
@Composable
internal fun SwipeToWatchingPill(
    resultId: String,
    cardWidth: Dp,
    isAdded: Boolean,
    isAdding: Boolean,
    promptText: String,
    addingText: String,
    addedText: String,
    reducedMotion: Boolean,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val latestOnSwiped by rememberUpdatedState(onSwiped)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)
    val latestLocked by rememberUpdatedState(isAdded || isAdding)

    val pillHeight = (cardWidth * 0.24f).coerceIn(34.dp, 40.dp)
    val knobPadding = 3.dp
    val knobSize = pillHeight - (knobPadding * 2)
    val labelFontSize = (cardWidth.value * 0.058f).coerceIn(8.6f, 11.2f).sp

    var isActivelyDragging by remember(resultId) { mutableStateOf(false) }
    var dragKnobOffsetPx by remember(resultId) { mutableFloatStateOf(0f) }
    val animKnobOffsetPx = remember(resultId) { Animatable(0f) }

    LaunchedEffect(resultId, isAdded, isAdding) {
        if (!isAdded && !isAdding) {
            isActivelyDragging = false
            dragKnobOffsetPx = 0f
            animKnobOffsetPx.snapTo(0f)
        }
    }

    val sectionTheme = LocalSectionTheme.current
    val pillBgColor by animateColorAsState(
        targetValue = when {
            isAdded -> sectionTheme.accentFill
            isAdding -> sectionTheme.deepContainer
            else -> Color.Transparent
        },
        animationSpec = if (reducedMotion) snap() else tween(200),
        label = "watch_pill_bg"
    )

    val borderColor = when {
        isAdded -> sectionTheme.accentTint
        isAdding -> sectionTheme.accentTint.copy(alpha = 0.7f)
        else -> sectionTheme.accentTint.copy(alpha = 0.45f)
    }

    val pillBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(ObsidianBackground, GlassPanel)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(resultId, knobSize) {
                val knobSizePx = with(density) { knobSize.toPx() }
                val knobPaddingPx = with(density) { knobPadding.toPx() }
                val knobHalfPx = knobSizePx * 0.5f
                val dragSlopPx = with(density) { 6.dp.toPx() }
                val catchUpDistancePx = with(density) { 24.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Main
                    )
                    if (latestLocked) return@awaitEachGesture

                    val maxTravelPx = (size.width - knobSizePx - (knobPaddingPx * 2f)).coerceAtLeast(1f)
                    val startX = down.position.x
                    val startedOnKnob = startX <= (knobSizePx + knobPaddingPx * 3f)
                    var totalDragX = 0f
                    var totalAbsY = 0f
                    var axisLocked: Boolean? = null // true = horizontal pill drag, false = vertical scroll
                    var completedDuringGesture = false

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
                                }
                            }
                        }

                        if (axisLocked == false) {
                            // Yield immediately to parent LazyVerticalGrid scrolling
                            break
                        }

                        if (axisLocked == true && !completedDuringGesture) {
                            change.consume()
                            val rawDragOffset = totalDragX.coerceIn(0f, maxTravelPx)
                            val nextOffset = if (startedOnKnob) {
                                rawDragOffset
                            } else {
                                val pointerTarget = (change.position.x - knobHalfPx).coerceIn(0f, maxTravelPx)
                                val blend = (totalDragX / catchUpDistancePx).coerceIn(0f, 1f)
                                maxOf(rawDragOffset, pointerTarget * blend)
                            }
                            dragKnobOffsetPx = nextOffset

                            if (nextOffset >= maxTravelPx * 0.82f) {
                                completedDuringGesture = true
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

                    if (!completedDuringGesture && !latestLocked) {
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
            .testTag("swipe_to_watching_$resultId"),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(pillHeight)
                .clip(CircleShape)
                .background(brush = pillBrush)
                .background(pillBgColor)
                .border(width = 1.dp, color = borderColor, shape = CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            val maxTravelPx = with(density) {
                (maxWidth - knobSize - (knobPadding * 2)).toPx().coerceAtLeast(1f)
            }

            LaunchedEffect(resultId, isAdded, isAdding, maxTravelPx) {
                if (isAdded || isAdding) {
                    animKnobOffsetPx.snapTo(maxTravelPx)
                }
            }

            val labelText = when {
                isAdded -> addedText
                isAdding -> addingText
                else -> promptText
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = labelFontSize,
                    fontWeight = FontWeight.Bold
                ),
                color = if (isAdded) sectionTheme.onAccentFill else CrispText.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(
                        start = if (isAdded || isAdding) 10.dp else knobSize + 8.dp,
                        end = if (isAdded || isAdding) knobSize + 8.dp else 10.dp
                    )
            )

            Box(
                modifier = Modifier
                    .padding(start = knobPadding)
                    .size(knobSize)
                    .graphicsLayer {
                        translationX = when {
                            isAdded || isAdding -> maxTravelPx
                            isActivelyDragging -> dragKnobOffsetPx
                            else -> animKnobOffsetPx.value
                        }
                    }
                    .clip(CircleShape)
                    .background(if (isAdded) sectionTheme.onAccentFill else CrispText),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isAdding -> {
                        CircularProgressIndicator(
                            color = sectionTheme.deepContainer,
                            strokeWidth = 2.dp,
                            modifier = Modifier.fillMaxSize(0.58f)
                        )
                    }

                    isAdded -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = sectionTheme.onAccentCircleIcon,
                            modifier = Modifier.fillMaxSize(0.58f)
                        )
                    }

                    else -> {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = ObsidianBackground,
                            modifier = Modifier.fillMaxSize(0.58f)
                        )
                    }
                }
            }
        }
    }
}
