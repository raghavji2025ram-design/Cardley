package com.example.model

import java.util.UUID

/**
 * Represents a single 2:3 poster card in either Favorites or Watching.
 *
 * @property id Unique identifier for stable Compose keys and linked removal.
 * @property frontPath Local JPEG file path for the front face (null = use default/bg).
 * @property backPath Local JPEG file path for the back face (null = use default/bg).
 * @property isPlaceholder True only for initial/refill empty slots in Favorites.
 * @property sourceWatchingId Original Watching card ID if copied into Favorites via swipe.
 */
data class PosterCard(
    val id: String = UUID.randomUUID().toString(),
    val frontPath: String? = null,
    val backPath: String? = null,
    val isPlaceholder: Boolean = false,
    val sourceWatchingId: String? = null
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

data class PosterSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val favoritesAutoRotate: Boolean = true,
    val rotationSpeed: RotationSpeed = RotationSpeed.NORMAL,
    val sideCardsBlur: Boolean = true,
    val glowRotation: Boolean = true,
    val watchingCardSize: WatchingCardSize = WatchingCardSize.MEDIUM
)

data class ToastData(
    val id: Long,
    val message: String
)

enum class MediaCategory {
    ANIME,
    SERIES,
    MOVIE
}

data class CategoryCollection(
    val favorites: List<PosterCard> = emptyList(),
    val watching: List<PosterCard> = emptyList(),
    val favoritesCenterIndex: Int = 0,
    val watchingCenterIndex: Int = 0
)

data class PosterBoxUiState(
    val activeCategory: MediaCategory = MediaCategory.ANIME,
    val isCategoryMenuOpen: Boolean = false,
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
