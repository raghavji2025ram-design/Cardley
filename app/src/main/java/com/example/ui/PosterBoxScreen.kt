package com.example.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AppLanguage
import com.example.model.MediaCategory
import com.example.model.UserProfile
import com.example.ui.components.Carousel
import com.example.ui.components.CarouselStyle
import com.example.ui.components.PosterSearchSheet
import com.example.ui.components.ProfileCardModal
import com.example.ui.components.RegisterProfileModal
import com.example.ui.components.SettingsSheet
import com.example.ui.components.SwipeToFavorite
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.PosterBoxTheme
import com.example.ui.theme.SilkLime
import com.example.ui.theme.SilkPurple
import java.io.File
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

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.pickRegisterAvatarPhoto(uri)
        }
    }

    var lastHeaderPointerDownId by remember { mutableStateOf<PointerId?>(null) }

    BackHandler(
        enabled = uiState.isCategoryMenuOpen &&
            !uiState.isSettingsOpen &&
            !uiState.isSearchOpen &&
            !uiState.isRegisterDialogOpen &&
            !uiState.isProfileCardOpen
    ) {
        viewModel.closeCategoryMenu()
    }

    PosterBoxTheme(
        activeCategory = uiState.activeCategory,
        themeMode = uiState.settings.themeMode,
        reducedMotion = reducedMotion
    ) {
    val sectionTheme = LocalSectionTheme.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = sectionTheme.isLight
                controller.isAppearanceLightNavigationBars = sectionTheme.isLight
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(sectionTheme.screenBg)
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
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .zIndex(2f)
            ) {
                PosterBoxHeader(
                    activeCategory = uiState.activeCategory,
                    isMenuOpen = uiState.isCategoryMenuOpen,
                    userProfile = uiState.userProfile,
                    reducedMotion = reducedMotion,
                    onHeaderPointerDown = { pointerId -> lastHeaderPointerDownId = pointerId },
                    onToggleMenu = viewModel::toggleCategoryMenu,
                    onSelectCategory = viewModel::selectCategory,
                    onOpenProfile = viewModel::openProfileOrRegister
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
                        color = sectionTheme.primaryText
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
                                    .background(sectionTheme.panelBg)
                                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.42f), CircleShape)
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete_outline),
                                    contentDescription = null,
                                    tint = sectionTheme.accentTint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.action_remove_bg_hi else R.string.action_remove_bg
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = sectionTheme.primaryText
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.favorites.isEmpty()) {
                        FavoritesEmptyState(
                            message = stringResource(
                                if (isHinglish) R.string.empty_favorites_message_hi else R.string.empty_favorites_message
                            )
                        )
                    } else {
                        // Cached soft section-themed glow behind center card sized to fade cleanly before edges
                        val favGlowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
                        val favGlowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
                        val favGlowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            val glowSquareSize = minOf(maxWidth, maxHeight) * 1.04f
                            Spacer(
                                modifier = Modifier
                                    .requiredSize(glowSquareSize)
                                    .drawWithCache {
                                        val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                                        val glowRadius = size.minDimension * 0.485f
                                        val primaryAlpha = favGlowAlphaState.value
                                        val glowBrush = Brush.radialGradient(
                                            colorStops = arrayOf(
                                                0.00f to favGlowPrimaryState.value.copy(alpha = primaryAlpha),
                                                0.45f to favGlowPrimaryState.value.copy(alpha = primaryAlpha * 0.78f),
                                                0.74f to favGlowSecondaryState.value.copy(alpha = primaryAlpha * 0.34f),
                                                0.90f to favGlowSecondaryState.value.copy(alpha = primaryAlpha * 0.08f),
                                                1.00f to Color.Transparent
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
                        }

                        val favoritesDefaultBgResId = when (uiState.activeCategory) {
                            MediaCategory.ANIME -> R.drawable.favorite_card_default_bg
                            MediaCategory.SERIES -> R.drawable.series_favorite_card_default_bg
                            MediaCategory.MOVIE -> R.drawable.movie_favorite_card_default_bg
                            MediaCategory.ANIMATED -> R.drawable.animated_favorite_card_default_bg
                        }

                        Carousel(
                            cards = uiState.favorites,
                            centerIndex = uiState.favoritesCenterIndex,
                            isCenterFlipped = uiState.isFavoritesCenterFlipped,
                            style = CarouselStyle.FANNED,
                            heightFraction = 0.80f,
                            enableSideBlur = uiState.settings.sideCardsBlur,
                            defaultBackgroundResId = favoritesDefaultBgResId,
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
                        color = sectionTheme.primaryText
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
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

                        val watchingDefaultBgResId = when (uiState.activeCategory) {
                            MediaCategory.ANIME -> R.drawable.watching_card_default_bg
                            MediaCategory.SERIES -> R.drawable.series_watching_card_default_bg
                            MediaCategory.MOVIE -> R.drawable.movie_watching_card_default_bg
                            MediaCategory.ANIMATED -> R.drawable.animated_watching_card_default_bg
                        }

                        Carousel(
                            cards = uiState.watching,
                            centerIndex = uiState.watchingCenterIndex,
                            isCenterFlipped = uiState.isWatchingCenterFlipped,
                            style = CarouselStyle.STANDARD,
                            heightFraction = uiState.settings.watchingCardSize.heightFraction,
                            enableSideBlur = uiState.settings.sideCardsBlur,
                            defaultBackgroundResId = watchingDefaultBgResId,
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
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .zIndex(2f)
            ) {
                BottomPillBar(
                    hasWatchingCards = uiState.watching.isNotEmpty(),
                    reducedMotion = reducedMotion,
                    onRemoveHold = viewModel::removeCenterWatchingCard,
                    onRemoveShortTap = viewModel::showHoldToRemoveHint,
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
            onThemeModeChange = viewModel::setThemeMode,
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
            selectedVariantTarget = uiState.selectedVariantTarget,
            posterVariants = uiState.posterVariants,
            selectedVariantUrl = uiState.selectedPosterVariantUrl,
            isLoadingVariants = uiState.isLoadingPosterVariants,
            reducedMotion = reducedMotion,
            onDismiss = viewModel::closeSearch,
            onCategoryChange = viewModel::setSearchCategory,
            onQueryChange = viewModel::onSearchQueryChange,
            onSubmitSearch = viewModel::submitSearch,
            onAddPosterToWatching = viewModel::addSearchPosterToWatching,
            onOpenVariants = viewModel::openPosterVariants,
            onSelectVariant = viewModel::selectPosterVariant,
            onCloseVariants = viewModel::closePosterVariants,
            onAddSelectedVariant = viewModel::addSelectedPosterVariant,
            onPickGalleryPhoto = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        )

        // Registered user Profile Card with Favorites banner & Swipe to Save & Share
        val shareChooserTitle = stringResource(R.string.share_profile_card_chooser)
        ProfileCardModal(
            isOpen = uiState.isProfileCardOpen,
            userProfile = uiState.userProfile,
            totalCardsCount = uiState.totalSavedCardsCount,
            favoriteBannerOptions = uiState.favoriteBannerOptions,
            isSavingCard = uiState.isSavingProfileCard,
            isHinglish = isHinglish,
            reducedMotion = reducedMotion,
            onSelectBanner = viewModel::selectProfileBanner,
            onClearBanner = viewModel::clearProfileBanner,
            onEditProfile = viewModel::editProfileFromCard,
            onSwipeSaveAndShare = {
                viewModel.saveAndShareProfileCard(
                    isLightTheme = sectionTheme.isLight,
                    accentColorInt = sectionTheme.accentTint.toArgb()
                ) { shareUri ->
                    runCatching {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(shareIntent, shareChooserTitle).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(chooser)
                    }
                }
            },
            onDismiss = viewModel::closeProfileCard
        )

        // First-launch / editable profile registration modal
        RegisterProfileModal(
            isOpen = uiState.isRegisterDialogOpen,
            userProfile = uiState.userProfile,
            pendingAvatarPath = uiState.pendingRegisterAvatarPath,
            isProcessingAvatar = uiState.isProcessingRegisterAvatar,
            isHinglish = isHinglish,
            reducedMotion = reducedMotion,
            onPickSquarePhoto = {
                avatarPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClearPendingPhoto = viewModel::clearPendingRegisterAvatar,
            onSubmit = viewModel::completeRegistration,
            onDismiss = viewModel::dismissRegisterDialog
        )
    }
    }
}

@Composable
private fun PosterBoxHeader(
    activeCategory: MediaCategory,
    isMenuOpen: Boolean,
    userProfile: UserProfile,
    reducedMotion: Boolean,
    onHeaderPointerDown: (PointerId) -> Unit,
    onToggleMenu: () -> Unit,
    onSelectCategory: (MediaCategory) -> Unit,
    onOpenProfile: () -> Unit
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
                                0f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.34f else 0.14f),
                                0.55f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.40f else 0.26f),
                                1f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.46f else 0.36f)
                            )
                        )
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = ObsidianBackground.copy(alpha = 0.96f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 8f
                        )
                    ),
                    color = CrispText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp)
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
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                    CategoryOptionButton(
                        label = stringResource(R.string.category_animated),
                        isSelected = activeCategory == MediaCategory.ANIMATED,
                        enabled = isMenuOpen,
                        testTag = "category_button_animated",
                        modifier = Modifier.weight(1.34f),
                        onClick = { onSelectCategory(MediaCategory.ANIMATED) }
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isMenuOpen,
                enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(160)),
                exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(120)),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                TopRightProfileLogo(
                    userProfile = userProfile,
                    onClick = onOpenProfile
                )
            }
        }
    }
}

