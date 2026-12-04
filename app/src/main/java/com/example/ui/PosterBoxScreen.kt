package com.example.ui

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AppLanguage
import com.example.model.MediaCategory
import com.example.ui.components.Carousel
import com.example.ui.components.CarouselStyle
import com.example.ui.components.PosterSearchSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.SwipeToFavorite
import com.example.ui.theme.AccentGreen
import com.example.ui.theme.CrispText
import com.example.ui.theme.DeepGreen
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.MutedGrey
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SilkLime
import com.example.ui.theme.SilkPurple
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val EmptyStateShape = RoundedCornerShape(20.dp)

/**
 * Single-screen mobile-first viewport for MY EXP.
 * Fits edge-to-edge within the device viewport (max-width 440.dp centered) with zero page scroll.
 */
@Composable
fun PosterBoxScreen(
    viewModel: PosterViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isHinglish = uiState.settings.language == AppLanguage.HINGLISH

    val reducedMotion = remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addPhotoToCurrentWatching(uri)
            viewModel.closeSearch()
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCardsBackup(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCardsBackup(uri)
        }
    }

    var lastHeaderPointerDownId by remember { mutableStateOf<PointerId?>(null) }

    BackHandler(enabled = uiState.isCategoryMenuOpen && !uiState.isSettingsOpen && !uiState.isSearchOpen) {
        viewModel.closeCategoryMenu()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .pointerInput(uiState.isCategoryMenuOpen, uiState.isSettingsOpen, uiState.isSearchOpen) {
                if (uiState.isCategoryMenuOpen && !uiState.isSettingsOpen && !uiState.isSearchOpen) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val downChange = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                            if (downChange != null) {
                                if (downChange.id == lastHeaderPointerDownId) {
                                    lastHeaderPointerDownId = null
                                } else {
                                    lastHeaderPointerDownId = null
                                    viewModel.closeCategoryMenu(fromOutsideTouch = true)
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Phone-sized centered container (max-width 440.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. HEADER
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                PosterBoxHeader(
                    activeCategory = uiState.activeCategory,
                    isMenuOpen = uiState.isCategoryMenuOpen,
                    reducedMotion = reducedMotion,
                    onHeaderPointerDown = { pointerId -> lastHeaderPointerDownId = pointerId },
                    onToggleMenu = viewModel::toggleCategoryMenu,
                    onSelectCategory = viewModel::selectCategory
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 2. FAVORITES SECTION (slightly larger)
            val centerFavorite = uiState.favorites.getOrNull(uiState.favoritesCenterIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.06f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(42.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.section_favorites),
                        style = MaterialTheme.typography.titleMedium,
                        color = CrispText
                    )

                    if (centerFavorite != null && !centerFavorite.isPlaceholder) {
                        val removeFavCd = stringResource(R.string.cd_remove_favorite)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = viewModel::removeCenterFavoriteCard)
                                .semantics { contentDescription = removeFavCd }
                                .testTag("favorites_remove_button"),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(CircleShape)
                                    .background(GlassPanel)
                                    .border(1.dp, AccentGreen.copy(alpha = 0.35f), CircleShape)
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete_outline),
                                    contentDescription = null,
                                    tint = AccentGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.action_remove_bg_hi else R.string.action_remove_bg
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CrispText
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.favorites.isEmpty()) {
                        FavoritesEmptyState(
                            message = stringResource(
                                if (isHinglish) R.string.empty_favorites_message_hi else R.string.empty_favorites_message
                            )
                        )
                    } else {
                        // Cached soft green glow circle behind center card
                        Spacer(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithCache {
                                    val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                                    val glowRadius = size.minDimension * 0.56f
                                    val glowBrush = Brush.radialGradient(
                                        colors = listOf(
                                            AccentGreen.copy(alpha = 0.24f),
                                            DeepGreen.copy(alpha = 0.14f),
                                            Color.Transparent
                                        ),
                                        center = centerOffset,
                                        radius = glowRadius
                                    )
                                    onDrawBehind {
                                        drawCircle(
                                            brush = glowBrush,
                                            radius = glowRadius,
                                            center = centerOffset
                                        )
                                    }
                                }
                        )

                        Carousel(
                            cards = uiState.favorites,
                            centerIndex = uiState.favoritesCenterIndex,
                            isCenterFlipped = uiState.isFavoritesCenterFlipped,
                            style = CarouselStyle.FANNED,
                            heightFraction = 0.80f,
                            enableSideBlur = uiState.settings.sideCardsBlur,
                            defaultBackgroundResId = R.drawable.favorite_card_default_bg,
                            reducedMotion = reducedMotion,
                            testTagPrefix = "favorites",
                            onSelectIndex = { viewModel.selectFavoritesIndex(it) },
                            onSwipeSelectIndex = { viewModel.selectFavoritesIndex(it, fromSwipe = true) },
                            onFlipCenter = viewModel::toggleFavoritesCenterFlip,
                            onInteractionChange = viewModel::setFavoritesUserTouching
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.favorites.isNotEmpty()) {
                        FavoritesDotsIndicator(
                            count = uiState.favorites.size,
                            activeIndex = uiState.favoritesCenterIndex,
                            reducedMotion = reducedMotion,
                            onDotClick = { viewModel.selectFavoritesIndex(it) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. WATCHING SECTION (medium size)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.0f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(34.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.section_watching),
                        style = MaterialTheme.typography.titleMedium,
                        color = CrispText
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.watching.isEmpty()) {
                        WatchingEmptyState(
                            message = stringResource(
                                if (isHinglish) R.string.empty_watching_message_hi else R.string.empty_watching_message
                            )
                        )
                    } else {
                        // GPU-rotated conic-gradient green glow with cached Brushes (zero per-frame redraws)
                        WatchingConicGlow(
                            animateRotation = uiState.settings.glowRotation && !reducedMotion
                        )

                        val swipePromptText = stringResource(
                            if (isHinglish) R.string.swipe_favorite_prompt_hi else R.string.swipe_favorite_prompt
                        )
                        val swipeDoneText = stringResource(
                            if (isHinglish) R.string.swipe_favorite_done_hi else R.string.swipe_favorite_done
                        )

                        Carousel(
                            cards = uiState.watching,
                            centerIndex = uiState.watchingCenterIndex,
                            isCenterFlipped = uiState.isWatchingCenterFlipped,
                            style = CarouselStyle.STANDARD,
                            heightFraction = uiState.settings.watchingCardSize.heightFraction,
                            enableSideBlur = uiState.settings.sideCardsBlur,
                            defaultBackgroundResId = R.drawable.watching_card_default_bg,
                            reducedMotion = reducedMotion,
                            testTagPrefix = "watching",
                            onSelectIndex = { viewModel.selectWatchingIndex(it) },
                            onSwipeSelectIndex = { viewModel.selectWatchingIndex(it, fromSwipe = true) },
                            onFlipCenter = viewModel::toggleWatchingCenterFlip,
                            centerFrontOverlay = { card, cardWidth ->
                                SwipeToFavorite(
                                    cardId = card.id,
                                    cardWidth = cardWidth,
                                    promptText = swipePromptText,
                                    doneText = swipeDoneText,
                                    reducedMotion = reducedMotion,
                                    onSwipedToFavorite = { viewModel.favoriteWatchingCard(card.id) },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4. BOTTOM PILL BAR (always visible)
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                BottomPillBar(
                    onRemoveClick = viewModel::removeCenterWatchingCard,
                    onPlusSearchClick = viewModel::openSearch,
                    onSettingsClick = viewModel::openSettings
                )
            }
        }

        // Top green toast notification
        TopGreenToast(
            message = uiState.activeToast?.message,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 20.dp, end = 20.dp)
                .zIndex(30f)
        )

        // Settings bottom sheet
        SettingsSheet(
            isOpen = uiState.isSettingsOpen,
            settings = uiState.settings,
            onDismiss = viewModel::closeSettings,
            onLanguageChange = viewModel::setLanguage,
            onAutoRotateChange = viewModel::setAutoRotate,
            onRotationSpeedChange = viewModel::setRotationSpeed,
            onSideCardsBlurChange = viewModel::setSideCardsBlur,
            onGlowRotationChange = viewModel::setGlowRotation,
            onSoundEffectsChange = viewModel::setSoundEffects,
            onWatchingCardSizeChange = viewModel::setWatchingCardSize,
            onExportCards = {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                exportBackupLauncher.launch("my_exp_backup_$timestamp.zip")
            },
            onImportCards = {
                importBackupLauncher.launch(arrayOf("*/*"))
            }
        )

        // Poster search prototype sheet
        PosterSearchSheet(
            isOpen = uiState.isSearchOpen,
            isHinglish = isHinglish,
            searchCategory = uiState.searchCategory,
            searchQuery = uiState.searchQuery,
            resultsState = uiState.searchResultsState,
            addedIds = uiState.addedSearchIds,
            addingIds = uiState.addingSearchIds,
            reducedMotion = reducedMotion,
            onDismiss = viewModel::closeSearch,
            onCategoryChange = viewModel::setSearchCategory,
            onQueryChange = viewModel::onSearchQueryChange,
            onSubmitSearch = viewModel::submitSearch,
            onAddPosterToWatching = viewModel::addSearchPosterToWatching,
            onPickGalleryPhoto = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        )
    }
}

@Composable
private fun PosterBoxHeader(
    activeCategory: MediaCategory,
    isMenuOpen: Boolean,
    reducedMotion: Boolean,
    onHeaderPointerDown: (PointerId) -> Unit,
    onToggleMenu: () -> Unit,
    onSelectCategory: (MediaCategory) -> Unit
) {
    val menuToggleCd = stringResource(R.string.cd_toggle_category_menu)
    val myExpInteractionSource = remember { MutableInteractionSource() }
    val myExpBorderBrush = remember(isMenuOpen) {
        Brush.horizontalGradient(
            colors = if (isMenuOpen) {
                listOf(SilkPurple, SilkLime)
            } else {
                listOf(SilkPurple.copy(alpha = 0.85f), SilkLime.copy(alpha = 0.85f))
            }
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                        if (down != null) {
                            onHeaderPointerDown(down.id)
                        }
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = myExpInteractionSource,
                    indication = null,
                    onClick = onToggleMenu
                )
                .semantics { contentDescription = menuToggleCd }
                .testTag("my_exp_menu_button"),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (isMenuOpen) 1.6.dp else 1.2.dp,
                        brush = myExpBorderBrush,
                        shape = CircleShape
                    )
                    .indication(myExpInteractionSource, ripple()),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.my_exp_button_texture),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.36f else 0.12f),
                                0.55f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.42f else 0.22f),
                                1f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.46f else 0.32f)
                            )
                        )
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = ObsidianBackground.copy(alpha = 0.92f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 6f
                        )
                    ),
                    color = CrispText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = isMenuOpen,
                enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(160)),
                exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(140))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryOptionButton(
                        label = stringResource(R.string.category_anime),
                        isSelected = activeCategory == MediaCategory.ANIME,
                        enabled = isMenuOpen,
                        testTag = "category_button_anime",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectCategory(MediaCategory.ANIME) }
                    )
                    CategoryOptionButton(
                        label = stringResource(R.string.category_series),
                        isSelected = activeCategory == MediaCategory.SERIES,
                        enabled = isMenuOpen,
                        testTag = "category_button_series",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectCategory(MediaCategory.SERIES) }
                    )
                    CategoryOptionButton(
                        label = stringResource(R.string.category_movie),
                        isSelected = activeCategory == MediaCategory.MOVIE,
                        enabled = isMenuOpen,
                        testTag = "category_button_movie",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectCategory(MediaCategory.MOVIE) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryOptionButton(
    label: String,
    isSelected: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val optionInteractionSource = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) AccentGreen else DeepGreen.copy(alpha = 0.45f),
        label = "cat_bg_$testTag"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) ObsidianBackground else CrispText,
        label = "cat_text_$testTag"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) AccentGreen else AccentGreen.copy(alpha = 0.5f),
        label = "cat_border_$testTag"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                enabled = enabled,
                interactionSource = optionInteractionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(CircleShape)
                .background(containerColor)
                .border(1.dp, borderColor, CircleShape)
                .indication(optionInteractionSource, ripple())
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FavoritesDotsIndicator(
    count: Int,
    activeIndex: Int,
    reducedMotion: Boolean,
    onDotClick: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val isActive = index == activeIndex
            val dotWidth by animateDpAsState(
                targetValue = if (isActive) 18.dp else 6.dp,
                animationSpec = if (reducedMotion) snap() else tween(260),
                label = "dot_width"
            )
            val dotColor by animateColorAsState(
                targetValue = if (isActive) AccentGreen else MutedGrey.copy(alpha = 0.45f),
                animationSpec = if (reducedMotion) snap() else tween(260),
                label = "dot_color"
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = dotWidth, height = 6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .clickable { onDotClick(index) }
                    .testTag("favorites_dot_$index")
            )
        }
    }
}

