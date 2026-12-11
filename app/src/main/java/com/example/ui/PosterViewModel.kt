package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.CardSoundPlayer
import com.example.data.PosterRepository
import com.example.data.PosterSearchService
import com.example.data.ProfileCardExporter
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.CategoryCollection
import com.example.model.MediaCategory
import com.example.model.PosterBoxUiState
import com.example.model.PosterCard
import com.example.model.PosterSearchResult
import com.example.model.PosterSettings
import com.example.model.PosterVariant
import com.example.model.RotationSpeed
import com.example.model.SearchResultsState
import com.example.model.ToastData
import com.example.model.UserProfile
import com.example.model.WatchingCardSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel coordinating Anime/Series/Movie category shelves, Favorites/Watching carousels,
 * 3D flip states, auto-rotation timer, gallery photo resizing, and persistent settings.
 */
class PosterViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PosterRepository(application.applicationContext)
    private val searchService = PosterSearchService()
    private val soundPlayer = CardSoundPlayer(application.applicationContext)

    private val _uiState = MutableStateFlow(PosterBoxUiState())
    val uiState: StateFlow<PosterBoxUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var searchJob: Job? = null
    private var variantsJob: Job? = null
    private var persistIndexJob: Job? = null

    init {
        val loaded = repository.loadState()
        val shouldPromptFirstRegister = !loaded.userProfile.isRegistered &&
            !loaded.userProfile.hasPromptedRegister
        _uiState.value = PosterBoxUiState(
            activeCategory = loaded.activeCategory,
            categories = loaded.categories,
            favorites = loaded.favorites,
            watching = loaded.watching,
            favoritesCenterIndex = loaded.favoritesCenterIndex,
            watchingCenterIndex = loaded.watchingCenterIndex,
            settings = loaded.settings,
            userProfile = loaded.userProfile,
            isRegisterDialogOpen = shouldPromptFirstRegister,
            pendingRegisterAvatarPath = loaded.userProfile.avatarPath
        )
        pruneUnusedFiles()
        startAutoRotateLoop()
    }

    private fun startAutoRotateLoop() {
        viewModelScope.launch {
            while (true) {
                val state = _uiState.value
                delay(state.settings.rotationSpeed.intervalMs)
                val latest = _uiState.value
                val shouldRotate = latest.settings.favoritesAutoRotate &&
                    !latest.isFavoritesUserTouching &&
                    !latest.isSettingsOpen &&
                    !latest.isSearchOpen &&
                    !latest.isRegisterDialogOpen &&
                    !latest.isProfileCardOpen &&
                    !latest.isFavoritesCenterFlipped &&
                    latest.favorites.size > 1
                if (shouldRotate) {
                    selectFavoritesIndex(
                        index = (latest.favoritesCenterIndex + 1) % latest.favorites.size,
                        playSound = false
                    )
                }
            }
        }
    }

    private var lastCategoryMenuOpenUptimeMs: Long = -1000L

    fun toggleCategoryMenu() {
        _uiState.update { state ->
            val opening = !state.isCategoryMenuOpen
            if (opening) {
                lastCategoryMenuOpenUptimeMs = SystemClock.uptimeMillis()
            }
            state.copy(isCategoryMenuOpen = opening)
        }
    }

    fun closeCategoryMenu(fromOutsideTouch: Boolean = false) {
        if (fromOutsideTouch && SystemClock.uptimeMillis() - lastCategoryMenuOpenUptimeMs < 300L) {
            return
        }
        _uiState.update { it.copy(isCategoryMenuOpen = false) }
    }

    fun selectCategory(category: MediaCategory) {
        var didChange = false
        _uiState.update { state ->
            if (state.activeCategory == category) return@update state
            didChange = true
            val syncedCategories = state.categories.toMutableMap().apply {
                this[state.activeCategory] = CategoryCollection(
                    favorites = state.favorites,
                    watching = state.watching,
                    favoritesCenterIndex = state.favoritesCenterIndex,
                    watchingCenterIndex = state.watchingCenterIndex
                )
            }
            val nextCollection = syncedCategories[category] ?: CategoryCollection()
            state.copy(
                activeCategory = category,
                categories = syncedCategories,
                favorites = nextCollection.favorites,
                watching = nextCollection.watching,
                favoritesCenterIndex = nextCollection.favoritesCenterIndex,
                watchingCenterIndex = nextCollection.watchingCenterIndex,
                isFavoritesCenterFlipped = false,
                isWatchingCenterFlipped = false
            ).withRecomputedAddedIds()
        }
        if (didChange) {
            playSectionChangeIfEnabled()
            persistCurrentState()
        }
    }

    fun selectFavoritesIndex(
        index: Int,
        playSound: Boolean = true,
        fromSwipe: Boolean = false
    ) {
        var didChange = false
        _uiState.update { state ->
            if (state.favorites.isEmpty()) return@update state
            val safeIndex = ((index % state.favorites.size) + state.favorites.size) % state.favorites.size
            if (safeIndex == state.favoritesCenterIndex) return@update state
            didChange = true
            state.withActiveCollectionUpdated(
                favoritesCenterIndex = safeIndex,
                isFavoritesCenterFlipped = false
            )
        }
        if (didChange) {
            if (playSound) {
                playCardScrollIfEnabled()
            }
            persistIndexDebounced()
        }
    }

    fun selectWatchingIndex(
        index: Int,
        playSound: Boolean = true,
        fromSwipe: Boolean = false
    ) {
        var didChange = false
        _uiState.update { state ->
            if (state.watching.isEmpty()) return@update state
            val safeIndex = ((index % state.watching.size) + state.watching.size) % state.watching.size
            if (safeIndex == state.watchingCenterIndex) return@update state
            didChange = true
            state.withActiveCollectionUpdated(
                watchingCenterIndex = safeIndex,
                isWatchingCenterFlipped = false
            )
        }
        if (didChange) {
            if (playSound) {
                playCardScrollIfEnabled()
            }
            persistIndexDebounced()
        }
    }

    fun toggleFavoritesCenterFlip() {
        var flipped = false
        _uiState.update { state ->
            if (state.favorites.isEmpty()) {
                state
            } else {
                flipped = true
                state.copy(isFavoritesCenterFlipped = !state.isFavoritesCenterFlipped)
            }
        }
        if (flipped) playFlipIfEnabled()
    }

    fun toggleWatchingCenterFlip() {
        var flipped = false
        _uiState.update { state ->
            if (state.watching.isEmpty()) {
                state
            } else {
                flipped = true
                state.copy(isWatchingCenterFlipped = !state.isWatchingCenterFlipped)
            }
        }
        if (flipped) playFlipIfEnabled()
    }

    fun setFavoritesUserTouching(touching: Boolean) {
        _uiState.update { it.copy(isFavoritesUserTouching = touching) }
    }

    /**
     * Copies the Watching card into Favorites and jumps Favorites to that card.
     * Then after ~0.6s removes the card from Watching in the same category.
     */
    fun favoriteWatchingCard(cardId: String) {
        val currentState = _uiState.value
        val targetCategory = currentState.activeCategory
        val sourceCard = currentState.watching.find { it.id == cardId } ?: return
        playSwipeToFavoriteIfEnabled()

        val favoriteCopy = PosterCard(
            title = sourceCard.title,
            frontPath = sourceCard.frontPath,
            backPath = sourceCard.backPath,
            isPlaceholder = false,
            sourceWatchingId = sourceCard.id,
            sourceResultId = sourceCard.sourceResultId,
            releaseYear = sourceCard.releaseYear
        )

        _uiState.update { state ->
            val currentCol = state.collectionFor(targetCategory)
            val updatedFavs = currentCol.favorites + favoriteCopy
            state.withCollectionReplaced(
                category = targetCategory,
                collection = currentCol.copy(
                    favorites = updatedFavs,
                    favoritesCenterIndex = updatedFavs.lastIndex
                ),
                resetFavFlip = true
            )
        }
        persistCurrentState()

        viewModelScope.launch {
            delay(600L)
            var removed = false
            _uiState.update { state ->
                val currentCol = state.collectionFor(targetCategory)
                val idx = currentCol.watching.indexOfFirst { it.id == cardId }
                if (idx == -1) return@update state
                removed = true
                val remaining = currentCol.watching.toMutableList().apply { removeAt(idx) }
                val nextIndex = when {
                    remaining.isEmpty() -> 0
                    currentCol.watchingCenterIndex >= remaining.size -> remaining.lastIndex
                    idx < currentCol.watchingCenterIndex -> (currentCol.watchingCenterIndex - 1).coerceAtLeast(0)
                    else -> currentCol.watchingCenterIndex
                }
                state.withCollectionReplaced(
                    category = targetCategory,
                    collection = currentCol.copy(
                        watching = remaining,
                        watchingCenterIndex = nextIndex
                    ),
                    resetWatchFlip = true
                )
            }
            persistCurrentState()
            pruneUnusedFiles()
        }
    }

    /**
     * Removes the current center card from Watching (and its linked copy from Favorites, if any).
     */
    fun removeCenterWatchingCard() {
        val state = _uiState.value
        if (state.watching.isEmpty()) {
            showToast(getLocalizedString(R.string.empty_watching_message, R.string.empty_watching_message_hi))
            return
        }
        val safeWatchIndex = state.watchingCenterIndex.coerceIn(0, state.watching.lastIndex)
        val removedCard = state.watching[safeWatchIndex]

        _uiState.update { current ->
            val updatedWatching = current.watching.toMutableList().apply {
                if (safeWatchIndex in indices) removeAt(safeWatchIndex)
            }
            val nextWatchIdx = if (updatedWatching.isEmpty()) 0 else {
                safeWatchIndex.coerceAtMost(updatedWatching.lastIndex)
            }

            val updatedFavs = current.favorites.filterNot {
                it.sourceWatchingId == removedCard.id || it.id == removedCard.id
            }
            val nextFavIdx = if (updatedFavs.isEmpty()) 0 else {
                current.favoritesCenterIndex.coerceIn(0, updatedFavs.lastIndex)
            }

            current.withActiveCollectionUpdated(
                watching = updatedWatching,
                watchingCenterIndex = nextWatchIdx,
                isWatchingCenterFlipped = false,
                favorites = updatedFavs,
                favoritesCenterIndex = nextFavIdx,
                isFavoritesCenterFlipped = false
            )
        }
        playShuffleIfEnabled()
        showToast(getLocalizedString(R.string.toast_card_removed, R.string.toast_card_removed_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    /**
     * Nudges the user to press and hold the Experience Remove button when tapped briefly.
     */
    fun showHoldToRemoveHint() {
        val state = _uiState.value
        if (state.watching.isEmpty()) {
            showToast(getLocalizedString(R.string.empty_watching_message, R.string.empty_watching_message_hi))
        } else {
            showToast(getLocalizedString(R.string.toast_hold_to_remove, R.string.toast_hold_to_remove_hi))
        }
    }

    /**
     * Removes the current center card from Favorites.
     */
    fun removeCenterFavoriteCard() {
        val state = _uiState.value
        if (state.favorites.isEmpty()) return
        val safeFavIndex = state.favoritesCenterIndex.coerceIn(0, state.favorites.lastIndex)

        _uiState.update { current ->
            val updatedFavs = current.favorites.toMutableList().apply {
                if (safeFavIndex in indices) removeAt(safeFavIndex)
            }
            val nextFavIdx = if (updatedFavs.isEmpty()) 0 else {
                safeFavIndex.coerceIn(0, updatedFavs.lastIndex)
            }
            current.withActiveCollectionUpdated(
                favorites = updatedFavs,
                favoritesCenterIndex = nextFavIdx,
                isFavoritesCenterFlipped = false
            )
        }
        playShuffleIfEnabled()
        showToast(getLocalizedString(R.string.toast_card_removed, R.string.toast_card_removed_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    /**
     * Handles a gallery photo picked via the bottom Photo button for the active category:
     * - If Watching is empty: creates a new card with this photo on its front.
     * - If center card is showing front: sets frontPath.
     * - If center card is flipped: sets backPath.
     */
    fun addPhotoToCurrentWatching(uri: Uri) {
        val targetCategory = _uiState.value.activeCategory
        viewModelScope.launch {
            val savedPath = repository.saveResizedImage(uri, "card") ?: return@launch
            val displayTitle = repository.resolveDisplayName(uri)
            _uiState.update { state ->
                val targetCol = state.collectionFor(targetCategory)
                val updatedCol = if (targetCol.watching.isEmpty()) {
                    val newCard = PosterCard(
                        title = displayTitle,
                        frontPath = savedPath,
                        isPlaceholder = false
                    )
                    targetCol.copy(
                        watching = listOf(newCard),
                        watchingCenterIndex = 0
                    )
                } else {
                    val safeIdx = targetCol.watchingCenterIndex.coerceIn(0, targetCol.watching.lastIndex)
                    val updated = targetCol.watching.toMutableList()
                    val target = updated[safeIdx]
                    val updateBack = state.activeCategory == targetCategory && state.isWatchingCenterFlipped
                    val nextTitle = target.title.ifBlank { displayTitle }
                    updated[safeIdx] = if (updateBack) {
                        target.copy(title = nextTitle, backPath = savedPath)
                    } else {
                        target.copy(title = nextTitle, frontPath = savedPath)
                    }
                    targetCol.copy(watching = updated)
                }
                state.withCollectionReplaced(
                    category = targetCategory,
                    collection = updatedCol,
                    resetWatchFlip = targetCol.watching.isEmpty()
                )
            }
            showToast(getLocalizedString(R.string.toast_photo_updated, R.string.toast_photo_updated_hi))
            persistCurrentState()
            pruneUnusedFiles()
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(isSettingsOpen = true, isCategoryMenuOpen = false) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false) }
    }

    fun openProfileOrRegister() {
        val profile = _uiState.value.userProfile
        if (profile.isRegistered) {
            _uiState.update {
                it.copy(
                    isProfileCardOpen = true,
                    isCategoryMenuOpen = false
                )
            }
        } else {
            openRegisterDialog()
        }
    }

    fun closeProfileCard() {
        _uiState.update { it.copy(isProfileCardOpen = false) }
    }

    fun editProfileFromCard() {
        _uiState.update { state ->
            state.copy(
                isProfileCardOpen = false,
                isRegisterDialogOpen = true,
                isCategoryMenuOpen = false,
                pendingRegisterAvatarPath = state.userProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
    }

    fun selectProfileBanner(cardId: String, imagePath: String) {
        _uiState.update { state ->
            state.copy(
                userProfile = state.userProfile.copy(
                    bannerCardId = cardId,
                    bannerImagePath = imagePath
                )
            )
        }
        playCardScrollIfEnabled()
        persistCurrentState()
    }

    fun clearProfileBanner() {
        _uiState.update { state ->
            state.copy(
                userProfile = state.userProfile.copy(
                    bannerCardId = null,
                    bannerImagePath = null
                )
            )
        }
        persistCurrentState()
        pruneUnusedFiles()
    }

    fun saveAndShareProfileCard(
        isLightTheme: Boolean,
        accentColorInt: Int,
        onShareUriReady: (Uri) -> Unit
    ) {
        val snapshot = _uiState.value
        if (snapshot.isSavingProfileCard) return

        val resolvedBannerPath = snapshot.userProfile.bannerCardId?.let { id ->
            snapshot.favoriteBannerOptions.firstOrNull { it.card.id == id }?.imagePath
        } ?: snapshot.userProfile.bannerImagePath

        _uiState.update { it.copy(isSavingProfileCard = true) }
        persistCurrentState()

        viewModelScope.launch {
            val result = ProfileCardExporter.saveAndPrepareShare(
                context = getApplication<Application>().applicationContext,
                profile = snapshot.userProfile,
                bannerPath = resolvedBannerPath,
                totalCards = snapshot.totalSavedCardsCount,
                isLightTheme = isLightTheme,
                accentColorInt = accentColorInt
            )
            _uiState.update { it.copy(isSavingProfileCard = false) }
            if (result != null) {
                playSwipeToFavoriteIfEnabled()
                showToast(
                    getLocalizedString(
                        R.string.toast_profile_card_saved,
                        R.string.toast_profile_card_saved_hi
                    )
                )
                onShareUriReady(result.shareUri)
            } else {
                showToast(
                    getLocalizedString(
                        R.string.toast_profile_card_save_failed,
                        R.string.toast_profile_card_save_failed_hi
                    )
                )
            }
        }
    }

    fun openRegisterDialog() {
        _uiState.update { state ->
            state.copy(
                isRegisterDialogOpen = true,
                isProfileCardOpen = false,
                isCategoryMenuOpen = false,
                pendingRegisterAvatarPath = state.userProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
    }

    fun dismissRegisterDialog() {
        var didUpdatePromptFlag = false
        _uiState.update { state ->
            val updatedProfile = if (!state.userProfile.hasPromptedRegister) {
                didUpdatePromptFlag = true
                state.userProfile.copy(hasPromptedRegister = true)
            } else {
                state.userProfile
            }
            state.copy(
                userProfile = updatedProfile,
                isRegisterDialogOpen = false,
                pendingRegisterAvatarPath = updatedProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
        if (didUpdatePromptFlag) {
            persistCurrentState()
        }
        pruneUnusedFiles()
    }

    fun pickRegisterAvatarPhoto(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingRegisterAvatar = true) }
            val savedPath = repository.saveSquareAvatarImage(uri)
            _uiState.update { state ->
                state.copy(
                    pendingRegisterAvatarPath = savedPath ?: state.pendingRegisterAvatarPath,
                    isProcessingRegisterAvatar = false
                )
            }
            if (savedPath != null) {
                playCardScrollIfEnabled()
            }
        }
    }

    fun clearPendingRegisterAvatar() {
        _uiState.update { it.copy(pendingRegisterAvatarPath = null) }
    }

    fun completeRegistration(firstName: String, lastName: String) {
        val cleanFirst = firstName.trim()
        val cleanLast = lastName.trim()
        if (cleanFirst.isEmpty() || cleanLast.isEmpty()) return

        _uiState.update { state ->
            val newProfile = UserProfile(
                firstName = cleanFirst,
                lastName = cleanLast,
                avatarPath = state.pendingRegisterAvatarPath,
                bannerCardId = state.userProfile.bannerCardId,
                bannerImagePath = state.userProfile.bannerImagePath,
                isRegistered = true,
                hasPromptedRegister = true
            )
            state.copy(
                userProfile = newProfile,
                isRegisterDialogOpen = false,
                pendingRegisterAvatarPath = newProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
        playSwipeToFavoriteIfEnabled()
        showToast(getLocalizedString(R.string.toast_profile_saved, R.string.toast_profile_saved_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    fun openSearch() {
        searchJob?.cancel()
        _uiState.update { state ->
            val categoryChanged = state.searchCategory != state.activeCategory
            state.copy(
                isSearchOpen = true,
                isCategoryMenuOpen = false,
                searchCategory = state.activeCategory,
                searchQuery = if (categoryChanged) "" else state.searchQuery,
                searchResultsState = if (categoryChanged) SearchResultsState.Idle else state.searchResultsState
            ).withRecomputedAddedIds()
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        variantsJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                selectedVariantTarget = null,
                posterVariants = emptyList(),
                selectedPosterVariantUrl = "",
                isLoadingPosterVariants = false
            )
        }
    }

    fun setSearchCategory(category: MediaCategory) {
        variantsJob?.cancel()
        _uiState.update {
            it.copy(
                searchCategory = category,
                selectedVariantTarget = null,
                posterVariants = emptyList(),
                selectedPosterVariantUrl = "",
                isLoadingPosterVariants = false
            ).withRecomputedAddedIds()
        }
        val query = _uiState.value.searchQuery
        if (query.isNotBlank()) {
            triggerSearch(query = query, category = category, debounceMs = 0L)
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    searchResultsState = SearchResultsState.Idle,
                    addedSearchIds = emptySet()
                )
            }
            return
        }
        triggerSearch(query = trimmed, category = _uiState.value.searchCategory, debounceMs = 260L)
    }

    fun submitSearch() {
        val state = _uiState.value
        val trimmed = state.searchQuery.trim()
        if (trimmed.isEmpty()) {
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    searchResultsState = SearchResultsState.Idle,
                    addedSearchIds = emptySet()
                )
            }
            return
        }
        triggerSearch(query = trimmed, category = state.searchCategory, debounceMs = 0L)
    }

    private fun triggerSearch(query: String, category: MediaCategory, debounceMs: Long) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            _uiState.update {
                it.copy(
                    searchResultsState = SearchResultsState.Loading,
                    addedSearchIds = emptySet()
                )
            }
            val result = searchService.searchPosters(query = query, category = category)
            _uiState.update { current ->
                if (current.searchQuery.trim() != query || current.searchCategory != category) {
                    return@update current
                }
                result.fold(
                    onSuccess = { items ->
                        current.copy(
                            searchResultsState = if (items.isEmpty()) {
                                SearchResultsState.Empty
                            } else {
                                SearchResultsState.Success(items)
                            }
                        ).withRecomputedAddedIds()
                    },
                    onFailure = {
                        current.copy(
                            searchResultsState = SearchResultsState.Error,
                            addedSearchIds = emptySet()
                        )
                    }
                )
            }
        }
    }

    fun openPosterVariants(result: PosterSearchResult) {
        variantsJob?.cancel()
        val initialVariant = PosterVariant(
            id = "default",
            label = "Default",
            posterUrl = result.posterUrl
        )
        _uiState.update {
            it.copy(
                selectedVariantTarget = result,
                posterVariants = listOf(initialVariant),
                selectedPosterVariantUrl = result.posterUrl,
                isLoadingPosterVariants = true
            )
        }
        variantsJob = viewModelScope.launch {
            val loaded = searchService.fetchPosterVariants(result) { partial ->
                _uiState.update { state ->
                    if (state.selectedVariantTarget?.id != result.id) {
                        return@update state
                    }
                    val merged = if (partial.isEmpty()) listOf(initialVariant) else partial
                    val preservedSelection = state.selectedPosterVariantUrl
                        .takeIf { url -> merged.any { it.posterUrl == url } }
                        ?: merged.first().posterUrl
                    state.copy(
                        posterVariants = merged,
                        selectedPosterVariantUrl = preservedSelection
                    )
                }
            }
            _uiState.update { state ->
                if (state.selectedVariantTarget?.id != result.id) {
                    return@update state
                }
                val finalVariants = if (loaded.isEmpty()) listOf(initialVariant) else loaded
                val preservedSelection = state.selectedPosterVariantUrl
                    .takeIf { url -> finalVariants.any { it.posterUrl == url } }
                    ?: finalVariants.first().posterUrl
                state.copy(
                    posterVariants = finalVariants,
                    selectedPosterVariantUrl = preservedSelection,
                    isLoadingPosterVariants = false
                )
            }
        }
    }

    fun selectPosterVariant(posterUrl: String) {
        _uiState.update { state ->
            if (state.selectedVariantTarget == null) return@update state
            state.copy(selectedPosterVariantUrl = posterUrl)
        }
    }

    fun closePosterVariants() {
        variantsJob?.cancel()
        _uiState.update {
            it.copy(
                selectedVariantTarget = null,
                posterVariants = emptyList(),
                selectedPosterVariantUrl = "",
                isLoadingPosterVariants = false
            )
        }
    }

    fun addSelectedPosterVariant() {
        val state = _uiState.value
        val target = state.selectedVariantTarget ?: return
        val chosenUrl = state.selectedPosterVariantUrl.ifBlank { target.posterUrl }
        addSearchPosterToWatching(target.copy(posterUrl = chosenUrl))
    }

    fun addSearchPosterToWatching(result: PosterSearchResult) {
        val current = _uiState.value
        if (result.category != current.activeCategory) return
        if (result.id in current.addingSearchIds) return
        val activeCollection = current.collectionFor(current.activeCategory)
        if (result.id in current.addedSearchIds || isResultAlreadyInCollection(result, activeCollection)) {
            _uiState.update { it.withRecomputedAddedIds() }
            showToast(
                getLocalizedString(
                    R.string.toast_card_already_exists,
                    R.string.toast_card_already_exists_hi
                )
            )
            return
        }
        playSwipeToExperienceIfEnabled()

        _uiState.update { it.copy(addingSearchIds = it.addingSearchIds + result.id) }
        viewModelScope.launch {
            val savedPath = repository.saveResizedImageFromUrl(result.posterUrl, "card")
            if (savedPath == null) {
                _uiState.update { it.copy(addingSearchIds = it.addingSearchIds - result.id) }
                showToast(
                    getLocalizedString(
                        R.string.toast_poster_download_failed,
                        R.string.toast_poster_download_failed_hi
                    )
                )
                return@launch
            }

            val newCard = PosterCard(
                title = result.title,
                frontPath = savedPath,
                isPlaceholder = false,
                sourceResultId = result.id,
                releaseYear = extractReleaseYear(result.subtitle)
            )
            var skippedAsDuplicate = false
            _uiState.update { state ->
                val targetCategory = state.activeCategory
                if (result.category != targetCategory) {
                    return@update state.copy(addingSearchIds = state.addingSearchIds - result.id)
                }
                val syncedCategories = state.categories.toMutableMap().apply {
                    this[state.activeCategory] = CategoryCollection(
                        favorites = state.favorites,
                        watching = state.watching,
                        favoritesCenterIndex = state.favoritesCenterIndex,
                        watchingCenterIndex = state.watchingCenterIndex
                    )
                }
                val targetCol = syncedCategories[targetCategory] ?: CategoryCollection()
                if (isResultAlreadyInCollection(result, targetCol)) {
                    skippedAsDuplicate = true
                    return@update state.copy(
                        addingSearchIds = state.addingSearchIds - result.id
                    ).withRecomputedAddedIds()
                }
                val updatedWatching = targetCol.watching + newCard
                val updatedCol = targetCol.copy(
                    watching = updatedWatching,
                    watchingCenterIndex = updatedWatching.lastIndex
                )
                syncedCategories[targetCategory] = updatedCol

                val nextActiveCol = syncedCategories[targetCategory] ?: updatedCol
                val clearVariants = state.selectedVariantTarget?.id == result.id
                state.copy(
                    activeCategory = targetCategory,
                    categories = syncedCategories,
                    favorites = nextActiveCol.favorites,
                    watching = nextActiveCol.watching,
                    favoritesCenterIndex = nextActiveCol.favoritesCenterIndex,
                    watchingCenterIndex = nextActiveCol.watchingCenterIndex,
                    isFavoritesCenterFlipped = false,
                    isWatchingCenterFlipped = false,
                    addingSearchIds = state.addingSearchIds - result.id,
                    selectedVariantTarget = if (clearVariants) null else state.selectedVariantTarget,
                    posterVariants = if (clearVariants) emptyList() else state.posterVariants,
                    selectedPosterVariantUrl = if (clearVariants) "" else state.selectedPosterVariantUrl,
                    isLoadingPosterVariants = if (clearVariants) false else state.isLoadingPosterVariants
                ).withRecomputedAddedIds()
            }
            if (skippedAsDuplicate) {
                pruneUnusedFiles()
                showToast(
                    getLocalizedString(
                        R.string.toast_card_already_exists,
                        R.string.toast_card_already_exists_hi
                    )
                )
                return@launch
            }
            persistCurrentState()
            pruneUnusedFiles()
            showToast(
                getLocalizedString(
                    R.string.toast_added_to_watching,
                    R.string.toast_added_to_watching_hi
                )
            )
        }
    }

    fun setLanguage(language: AppLanguage) {
        updateSettings { it.copy(language = language) }
    }

    fun setThemeMode(themeMode: AppThemeMode) {
        updateSettings { it.copy(themeMode = themeMode) }
    }

    fun setAutoRotate(enabled: Boolean) {
        updateSettings { it.copy(favoritesAutoRotate = enabled) }
    }

    fun setRotationSpeed(speed: RotationSpeed) {
        updateSettings { it.copy(rotationSpeed = speed) }
    }

    fun setSideCardsBlur(enabled: Boolean) {
        updateSettings { it.copy(sideCardsBlur = enabled) }
    }

    fun setGlowRotation(enabled: Boolean) {
        updateSettings { it.copy(glowRotation = enabled) }
    }

    fun setSoundEffects(enabled: Boolean) {
        updateSettings { it.copy(soundEffects = enabled) }
        if (enabled) {
            soundPlayer.playCardScroll()
        }
    }

    fun setWatchingCardSize(size: WatchingCardSize) {
        updateSettings { it.copy(watchingCardSize = size) }
    }

    fun exportCardsBackup(destinationUri: Uri) {
        viewModelScope.launch {
            val state = _uiState.value
            val count = repository.exportBackup(
                destinationUri = destinationUri,
                favorites = state.favorites,
                watching = state.watching,
                settings = state.settings,
                activeCategory = state.activeCategory,
                categories = state.categories
            )
            if (count >= 0) {
                showToast(
                    getLocalizedFormattedString(
                        R.string.toast_export_success,
                        R.string.toast_export_success_hi,
                        count
                    )
                )
            } else {
                showToast(getLocalizedString(R.string.toast_export_failed, R.string.toast_export_failed_hi))
            }
        }
    }

    fun importCardsBackup(sourceUri: Uri) {
        viewModelScope.launch {
            val imported = repository.importBackup(sourceUri)
            if (imported == null) {
                showToast(getLocalizedString(R.string.toast_import_failed, R.string.toast_import_failed_hi))
                return@launch
            }
            var totalImported = 0
            _uiState.update { state ->
                val importedCategories = imported.categories
                if (importedCategories != null) {
                    totalImported = importedCategories.values.sumOf {
                        it.favorites.count { c -> !c.isPlaceholder } + it.watching.size
                    }
                    val activeCol = importedCategories[state.activeCategory] ?: CategoryCollection()
                    state.copy(
                        categories = importedCategories,
                        favorites = activeCol.favorites,
                        watching = activeCol.watching,
                        favoritesCenterIndex = 0,
                        watchingCenterIndex = 0,
                        isFavoritesCenterFlipped = false,
                        isWatchingCenterFlipped = false
                    ).withRecomputedAddedIds()
                } else {
                    totalImported = imported.favorites.size + imported.watching.size
                    state.withActiveCollectionUpdated(
                        favorites = imported.favorites,
                        watching = imported.watching,
                        favoritesCenterIndex = 0,
                        watchingCenterIndex = 0,
                        isFavoritesCenterFlipped = false,
                        isWatchingCenterFlipped = false
                    )
                }
            }
            playShuffleIfEnabled()
            persistCurrentState()
            pruneUnusedFiles()
            showToast(
                getLocalizedFormattedString(
                    R.string.toast_import_success,
                    R.string.toast_import_success_hi,
                    totalImported
                )
            )
        }
    }

    private fun PosterBoxUiState.collectionFor(category: MediaCategory): CategoryCollection {
        return if (category == activeCategory) {
            CategoryCollection(
                favorites = favorites,
                watching = watching,
                favoritesCenterIndex = favoritesCenterIndex,
                watchingCenterIndex = watchingCenterIndex
            )
        } else {
            categories[category] ?: CategoryCollection()
        }
    }

    private fun PosterBoxUiState.withActiveCollectionUpdated(
        favorites: List<PosterCard> = this.favorites,
        watching: List<PosterCard> = this.watching,
        favoritesCenterIndex: Int = this.favoritesCenterIndex,
        watchingCenterIndex: Int = this.watchingCenterIndex,
        isFavoritesCenterFlipped: Boolean = this.isFavoritesCenterFlipped,
        isWatchingCenterFlipped: Boolean = this.isWatchingCenterFlipped
    ): PosterBoxUiState {
        val updatedCol = CategoryCollection(
            favorites = favorites,
            watching = watching,
            favoritesCenterIndex = favoritesCenterIndex,
            watchingCenterIndex = watchingCenterIndex
        )
        val updatedMap = categories.toMutableMap().apply {
            this[activeCategory] = updatedCol
        }
        return copy(
            categories = updatedMap,
            favorites = favorites,
            watching = watching,
            favoritesCenterIndex = favoritesCenterIndex,
            watchingCenterIndex = watchingCenterIndex,
            isFavoritesCenterFlipped = isFavoritesCenterFlipped,
            isWatchingCenterFlipped = isWatchingCenterFlipped
        ).withRecomputedAddedIds()
    }

    private fun PosterBoxUiState.withCollectionReplaced(
        category: MediaCategory,
        collection: CategoryCollection,
        resetFavFlip: Boolean = false,
        resetWatchFlip: Boolean = false
    ): PosterBoxUiState {
        val updatedMap = categories.toMutableMap().apply {
            this[category] = collection
        }
        return if (category == activeCategory) {
            copy(
                categories = updatedMap,
                favorites = collection.favorites,
                watching = collection.watching,
                favoritesCenterIndex = collection.favoritesCenterIndex,
                watchingCenterIndex = collection.watchingCenterIndex,
                isFavoritesCenterFlipped = if (resetFavFlip) false else isFavoritesCenterFlipped,
                isWatchingCenterFlipped = if (resetWatchFlip) false else isWatchingCenterFlipped
            )
        } else {
            copy(categories = updatedMap)
        }.withRecomputedAddedIds()
    }

    private fun PosterBoxUiState.withRecomputedAddedIds(): PosterBoxUiState {
        val results = (searchResultsState as? SearchResultsState.Success)?.items
            ?: return if (addedSearchIds.isEmpty()) this else copy(addedSearchIds = emptySet())
        val targetCollection = collectionFor(searchCategory)
        val matchedIds = results
            .filter { isResultAlreadyInCollection(it, targetCollection) }
            .mapTo(HashSet()) { it.id }
        return if (matchedIds == addedSearchIds) this else copy(addedSearchIds = matchedIds)
    }

    internal fun isResultAlreadyInCollection(
        result: PosterSearchResult,
        collection: CategoryCollection
    ): Boolean {
        val existingCards = (collection.watching + collection.favorites).filterNot { it.isPlaceholder }
        if (existingCards.isEmpty()) return false
        val resultNorm = normalizeDuplicateTitle(result.title)
        val resultYear = extractReleaseYear(result.subtitle)

        return existingCards.any { card ->
            if (!card.sourceResultId.isNullOrBlank() && card.sourceResultId == result.id) {
                return@any true
            }
            val cardNorm = normalizeDuplicateTitle(card.title)
            if (resultNorm.isBlank() || cardNorm.isBlank() || cardNorm != resultNorm) {
                return@any false
            }
            card.releaseYear.isBlank() || resultYear.isBlank() || card.releaseYear == resultYear
        }
    }

    private fun normalizeDuplicateTitle(value: String): String {
        return value.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun extractReleaseYear(subtitle: String): String {
        return YEAR_REGEX.find(subtitle)?.value ?: ""
    }

    private fun updateSettings(transform: (PosterSettings) -> PosterSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
        persistCurrentState()
    }

    private fun buildSyncedCategories(state: PosterBoxUiState): Map<MediaCategory, CategoryCollection> {
        return state.categories.toMutableMap().apply {
            this[state.activeCategory] = CategoryCollection(
                favorites = state.favorites,
                watching = state.watching,
                favoritesCenterIndex = state.favoritesCenterIndex,
                watchingCenterIndex = state.watchingCenterIndex
            )
        }
    }

    private fun persistIndexDebounced() {
        persistIndexJob?.cancel()
        persistIndexJob = viewModelScope.launch {
            delay(250L)
            val state = _uiState.value
            val syncedCategories = buildSyncedCategories(state)
            withContext(Dispatchers.IO) {
                repository.saveState(
                    activeCategory = state.activeCategory,
                    categories = syncedCategories,
                    settings = state.settings,
                    userProfile = state.userProfile
                )
            }
        }
    }

    private fun persistCurrentState() {
        persistIndexJob?.cancel()
        val state = _uiState.value
        val syncedCategories = buildSyncedCategories(state)
        repository.saveState(
            activeCategory = state.activeCategory,
            categories = syncedCategories,
            settings = state.settings,
            userProfile = state.userProfile
        )
    }

    private fun pruneUnusedFiles() {
        val state = _uiState.value
        val syncedCategories = buildSyncedCategories(state)
        val protectedPaths = listOfNotNull(
            state.userProfile.avatarPath,
            state.userProfile.bannerImagePath,
            state.pendingRegisterAvatarPath
        ).toSet()
        viewModelScope.launch(Dispatchers.IO) {
            repository.pruneUnusedImages(
                categories = syncedCategories,
                extraProtectedPaths = protectedPaths
            )
        }
    }

    private fun showToast(message: String) {
        toastJob?.cancel()
        val id = System.currentTimeMillis()
        _uiState.update { it.copy(activeToast = ToastData(id = id, message = message)) }
        toastJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { state ->
                if (state.activeToast?.id == id) state.copy(activeToast = null) else state
            }
        }
    }

    private fun getLocalizedString(enResId: Int, hiResId: Int): String {
        val resId = when (_uiState.value.settings.language) {
            AppLanguage.ENGLISH -> enResId
            AppLanguage.HINGLISH -> hiResId
        }
        return getApplication<Application>().getString(resId)
    }

    private fun playCardScrollIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playCardScroll()
        }
    }

    private fun playSectionChangeIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playSectionChange()
        }
    }

    private fun playSwipeToExperienceIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playSwipeToExperience()
        }
    }

    private fun playSwipeToFavoriteIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playSwipeToFavorite()
        }
    }

    private fun playFlipIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playFlip()
        }
    }

    private fun playShuffleIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playShuffle()
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundPlayer.release()
    }

    private fun getLocalizedFormattedString(enResId: Int, hiResId: Int, arg: Int): String {
        val resId = when (_uiState.value.settings.language) {
            AppLanguage.ENGLISH -> enResId
            AppLanguage.HINGLISH -> hiResId
        }
        return getApplication<Application>().getString(resId, arg)
    }

    companion object {
        private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
    }
}