@Composable
private fun TopRightProfileLogo(
    userProfile: UserProfile,
    onClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current
    val profileCd = stringResource(R.string.cd_open_profile)
    val avatarFile = userProfile.avatarPath?.let(::File)?.takeIf { it.exists() }
    val ringBrush = remember(sectionTheme) {
        Brush.linearGradient(
            colors = listOf(
                sectionTheme.cardOutlineSecondary,
                sectionTheme.cardOutline
            )
        )
    }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                onClick = onClick
            )
            .semantics { contentDescription = profileCd }
            .testTag("top_right_profile_button"),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(sectionTheme.panelBg)
                .border(1.6.dp, ringBrush, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (avatarFile != null) {
                val request = remember(avatarFile.absolutePath, context) {
                    ImageRequest.Builder(context)
                        .data(avatarFile)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = stringResource(R.string.cd_user_profile_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (userProfile.isRegistered) {
                Text(
                    text = userProfile.initials,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.accentTint,
                    maxLines = 1
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = profileCd,
                    tint = sectionTheme.accentTint,
                    modifier = Modifier.size(20.dp)
                )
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
    val sectionTheme = LocalSectionTheme.current
    val optionInteractionSource = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            sectionTheme.accentFill
        } else {
            if (sectionTheme.isLight) sectionTheme.deepContainer
            else sectionTheme.deepContainer.copy(alpha = 0.50f)
        },
        label = "cat_bg_$testTag"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) sectionTheme.onAccentFill else sectionTheme.onDeepContainer,
        label = "cat_text_$testTag"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (sectionTheme.accentFillBorder.alpha > 0f) sectionTheme.accentFillBorder else sectionTheme.accentFill
        } else {
            sectionTheme.accentTint.copy(alpha = 0.45f)
        },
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
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                ),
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
    val sectionTheme = LocalSectionTheme.current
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
                targetValue = if (isActive) sectionTheme.accentTint else sectionTheme.secondaryText.copy(alpha = 0.35f),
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
    val sectionTheme = LocalSectionTheme.current
    val glowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
    val glowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
    val glowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)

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

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val glowSquareSize = minOf(maxWidth, maxHeight) * 1.02f
        Spacer(
            modifier = Modifier
                .requiredSize(glowSquareSize)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    rotationZ = angleState?.value ?: 0f
                }
                .drawWithCache {
                    val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                    val glowRadius = size.minDimension * 0.485f
                    val primaryGlow = glowPrimaryState.value
                    val secondaryGlow = glowSecondaryState.value
                    val primaryAlpha = glowAlphaState.value
                    val sweepBrush = Brush.sweepGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = (primaryAlpha + 0.08f).coerceAtMost(0.68f)),
                            secondaryGlow.copy(alpha = primaryAlpha * 0.62f),
                            primaryGlow.copy(alpha = primaryAlpha * 0.28f),
                            primaryGlow.copy(alpha = primaryAlpha),
                            secondaryGlow.copy(alpha = primaryAlpha * 0.68f),
                            primaryGlow.copy(alpha = (primaryAlpha + 0.08f).coerceAtMost(0.68f))
                        ),
                        center = centerOffset
                    )
                    val maskBrush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black,
                            0.52f to Color.Black.copy(alpha = 0.88f),
                            0.78f to Color.Black.copy(alpha = 0.38f),
                            0.92f to Color.Black.copy(alpha = 0.08f),
                            1.00f to Color.Transparent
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
                            brush = maskBrush,
                            radius = glowRadius,
                            center = centerOffset,
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
        )
    }
}