@Composable
private fun WatchingConicGlow(
    animateRotation: Boolean
) {
    val angleState = if (animateRotation) {
        val transition = rememberInfiniteTransition(label = "conic_glow")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "conic_angle"
        )
    } else {
        null
    }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                rotationZ = angleState?.value ?: 0f
            }
            .drawWithCache {
                val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                val glowRadius = size.minDimension * 0.54f
                val sweepBrush = Brush.sweepGradient(
                    colors = listOf(
                        AccentGreen.copy(alpha = 0.28f),
                        DeepGreen.copy(alpha = 0.12f),
                        ObsidianBackground.copy(alpha = 0.1f),
                        AccentGreen.copy(alpha = 0.22f),
                        DeepGreen.copy(alpha = 0.16f),
                        AccentGreen.copy(alpha = 0.28f)
                    ),
                    center = centerOffset
                )
                val radialFadeBrush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        ObsidianBackground.copy(alpha = 0.65f),
                        ObsidianBackground
                    ),
                    center = centerOffset,
                    radius = glowRadius
                )
                onDrawBehind {
                    drawCircle(
                        brush = sweepBrush,
                        radius = glowRadius,
                        center = centerOffset
                    )
                    drawCircle(
                        brush = radialFadeBrush,
                        radius = glowRadius,
                        center = centerOffset
                    )
                }
            }
    )
}

