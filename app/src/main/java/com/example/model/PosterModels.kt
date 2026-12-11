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

data class UserProfile(
    val firstName: String = "",
    val lastName: String = "",
    val avatarPath: String? = null,
    val bannerCardId: String? = null,
    val bannerImagePath: String? = null,
    val isRegistered: Boolean = false,
    val hasPromptedRegister: Boolean = false
) {
    val fullName: String
        get() = listOf(firstName.trim(), lastName.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")

    val handle: String
        get() {
            val cleanFirst = firstName.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
            val cleanLast = lastName.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
            val combined = when {
                cleanFirst.isNotEmpty() && cleanLast.isNotEmpty() -> "${cleanFirst}_${cleanLast.first()}"
                cleanFirst.isNotEmpty() -> cleanFirst
                cleanLast.isNotEmpty() -> cleanLast
                else -> "myexp"
            }
            return "@$combined"
        }

    val initials: String
        get() = buildString {
            firstName.trim().firstOrNull()?.uppercaseChar()?.let(::append)
            lastName.trim().firstOrNull()?.uppercaseChar()?.let(::append)
        }.ifBlank { "ME" }
}

data class FavoriteBannerOption(
    val category: MediaCategory,
    val card: PosterCard,
    val imagePath: String
)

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
    val userProfile: UserProfile = UserProfile(),
    val isRegisterDialogOpen: Boolean = false,
    val isProfileCardOpen: Boolean = false,
    val isSavingProfileCard: Boolean = false,
    val pendingRegisterAvatarPath: String? = null,
    val isProcessingRegisterAvatar: Boolean = false,
    val activeToast: ToastData? = null
) {
    /** Count only real user favorites, never empty placeholder slots. */
    val realFavoritesCount: Int
        get() = favorites.count { !it.isPlaceholder }

    val totalSavedCardsCount: Int
        get() {
            val synced = categories.toMutableMap().apply {
                this[activeCategory] = CategoryCollection(
                    favorites = favorites,
                    watching = watching,
                    favoritesCenterIndex = favoritesCenterIndex,
                    watchingCenterIndex = watchingCenterIndex
                )
            }
            return synced.values.sumOf { col ->
                col.favorites.count { !it.isPlaceholder } +
                    col.watching.count {
                        !it.isPlaceholder && (it.frontPath != null || it.backPath != null || it.title.isNotBlank())
                    }
            }
        }

    val favoriteBannerOptions: List<FavoriteBannerOption>
        get() {
            val synced = categories.toMutableMap().apply {
                this[activeCategory] = CategoryCollection(
                    favorites = favorites,
                    watching = watching,
                    favoritesCenterIndex = favoritesCenterIndex,
                    watchingCenterIndex = watchingCenterIndex
                )
            }
            val options = ArrayList<FavoriteBannerOption>()
            MediaCategory.entries.forEach { category ->
                val col = synced[category] ?: return@forEach
                col.favorites.forEach { card ->
                    if (!card.isPlaceholder) {
                        val imgPath = card.frontPath ?: card.backPath
                        if (!imgPath.isNullOrBlank()) {
                            options.add(
                                FavoriteBannerOption(
                                    category = category,
                                    card = card,
                                    imagePath = imgPath
                                )
                            )
                        }
                    }
                }
            }
            return options
        }
}
