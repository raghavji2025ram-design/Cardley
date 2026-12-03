package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.PosterRepository
import com.example.model.AppLanguage
import com.example.model.PosterBoxUiState
import com.example.model.PosterCard
import com.example.model.PosterSettings
import com.example.model.RotationSpeed
import com.example.model.ToastData
import com.example.model.WatchingCardSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel coordinating Favorites/Watching carousels, 3D flip states,
 * auto-rotation timer, gallery photo resizing, and persistent settings.
 */
class PosterViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PosterRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(PosterBoxUiState())
    val uiState: StateFlow<PosterBoxUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null

    init {
        val loaded = repository.loadState()
        _uiState.value = PosterBoxUiState(
            favorites = loaded.favorites,
            watching = loaded.watching,
            favoritesCenterIndex = loaded.favoritesCenterIndex,
            watchingCenterIndex = loaded.watchingCenterIndex,
            settings = loaded.settings
        )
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
                    !latest.isFavoritesCenterFlipped &&
                    latest.favorites.size > 1
                if (shouldRotate) {
                    selectFavoritesIndex((latest.favoritesCenterIndex + 1) % latest.favorites.size)
                }
            }
        }
    }

    fun selectFavoritesIndex(index: Int) {
        _uiState.update { state ->
            if (state.favorites.isEmpty()) return@update state
            val safeIndex = ((index % state.favorites.size) + state.favorites.size) % state.favorites.size
            if (safeIndex == state.favoritesCenterIndex) return@update state
            state.copy(
                favoritesCenterIndex = safeIndex,
                isFavoritesCenterFlipped = false
            )
        }
        persistCurrentState()
    }

    fun selectWatchingIndex(index: Int) {
        _uiState.update { state ->
            if (state.watching.isEmpty()) return@update state
            val safeIndex = ((index % state.watching.size) + state.watching.size) % state.watching.size
            if (safeIndex == state.watchingCenterIndex) return@update state
            state.copy(
                watchingCenterIndex = safeIndex,
                isWatchingCenterFlipped = false
            )
        }
        persistCurrentState()
    }

    fun toggleFavoritesCenterFlip() {
        _uiState.update { state ->
            if (state.favorites.isEmpty()) state
            else state.copy(isFavoritesCenterFlipped = !state.isFavoritesCenterFlipped)
        }
    }

    fun toggleWatchingCenterFlip() {
        _uiState.update { state ->
            if (state.watching.isEmpty()) state
            else state.copy(isWatchingCenterFlipped = !state.isWatchingCenterFlipped)
        }
    }

    fun setFavoritesUserTouching(touching: Boolean) {
        _uiState.update { it.copy(isFavoritesUserTouching = touching) }
    }

    /**
     * Copies the Watching card into Favorites and jumps Favorites to that card.
     * Then after ~0.6s removes the card from Watching.
     */
    fun favoriteWatchingCard(cardId: String) {
        val currentState = _uiState.value
        val sourceCard = currentState.watching.find { it.id == cardId } ?: return

        val favoriteCopy = PosterCard(
            frontPath = sourceCard.frontPath,
            backPath = sourceCard.backPath,
            isPlaceholder = false,
            sourceWatchingId = sourceCard.id
        )

        _uiState.update { state ->
            val updatedFavs = state.favorites + favoriteCopy
            state.copy(
                favorites = updatedFavs,
                favoritesCenterIndex = updatedFavs.lastIndex,
                isFavoritesCenterFlipped = false
            )
        }
        persistCurrentState()

        viewModelScope.launch {
            delay(600L)
            _uiState.update { state ->
                val idx = state.watching.indexOfFirst { it.id == cardId }
                if (idx == -1) return@update state
                val remaining = state.watching.toMutableList().apply { removeAt(idx) }
                val nextIndex = when {
                    remaining.isEmpty() -> 0
                    state.watchingCenterIndex >= remaining.size -> remaining.lastIndex
                    idx < state.watchingCenterIndex -> (state.watchingCenterIndex - 1).coerceAtLeast(0)
                    else -> state.watchingCenterIndex
                }
                state.copy(
                    watching = remaining,
                    watchingCenterIndex = nextIndex,
                    isWatchingCenterFlipped = false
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

            // Remove any Favorites copy linked to this Watching card
            val updatedFavs = current.favorites.filterNot {
                it.sourceWatchingId == removedCard.id || it.id == removedCard.id
            }
            val nextFavIdx = if (updatedFavs.isEmpty()) 0 else {
                current.favoritesCenterIndex.coerceIn(0, updatedFavs.lastIndex)
            }

            current.copy(
                watching = updatedWatching,
                watchingCenterIndex = nextWatchIdx,
                isWatchingCenterFlipped = false,
                favorites = updatedFavs,
                favoritesCenterIndex = nextFavIdx,
                isFavoritesCenterFlipped = false
            )
        }
        showToast(getLocalizedString(R.string.toast_card_removed, R.string.toast_card_removed_hi))
        persistCurrentState()
        pruneUnusedFiles()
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
            current.copy(
                favorites = updatedFavs,
                favoritesCenterIndex = nextFavIdx,
                isFavoritesCenterFlipped = false
            )
        }
        showToast(getLocalizedString(R.string.toast_card_removed, R.string.toast_card_removed_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    /**
     * Handles a gallery photo picked via the bottom "+ Photo" button:
     * - If Watching is empty: creates a new card with this photo on its front.
     * - If center card is showing front: sets frontPath.
     * - If center card is flipped: sets backPath.
     */
    fun addPhotoToCurrentWatching(uri: Uri) {
        viewModelScope.launch {
            val savedPath = repository.saveResizedImage(uri, "card") ?: return@launch
            _uiState.update { state ->
                if (state.watching.isEmpty()) {
                    val newCard = PosterCard(frontPath = savedPath, isPlaceholder = false)
                    state.copy(
                        watching = listOf(newCard),
                        watchingCenterIndex = 0,
                        isWatchingCenterFlipped = false
                    )
                } else {
                    val safeIdx = state.watchingCenterIndex.coerceIn(0, state.watching.lastIndex)
                    val updated = state.watching.toMutableList()
                    val target = updated[safeIdx]
                    updated[safeIdx] = if (state.isWatchingCenterFlipped) {
                        target.copy(backPath = savedPath)
                    } else {
                        target.copy(frontPath = savedPath)
                    }
                    state.copy(watching = updated)
                }
            }
            showToast(getLocalizedString(R.string.toast_photo_updated, R.string.toast_photo_updated_hi))
            persistCurrentState()
            pruneUnusedFiles()
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(isSettingsOpen = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false) }
    }

    fun setLanguage(language: AppLanguage) {
        updateSettings { it.copy(language = language) }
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

    fun setWatchingCardSize(size: WatchingCardSize) {
        updateSettings { it.copy(watchingCardSize = size) }
    }

    fun setFavoritesBackground(uri: Uri) {
        viewModelScope.launch {
            val path = repository.saveResizedImage(uri, "fav_bg") ?: return@launch
            updateSettings { it.copy(favoritesBgPath = path) }
            showToast(getLocalizedString(R.string.toast_bg_updated, R.string.toast_bg_updated_hi))
            pruneUnusedFiles()
        }
    }

    fun removeFavoritesBackground() {
        updateSettings { it.copy(favoritesBgPath = null) }
        showToast(getLocalizedString(R.string.toast_bg_removed, R.string.toast_bg_removed_hi))
        pruneUnusedFiles()
    }

    fun setWatchingBackground(uri: Uri) {
        viewModelScope.launch {
            val path = repository.saveResizedImage(uri, "watch_bg") ?: return@launch
            updateSettings { it.copy(watchingBgPath = path) }
            showToast(getLocalizedString(R.string.toast_bg_updated, R.string.toast_bg_updated_hi))
            pruneUnusedFiles()
        }
    }

    fun removeWatchingBackground() {
        updateSettings { it.copy(watchingBgPath = null) }
        showToast(getLocalizedString(R.string.toast_bg_removed, R.string.toast_bg_removed_hi))
        pruneUnusedFiles()
    }

    fun exportCardsBackup(destinationUri: Uri) {
        viewModelScope.launch {
            val state = _uiState.value
            val count = repository.exportBackup(
                destinationUri = destinationUri,
                favorites = state.favorites,
                watching = state.watching,
                settings = state.settings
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
            _uiState.update { state ->
                val updatedSettings = state.settings.copy(
                    favoritesBgPath = imported.favoritesBgPath ?: state.settings.favoritesBgPath,
                    watchingBgPath = imported.watchingBgPath ?: state.settings.watchingBgPath
                )
                state.copy(
                    favorites = imported.favorites,
                    watching = imported.watching,
                    favoritesCenterIndex = 0,
                    watchingCenterIndex = 0,
                    isFavoritesCenterFlipped = false,
                    isWatchingCenterFlipped = false,
                    settings = updatedSettings
                )
            }
            persistCurrentState()
            pruneUnusedFiles()
            val totalImported = imported.favorites.size + imported.watching.size
            showToast(
                getLocalizedFormattedString(
                    R.string.toast_import_success,
                    R.string.toast_import_success_hi,
                    totalImported
                )
            )
        }
    }

    private fun updateSettings(transform: (PosterSettings) -> PosterSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
        persistCurrentState()
    }

    private fun persistCurrentState() {
        val state = _uiState.value
        repository.saveState(
            favorites = state.favorites,
            watching = state.watching,
            favoritesCenterIndex = state.favoritesCenterIndex,
            watchingCenterIndex = state.watchingCenterIndex,
            settings = state.settings
        )
    }

    private fun pruneUnusedFiles() {
        val state = _uiState.value
        viewModelScope.launch {
            repository.pruneUnusedImages(state.favorites, state.watching, state.settings)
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

    private fun getLocalizedFormattedString(enResId: Int, hiResId: Int, arg: Int): String {
        val resId = when (_uiState.value.settings.language) {
            AppLanguage.ENGLISH -> enResId
            AppLanguage.HINGLISH -> hiResId
        }
        return getApplication<Application>().getString(resId, arg)
    }
}