@Composable
private fun FavoritesEmptyState(message: String) {
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 210.dp, max = 270.dp)
            .clip(EmptyStateShape)
            .background(GlassPanel.copy(alpha = 0.8f))
            .border(1.dp, AccentGreen.copy(alpha = 0.28f), EmptyStateShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("favorites_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = AccentGreen,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = CrispText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun WatchingEmptyState(message: String) {
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 210.dp, max = 270.dp)
            .clip(EmptyStateShape)
            .background(GlassPanel.copy(alpha = 0.8f))
            .border(1.dp, AccentGreen.copy(alpha = 0.28f), EmptyStateShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("watching_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_local_movies),
            contentDescription = null,
            tint = AccentGreen,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = CrispText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BottomPillBar(
    onRemoveClick: () -> Unit,
    onPlusSearchClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(GlassPanel)
            .border(1.dp, MutedGrey.copy(alpha = 0.22f), CircleShape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Remove button (transparent on glass pill)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemoveClick)
                .padding(horizontal = 8.dp)
                .testTag("bottom_remove_button"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_delete_outline),
                contentDescription = null,
                tint = CrispText,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.action_remove),
                style = MaterialTheme.typography.labelLarge,
                color = CrispText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Middle "+" button (solid AccentGreen pill opening Search)
        Box(
            modifier = Modifier
                .weight(0.88f)
                .height(48.dp)
                .clip(CircleShape)
                .background(AccentGreen)
                .clickable(onClick = onPlusSearchClick)
                .testTag("bottom_add_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_open_search),
                tint = ObsidianBackground,
                modifier = Modifier.size(28.dp)
            )
        }

        // Settings button (transparent on glass pill)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onSettingsClick)
                .padding(horizontal = 8.dp)
                .testTag("bottom_settings_button"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = CrispText,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.action_settings),
                style = MaterialTheme.typography.labelLarge,
                color = CrispText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TopGreenToast(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        if (message != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(AccentGreen)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .testTag("top_toast")
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