@Composable
private fun FavoritesEmptyState(message: String) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 210.dp, max = 270.dp)
            .clip(EmptyStateShape)
            .background(sectionTheme.panelBg.copy(alpha = 0.92f))
            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.28f), EmptyStateShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("favorites_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = sectionTheme.accentTint,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = sectionTheme.primaryText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun WatchingEmptyState(message: String) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 210.dp, max = 270.dp)
            .clip(EmptyStateShape)
            .background(sectionTheme.panelBg.copy(alpha = 0.92f))
            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.28f), EmptyStateShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("watching_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_local_movies),
            contentDescription = null,
            tint = sectionTheme.accentTint,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = sectionTheme.primaryText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BottomPillBar(
    hasWatchingCards: Boolean,
    reducedMotion: Boolean,
    onRemoveHold: () -> Unit,
    onRemoveShortTap: () -> Unit,
    onPlusSearchClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val currentHasWatchingCards by rememberUpdatedState(hasWatchingCards)
    val currentOnRemoveHold by rememberUpdatedState(onRemoveHold)
    val currentOnRemoveShortTap by rememberUpdatedState(onRemoveShortTap)
    val holdProgress = remember { Animatable(0f) }
    var isHoldingRemove by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            isHoldingRemove = false
        }
    }

    val removePressScale by animateFloatAsState(
        targetValue = if (isHoldingRemove) 0.95f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(120),
        label = "remove_hold_scale"
    )
    val removeHoldContentColor by animateColorAsState(
        targetValue = if (isHoldingRemove) {
            MaterialTheme.colorScheme.error
        } else {
            sectionTheme.primaryText
        },
        animationSpec = if (reducedMotion) snap() else tween(160),
        label = "remove_hold_color"
    )
    val removeHoldCd = stringResource(R.string.cd_remove_experience_hold)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(sectionTheme.panelBg)
            .border(1.dp, sectionTheme.subtleBorder, CircleShape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Experience Remove button: requires press-and-hold when Experience has cards
        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .graphicsLayer {
                    scaleX = removePressScale
                    scaleY = removePressScale
                }
                .clip(CircleShape)
                .then(
                    if (isHoldingRemove) {
                        Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.error.copy(alpha = 0.52f),
                            CircleShape
                        )
                    } else {
                        Modifier
                    }
                )
                .semantics {
                    contentDescription = removeHoldCd
                    onLongClick(label = removeHoldCd) {
                        if (currentHasWatchingCards) {
                            currentOnRemoveHold()
                        } else {
                            currentOnRemoveShortTap()
                        }
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            if (!currentHasWatchingCards) {
                                val released = tryAwaitRelease()
                                if (released) {
                                    currentOnRemoveShortTap()
                                }
                                return@detectTapGestures
                            }
                            isHoldingRemove = true
                            var completedHold = false
                            val holdJob = coroutineScope.launch {
                                try {
                                    if (reducedMotion) {
                                        holdProgress.snapTo(1f)
                                        delay(1100L)
                                    } else {
                                        holdProgress.snapTo(0f)
                                        holdProgress.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(
                                                durationMillis = 1100,
                                                easing = LinearEasing
                                            )
                                        )
                                    }
                                    completedHold = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnRemoveHold()
                                    isHoldingRemove = false
                                    holdProgress.snapTo(0f)
                                } catch (_: CancellationException) {
                                    // Released early or gesture cancelled
                                }
                            }
                            val released = tryAwaitRelease()
                            holdJob.cancel()
                            isHoldingRemove = false
                            if (!completedHold) {
                                coroutineScope.launch {
                                    if (reducedMotion) {
                                        holdProgress.snapTo(0f)
                                    } else {
                                        holdProgress.animateTo(0f, tween(150))
                                    }
                                }
                                if (released) {
                                    currentOnRemoveShortTap()
                                }
                            }
                        }
                    )
                }
                .testTag("bottom_remove_button"),
            contentAlignment = Alignment.Center
        ) {
            if (holdProgress.value > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(holdProgress.value.coerceIn(0f, 1f))
                        .background(
                            MaterialTheme.colorScheme.error.copy(
                                alpha = if (sectionTheme.isLight) 0.20f else 0.34f
                            )
                        )
                )
            }
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_outline),
                    contentDescription = null,
                    tint = removeHoldContentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.action_remove),
                    style = MaterialTheme.typography.labelLarge,
                    color = removeHoldContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Middle "+" button (themed accent pill opening Search)
        Box(
            modifier = Modifier
                .weight(0.88f)
                .height(48.dp)
                .clip(CircleShape)
                .background(sectionTheme.accentFill)
                .then(
                    if (sectionTheme.accentFillBorder.alpha > 0f) {
                        Modifier.border(1.2.dp, sectionTheme.accentFillBorder, CircleShape)
                    } else {
                        Modifier
                    }
                )
                .clickable(onClick = onPlusSearchClick)
                .testTag("bottom_add_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_open_search),
                tint = sectionTheme.onAccentFill,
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
                tint = sectionTheme.primaryText,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.action_settings),
                style = MaterialTheme.typography.labelLarge,
                color = sectionTheme.primaryText,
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
    val sectionTheme = LocalSectionTheme.current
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
                    .background(sectionTheme.accentFill)
                    .then(
                        if (sectionTheme.accentFillBorder.alpha > 0f) {
                            Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .testTag("top_toast")
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.onAccentFill,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
