package com.example.model

import java.util.UUID

/**
 * Represents a single 2:3 poster card in either Favorites or Watching.
 *
 * @property id Unique identifier for stable Compose keys and linked removal.
 * @property title Display name of the poster shown on press-and-hold.
 * @property frontPath Local JPEG file path for the front face (null = use default/bg).
 * @property backPath Local JPEG file path for the back face (null = use default/bg).
 * @property isPlaceholder True only for initial/refill empty slots in Favorites.
 * @property sourceWatchingId Original Watching card ID if copied into Favorites via swipe.
 * @property sourceResultId Online search result ID if added via Poster Search.
 * @property releaseYear Release year string for remake-safe duplicate detection.
 */
data class PosterCard(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val frontPath: String? = null,
    val backPath: String? = null,
    val isPlaceholder: Boolean = false,
    val sourceWatchingId: String? = null,
    val sourceResultId: String? = null,
    val releaseYear: String = ""
)

enum class RotationSpeed(val intervalMs: Long) {
    SLOW(5000L),
    NORMAL(3200L),
    FAST(1800L)
}

enum class WatchingCardSize(val heightFraction: Float) {
    SMALL(0.72f),
    MEDIUM(0.84f),
    LARGE(0.95f)
}

enum class AppLanguage {
    ENGLISH,
    HINGLISH
}

enum class AppThemeMode {
    DARK,
    LIGHT
}

data class PosterSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val favoritesAutoRotate: Boolean = true,
    val rotationSpeed: RotationSpeed = RotationSpeed.NORMAL,
    val sideCardsBlur: Boolean = true,
    val glowRotation: Boolean = true,
    val soundEffects: Boolean = true,
    val watchingCardSize: WatchingCardSize = WatchingCardSize.MEDIUM
)

data class ToastData(
    val id: Long,
    val message: String
)

enum class MediaCategory {
    ANIME,
    SERIES,
    MOVIE,
    ANIMATED
}

data class CategoryCollection(
    val favorites: List<PosterCard> = emptyList(),
    val watching: List<PosterCard> = emptyList(),
    val favoritesCenterIndex: Int = 0,
    val watchingCenterIndex: Int = 0
)

data class PosterSearchResult(
    val id: String,
    val title: String,
    val subtitle: String,
    val posterUrl: String,
    val category: MediaCategory
)

data class PosterVariant(
    val id: String,
    val label: String,
    val posterUrl: String
)

sealed interface SearchResultsState {
    data object Idle : SearchResultsState
    data object Loading : SearchResultsState
    data class Success(val items: List<PosterSearchResult>) : SearchResultsState
    data object Empty : SearchResultsState
    data object Error : SearchResultsState
}

data class PosterBoxUiState(
    val activeCategory: MediaCategory = MediaCategory.ANIME,
    val isCategoryMenuOpen: Boolean = false,
    val isSearchOpen: Boolean = false,
    val searchCategory: MediaCategory = MediaCategory.ANIME,
    val searchQuery: String = "",
    val searchResultsState: SearchResultsState = SearchResultsState.Idle,
    val addedSearchIds: Set<String> = emptySet(),
    val addingSearchIds: Set<String> = emptySet(),
    val selectedVariantTarget: PosterSearchResult? = null,
    val posterVariants: List<PosterVariant> = emptyList(),
    val selectedPosterVariantUrl: String = "",
    val isLoadingPosterVariants: Boolean = false,
    val categories: Map<MediaCategory, CategoryCollection> = emptyMap(),
    val favorites: List<PosterCard> = emptyList(),
    val watching: List<PosterCard> = emptyList(),
    val favoritesCenterIndex: Int = 0,
    val watchingCenterIndex: Int = 0,
    val isFavoritesCenterFlipped: Boolean = false,
    val isWatchingCenterFlipped: Boolean = false,
    val isFavoritesUserTouching: Boolean = false,
    val settings: PosterSettings = PosterSettings(),
    val isSettingsOpen: Boolean = false,
    val activeToast: ToastData? = null
) {
    /** Count only real user favorites, never empty placeholder slots. */
    val realFavoritesCount: Int
        get() = favorites.count { !it.isPlaceholder }
}
